package io.unitmesh.platform.webhook;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Set;

public final class WebhookSigner {

    public static final String SIGNATURE_HEADER = "X-UnitMesh-Signature";
    public static final String TIMESTAMP_HEADER = "X-UnitMesh-Timestamp";
    public static final String EVENT_ID_HEADER = "X-UnitMesh-Event-Id";
    public static final String SIGNATURE_VERSION_PREFIX = "v1=";
    public static final String SECRET_PREFIX = "whsec_";

    public static final Set<String> SUPPORTED_EVENTS = Set.of(
            "account.created",
            "account.updated",
            "balance.minted",
            "transfer.completed",
            "transfer.failed",
            "currency.created",
            "currency.rate.updated"
    );

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private WebhookSigner() {
    }

    public static String generateSigningSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return SECRET_PREFIX + HexFormat.of().formatHex(bytes);
    }

    public static String maskSecret(String secret) {
        if (secret == null || secret.length() <= 10) {
            return "whsec_****";
        }
        return secret.substring(0, 10) + "..." + secret.substring(secret.length() - 4);
    }

    public static String sign(String signingSecret, String timestamp, String eventId, String rawBody) {
        if (signingSecret == null || signingSecret.isBlank()) {
            throw new IllegalArgumentException("Signing secret must not be blank");
        }
        String payloadToSign = timestamp + "." + eventId + "." + (rawBody != null ? rawBody : "");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hmac = mac.doFinal(payloadToSign.getBytes(StandardCharsets.UTF_8));
            return SIGNATURE_VERSION_PREFIX + HexFormat.of().formatHex(hmac);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 webhook signature", ex);
        }
    }

    public static boolean verify(
            String signingSecret,
            String timestamp,
            String eventId,
            String rawBody,
            String signatureHeader
    ) {
        if (signingSecret == null || timestamp == null || eventId == null || signatureHeader == null) {
            return false;
        }
        if (!signatureHeader.startsWith(SIGNATURE_VERSION_PREFIX)) {
            return false;
        }
        String expected = sign(signingSecret, timestamp, eventId, rawBody);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.getBytes(StandardCharsets.UTF_8)
        );
    }
}
