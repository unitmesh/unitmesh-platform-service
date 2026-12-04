package io.unitmesh.platform.unit;

import io.unitmesh.platform.webhook.WebhookSigner;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookSignerTest {

    @Test
    void signProducesExactV1HexHmacSha256OverTimestampEventIdBody() throws Exception {
        String secret = "whsec_test_secret_123456";
        String timestamp = "1733295600";
        String eventId = "evt-0001-0002-0003";
        String rawBody = "{\"eventId\":\"evt-0001-0002-0003\",\"eventType\":\"transfer.completed\",\"data\":{\"amount\":\"2500.00\"}}";

        String signature = WebhookSigner.sign(secret, timestamp, eventId, rawBody);

        // Independent HMAC-SHA256 verification
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expectedHex = HexFormat.of().formatHex(
                mac.doFinal((timestamp + "." + eventId + "." + rawBody).getBytes(StandardCharsets.UTF_8))
        );

        assertThat(signature).isEqualTo("v1=" + expectedHex);
        assertThat(signature).matches("^v1=[0-9a-f]{64}$");
        assertThat(WebhookSigner.verify(secret, timestamp, eventId, rawBody, signature)).isTrue();
    }

    @Test
    void verifyRejectsTamperedInputsAndWrongPrefix() {
        String secret = WebhookSigner.generateSigningSecret();
        String ts = "1733295600";
        String eventId = "550e8400-e29b-41d4-a716-446655440000";
        String body = "{\"amount\":\"100.00\"}";
        String sig = WebhookSigner.sign(secret, ts, eventId, body);

        assertThat(WebhookSigner.verify(secret, ts, eventId, body, sig)).isTrue();
        assertThat(WebhookSigner.verify(secret, "1733295601", eventId, body, sig)).isFalse();
        assertThat(WebhookSigner.verify(secret, ts, "other-event", body, sig)).isFalse();
        assertThat(WebhookSigner.verify(secret, ts, eventId, "{\"amount\":\"100.01\"}", sig)).isFalse();
        assertThat(WebhookSigner.verify("whsec_wrong", ts, eventId, body, sig)).isFalse();
        assertThat(WebhookSigner.verify(secret, ts, eventId, body, sig.substring(3))).isFalse();
        assertThat(WebhookSigner.verify(secret, ts, eventId, body, null)).isFalse();
    }

    @Test
    void generateSigningSecretProducesUniqueWhsecSecretsAndMasksSafely() {
        String s1 = WebhookSigner.generateSigningSecret();
        String s2 = WebhookSigner.generateSigningSecret();

        assertThat(s1).startsWith("whsec_").hasSize(6 + 64);
        assertThat(s2).startsWith("whsec_").isNotEqualTo(s1);

        String masked = WebhookSigner.maskSecret(s1);
        assertThat(masked).startsWith("whsec_").contains("...").isNotEqualTo(s1);
        assertThatThrownBy(() -> WebhookSigner.sign(" ", "1", "2", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
