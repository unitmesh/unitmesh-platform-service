package io.unitmesh.platform.unit;

import io.unitmesh.platform.apikey.ApiKeyCrypto;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyCryptoTest {

    @Test
    void generateAndParseRoundTripFollowsExpectedFormat() {
        ApiKeyCrypto.GeneratedKey key1 = ApiKeyCrypto.generate();
        ApiKeyCrypto.GeneratedKey key2 = ApiKeyCrypto.generate();

        assertThat(key1.rawKey()).startsWith("um_live_");
        assertThat(key1.keyPrefix()).hasSize(ApiKeyCrypto.PREFIX_LENGTH);
        assertThat(key1.secretPart()).hasSize(ApiKeyCrypto.SECRET_LENGTH);
        assertThat(key1.rawKey()).isEqualTo("um_live_" + key1.keyPrefix() + "_" + key1.secretPart());
        assertThat(key1.rawKey()).isNotEqualTo(key2.rawKey());

        var parsed = ApiKeyCrypto.parse(key1.rawKey());
        assertThat(parsed).isPresent();
        assertThat(parsed.get().keyPrefix()).isEqualTo(key1.keyPrefix());
        assertThat(parsed.get().secretPart()).isEqualTo(key1.secretPart());
    }

    @Test
    void parseRejectsMalformedKeys() {
        assertThat(ApiKeyCrypto.parse(null)).isEmpty();
        assertThat(ApiKeyCrypto.parse("")).isEmpty();
        assertThat(ApiKeyCrypto.parse("sk_live_abc_1234567890123456")).isEmpty();
        assertThat(ApiKeyCrypto.parse("um_live_nounderscore")).isEmpty();
        assertThat(ApiKeyCrypto.parse("um_live_short_123")).isEmpty();
        assertThat(ApiKeyCrypto.parse("um_live_abc_shortsecret")).isEmpty();
    }

    @Test
    void hashAndVerifyWorkWithAndWithoutPepper() {
        ApiKeyCrypto.GeneratedKey key = ApiKeyCrypto.generate();

        String pepperedHash = ApiKeyCrypto.hashSecret(key.rawKey(), "prod-pepper-xyz");
        assertThat(pepperedHash).matches("^[0-9a-f]{64}$");
        assertThat(pepperedHash).doesNotContain(key.secretPart());
        assertThat(ApiKeyCrypto.verifySecret(key.rawKey(), pepperedHash, "prod-pepper-xyz")).isTrue();
        assertThat(ApiKeyCrypto.verifySecret(key.rawKey(), pepperedHash, "wrong-pepper")).isFalse();
        assertThat(ApiKeyCrypto.verifySecret(key.rawKey() + "x", pepperedHash, "prod-pepper-xyz")).isFalse();

        String plainHash = ApiKeyCrypto.hashSecret(key.rawKey(), "");
        assertThat(plainHash).matches("^[0-9a-f]{64}$");
        assertThat(ApiKeyCrypto.verifySecret(key.rawKey(), plainHash, "")).isTrue();
        assertThat(plainHash).isNotEqualTo(pepperedHash);
    }

    @Test
    void scopeValidationAcceptsOnlyContractScopes() {
        assertThat(ApiKeyCrypto.areValidScopes(List.of(
                "accounts:read",
                "accounts:create",
                "balances:read",
                "transfers:create",
                "transactions:read",
                "webhooks:manage"
        ))).isTrue();

        assertThat(ApiKeyCrypto.areValidScopes(List.of())).isFalse();
        assertThat(ApiKeyCrypto.areValidScopes(null)).isFalse();
        assertThat(ApiKeyCrypto.areValidScopes(List.of("accounts:read", "admin:all"))).isFalse();
    }
}
