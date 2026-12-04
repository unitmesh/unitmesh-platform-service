package io.unitmesh.platform.unit;

import com.nimbusds.jwt.JWTClaimsSet;
import io.unitmesh.platform.security.PlatformKeyService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProjectJwtClaimsTest {

    @Test
    void buildProjectJwtClaimsMatchesCrossServiceContract() throws Exception {
        Instant issuedAt = Instant.parse("2026-12-04T07:00:00Z");
        Instant expiresAt = issuedAt.plusSeconds(300);

        JWTClaimsSet claims = PlatformKeyService.buildProjectJwtClaims(
                "http://unitmesh-platform-service:8083",
                "proj-uuid-1234",
                "owner-uuid-5678",
                "AbCdEf123456",
                List.of("accounts:read", "transfers:create"),
                issuedAt,
                expiresAt
        );

        assertThat(claims.getIssuer()).isEqualTo("http://unitmesh-platform-service:8083");
        assertThat(claims.getSubject()).isEqualTo("proj-uuid-1234");
        assertThat(claims.getStringClaim("project_id")).isEqualTo("proj-uuid-1234");
        assertThat(claims.getStringClaim("owner_user_id")).isEqualTo("owner-uuid-5678");
        assertThat(claims.getStringClaim("key_prefix")).isEqualTo("AbCdEf123456");
        assertThat(claims.getStringListClaim("scopes")).containsExactly("accounts:read", "transfers:create");
        assertThat(claims.getStringClaim("token_type")).isEqualTo("PROJECT");
        assertThat(claims.getJWTID()).isNotBlank();
        assertThat(claims.getIssueTime().toInstant()).isEqualTo(issuedAt);
        assertThat(claims.getExpirationTime().toInstant()).isEqualTo(expiresAt);
    }
}
