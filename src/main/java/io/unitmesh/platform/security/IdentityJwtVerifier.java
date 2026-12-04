package io.unitmesh.platform.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.unitmesh.platform.shared.config.PlatformProperties;
import io.unitmesh.platform.shared.exception.ErrorCode;
import io.unitmesh.platform.shared.exception.PlatformException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.text.ParseException;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class IdentityJwtVerifier {

    private static final Logger log = LoggerFactory.getLogger(IdentityJwtVerifier.class);

    private final PlatformProperties properties;
    private final RestClient restClient;

    private final Map<String, RSAKey> keyCache = new ConcurrentHashMap<>();
    private volatile Instant lastFetchedAt = Instant.EPOCH;

    public IdentityJwtVerifier(PlatformProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
    }

    public AuthenticatedPrincipal verify(String token) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            String kid = jwt.getHeader().getKeyID();
            RSAKey rsaKey = resolveKey(kid);
            if (rsaKey == null) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Unable to resolve JWT signing key");
            }

            if (!jwt.verify(new RSASSAVerifier(rsaKey.toRSAPublicKey()))) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Invalid JWT signature");
            }

            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            if (claims.getExpirationTime() == null || claims.getExpirationTime().toInstant().isBefore(Instant.now())) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "JWT has expired");
            }

            String expectedIssuer = properties.getIdentity().getJwtIssuer();
            if (expectedIssuer != null && !expectedIssuer.isBlank() && !expectedIssuer.equals(claims.getIssuer())) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Invalid JWT issuer");
            }

            String userId = claims.getSubject();
            if (userId == null || userId.isBlank()) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "JWT subject missing");
            }

            String username = claims.getStringClaim("username");
            String email = claims.getStringClaim("email");
            String status = claims.getStringClaim("status");
            Boolean emailVerified = claims.getBooleanClaim("email_verified");
            String tokenType = claims.getStringClaim("token_type");
            List<String> roles = extractStringList(claims, "roles");
            List<String> scopes = extractStringList(claims, "scopes");

            if ("SUSPENDED".equalsIgnoreCase(status)) {
                throw new PlatformException(ErrorCode.FORBIDDEN, "User account is suspended");
            }

            return new AuthenticatedPrincipal(
                    userId,
                    username,
                    email,
                    status != null ? status : "ACTIVE",
                    Boolean.TRUE.equals(emailVerified),
                    roles,
                    tokenType != null ? tokenType : "USER",
                    null,
                    scopes
            );
        } catch (PlatformException ex) {
            throw ex;
        } catch (ParseException | JOSEException ex) {
            throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Invalid authentication token");
        }
    }

    private RSAKey resolveKey(String kid) {
        long ttlSeconds = properties.getIdentity().getJwksCacheTtlSeconds();
        boolean expired = Instant.now().isAfter(lastFetchedAt.plusSeconds(ttlSeconds));
        if (expired || keyCache.isEmpty()) {
            refreshJwks();
        }
        RSAKey key = findKey(kid);
        if (key == null) {
            // Key rotation support: refresh once immediately on unknown kid
            refreshJwks();
            key = findKey(kid);
        }
        return key;
    }

    private RSAKey findKey(String kid) {
        if (kid != null && !kid.isBlank()) {
            return keyCache.get(kid);
        }
        return keyCache.values().stream().findFirst().orElse(null);
    }

    public synchronized void refreshJwks() {
        String jwksUrl = properties.getIdentity().getJwksUrl();
        try {
            String body = restClient.get()
                    .uri(jwksUrl)
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                log.warn("Empty JWKS response from {}", jwksUrl);
                return;
            }
            JWKSet jwkSet = JWKSet.parse(body);
            Map<String, RSAKey> updated = new ConcurrentHashMap<>();
            for (JWK jwk : jwkSet.getKeys()) {
                if (jwk instanceof RSAKey rsaKey) {
                    String keyId = rsaKey.getKeyID() != null ? rsaKey.getKeyID() : "default";
                    updated.put(keyId, rsaKey);
                }
            }
            if (!updated.isEmpty()) {
                keyCache.clear();
                keyCache.putAll(updated);
                lastFetchedAt = Instant.now();
                log.debug("Refreshed Identity JWKS cache with {} key(s) from {}", updated.size(), jwksUrl);
            }
        } catch (Exception ex) {
            log.warn("Failed to refresh Identity JWKS from {}: {}", jwksUrl, ex.getMessage());
        }
    }

    public void clearCache() {
        keyCache.clear();
        lastFetchedAt = Instant.EPOCH;
    }

    private static List<String> extractStringList(JWTClaimsSet claims, String name) {
        try {
            List<String> values = claims.getStringListClaim(name);
            return values != null ? values : Collections.emptyList();
        } catch (ParseException ex) {
            return Collections.emptyList();
        }
    }
}
