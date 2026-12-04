package io.unitmesh.platform.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.unitmesh.platform.apikey.ApiKeyRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProjectAndApiKeyIntegrationTest extends BasePlatformIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApiKeyRepository apiKeyRepository;

    @Test
    void fullProjectCrudOwnershipIsolationApiKeyExchangeJwksVerificationAndRevocation() throws Exception {
        String aliceId = UUID.randomUUID().toString();
        String bobId = UUID.randomUUID().toString();
        String aliceJwt = mintUserJwt(aliceId, "alice", List.of("USER", "DEVELOPER"));
        String bobJwt = mintUserJwt(bobId, "bob", List.of("USER", "DEVELOPER"));
        String slug = "arcade-" + UUID.randomUUID().toString().substring(0, 8);

        // 1. Create project
        MvcResult createRes = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + aliceJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Arcade Hub",
                                "slug", slug,
                                "description", "Virtual arcade payments"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.ownerUserId").value(aliceId))
                .andExpect(jsonPath("$.data.slug").value(slug))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.meta.requestId").isNotEmpty())
                .andReturn();

        String projectId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .at("/data/id").asText();

        // 2. Duplicate slug rejected with 409 PROJECT_SLUG_TAKEN
        mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + aliceJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Arcade Hub 2",
                                "slug", slug
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("PROJECT_SLUG_TAKEN"));

        // 3. Ownership isolation: Bob gets 404 PROJECT_NOT_FOUND
        mockMvc.perform(get("/api/v1/projects/" + projectId)
                        .header("Authorization", "Bearer " + bobJwt))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PROJECT_NOT_FOUND"));

        mockMvc.perform(patch("/api/v1/projects/" + projectId)
                        .header("Authorization", "Bearer " + bobJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hijack\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PROJECT_NOT_FOUND"));

        // 4. Owner updates project & lists projects
        mockMvc.perform(patch("/api/v1/projects/" + projectId)
                        .header("Authorization", "Bearer " + aliceJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Arcade Hub Pro",
                                "description", "Updated description"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Arcade Hub Pro"));

        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer " + aliceJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.totalElements").value(1))
                .andExpect(jsonPath("$.data[0].id").value(projectId));

        // 5. Create API Key -> raw key returned ONCE, never stored in DB
        MvcResult keyCreateRes = mockMvc.perform(post("/api/v1/projects/" + projectId + "/api-keys")
                        .header("Authorization", "Bearer " + aliceJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Production Backend Key",
                                "scopes", List.of("accounts:read", "balances:read", "transfers:create"),
                                "expiresInDays", 30
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.apiKey").isString())
                .andExpect(jsonPath("$.data.keyPrefix").isNotEmpty())
                .andReturn();

        JsonNode keyData = objectMapper.readTree(keyCreateRes.getResponse().getContentAsString()).get("data");
        String keyId = keyData.get("id").asText();
        String keyPrefix = keyData.get("keyPrefix").asText();
        String rawApiKey = keyData.get("apiKey").asText();
        assertThat(rawApiKey).startsWith("um_live_" + keyPrefix + "_");

        // Verify DB does NOT contain raw API secret
        String storedHash = jdbcTemplate.queryForObject(
                "SELECT secret_hash FROM api_keys WHERE id = ?",
                String.class,
                keyId
        );
        assertThat(storedHash).isNotBlank().doesNotContain(rawApiKey).hasSize(64);

        // Listing API keys never returns raw secret or hash
        MvcResult listKeysRes = mockMvc.perform(get("/api/v1/projects/" + projectId + "/api-keys")
                        .header("Authorization", "Bearer " + aliceJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].keyPrefix").value(keyPrefix))
                .andReturn();
        assertThat(listKeysRes.getResponse().getContentAsString())
                .doesNotContain(rawApiKey)
                .doesNotContain(storedHash);

        // 6. Exchange API key via X-API-Key header for 5-minute RS256 Project JWT
        MvcResult tokenRes = mockMvc.perform(post("/api/v1/auth/api-key/token")
                        .header("X-API-Key", rawApiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresIn").value(300))
                .andExpect(jsonPath("$.data.projectId").value(projectId))
                .andExpect(jsonPath("$.data.keyPrefix").value(keyPrefix))
                .andReturn();

        String projectJwt = objectMapper.readTree(tokenRes.getResponse().getContentAsString())
                .at("/data/accessToken").asText();

        // 7. Verify Project JWT against Platform JWKS (/.well-known/jwks.json)
        MvcResult jwksRes = mockMvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andReturn();
        JWKSet jwkSet = JWKSet.parse(jwksRes.getResponse().getContentAsString());

        SignedJWT signedJWT = SignedJWT.parse(projectJwt);
        JWK matchingJwk = jwkSet.getKeyByKeyId(signedJWT.getHeader().getKeyID());
        assertThat(matchingJwk).isNotNull();
        assertThat(signedJWT.verify(new RSASSAVerifier(((RSAKey) matchingJwk).toRSAPublicKey()))).isTrue();

        JWTClaimsSet claims = signedJWT.getJWTClaimsSet();
        assertThat(claims.getSubject()).isEqualTo(projectId);
        assertThat(claims.getStringClaim("project_id")).isEqualTo(projectId);
        assertThat(claims.getStringClaim("owner_user_id")).isEqualTo(aliceId);
        assertThat(claims.getStringClaim("key_prefix")).isEqualTo(keyPrefix);
        assertThat(claims.getStringClaim("token_type")).isEqualTo("PROJECT");
        assertThat(claims.getStringListClaim("scopes"))
                .containsExactly("accounts:read", "balances:read", "transfers:create");
        long lifetimeSeconds = claims.getExpirationTime().toInstant().getEpochSecond()
                - claims.getIssueTime().toInstant().getEpochSecond();
        assertThat(lifetimeSeconds).isEqualTo(300L);

        // 8. Also test exchange via JSON body { "apiKey": "..." }
        mockMvc.perform(post("/api/v1/auth/api-key/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("apiKey", rawApiKey))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());

        // Verify last_used_at was updated & logged in api_request_logs
        var persistedKey = apiKeyRepository.findById(keyId).orElseThrow();
        assertThat(persistedKey.getLastUsedAt()).isNotNull();

        mockMvc.perform(get("/api/v1/projects/" + projectId + "/logs")
                        .header("Authorization", "Bearer " + aliceJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.totalElements").value(2))
                .andExpect(jsonPath("$.data[0].path").value("/api/v1/auth/api-key/token"))
                .andExpect(jsonPath("$.data[0].statusCode").value(200));

        // 9. Revoke API key -> subsequent exchange fails with 401 API_KEY_INVALID
        mockMvc.perform(delete("/api/v1/projects/" + projectId + "/api-keys/" + keyId)
                        .header("Authorization", "Bearer " + aliceJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REVOKED"));

        mockMvc.perform(post("/api/v1/auth/api-key/token")
                        .header("X-API-Key", rawApiKey))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("API_KEY_INVALID"));

        // 10. Expired API key fails with 401 API_KEY_EXPIRED
        MvcResult expKeyRes = mockMvc.perform(post("/api/v1/projects/" + projectId + "/api-keys")
                        .header("Authorization", "Bearer " + aliceJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Short Lived Key",
                                "scopes", List.of("accounts:read"),
                                "expiresInDays", 1
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode expKeyData = objectMapper.readTree(expKeyRes.getResponse().getContentAsString()).get("data");
        String expKeyId = expKeyData.get("id").asText();
        String expRawKey = expKeyData.get("apiKey").asText();

        // Force expiry in DB to past
        jdbcTemplate.update(
                "UPDATE api_keys SET expires_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)),
                expKeyId
        );

        mockMvc.perform(post("/api/v1/auth/api-key/token")
                        .header("X-API-Key", expRawKey))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("API_KEY_EXPIRED"));
    }

    @Test
    void oauthClientsApplicationAccountsAndIdentityJwksRotationWork() throws Exception {
        String devId = UUID.randomUUID().toString();
        String devJwt = mintUserJwt(devId, "devuser", List.of("USER", "DEVELOPER"));
        String slug = "saas-" + UUID.randomUUID().toString().substring(0, 8);

        MvcResult createRes = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + devJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "SaaS App",
                                "slug", slug
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .at("/data/id").asText();

        // OAuth client CRUD via Identity Service internal API
        MvcResult oauthCreateRes = mockMvc.perform(post("/api/v1/projects/" + projectId + "/oauth-clients")
                        .header("Authorization", "Bearer " + devJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "clientName", "SaaS Web Login",
                                "redirectUris", List.of("https://saas.example.com/callback"),
                                "scopes", List.of("accounts:read", "balances:read")
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.clientName").value("SaaS Web Login"))
                .andExpect(jsonPath("$.data.clientId").isNotEmpty())
                .andReturn();
        String clientId = objectMapper.readTree(oauthCreateRes.getResponse().getContentAsString())
                .at("/data/clientId").asText();

        mockMvc.perform(get("/api/v1/projects/" + projectId + "/oauth-clients")
                        .header("Authorization", "Bearer " + devJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].clientId").value(clientId));

        mockMvc.perform(delete("/api/v1/projects/" + projectId + "/oauth-clients/" + clientId)
                        .header("Authorization", "Bearer " + devJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.revoked").value(true));

        // Application Account creation & listing via Payment Service internal API
        mockMvc.perform(post("/api/v1/projects/" + projectId + "/accounts")
                        .header("Authorization", "Bearer " + devJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currencyCode", "USD",
                                "accountName", "SaaS Treasury"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accountType").value("APPLICATION"))
                .andExpect(jsonPath("$.data.currencyCode").value("USD"))
                .andExpect(jsonPath("$.data.availableBalance").value("0.00"));

        mockMvc.perform(get("/api/v1/projects/" + projectId + "/accounts")
                        .header("Authorization", "Bearer " + devJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].accountName").value("SaaS Treasury"));

        // Identity JWKS key rotation test: rotate key and immediately authenticate with new kid
        RSAKey rotatedKey = rotateIdentityKey("id-key-rotated-" + UUID.randomUUID().toString().substring(0, 6));
        String rotatedJwt = mintUserJwt(rotatedKey, devId, "devuser", List.of("USER", "DEVELOPER"), "ACTIVE");

        mockMvc.perform(get("/api/v1/projects/" + projectId)
                        .header("Authorization", "Bearer " + rotatedJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(projectId));
    }
}
