package io.unitmesh.platform.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.unitmesh.platform.shared.config.PlatformProperties;
import io.unitmesh.platform.shared.exception.ErrorCode;
import io.unitmesh.platform.shared.exception.PlatformException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.text.ParseException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PlatformKeyService {

    private static final Logger log = LoggerFactory.getLogger(PlatformKeyService.class);
    private static final String PEM_PUBLIC_HEADER = "-----BEGIN PUBLIC KEY-----";
    private static final String PEM_PUBLIC_FOOTER = "-----END PUBLIC KEY-----";
    private static final String PEM_PRIVATE_HEADER = "-----BEGIN PRIVATE KEY-----";
    private static final String PEM_PRIVATE_FOOTER = "-----END PRIVATE KEY-----";

    private final PlatformSigningKeyRepository repository;
    private final PlatformProperties properties;

    private volatile RSAKey activeSigningKey;
    private final Map<String, RSAKey> verifyingKeys = new ConcurrentHashMap<>();

    public PlatformKeyService(PlatformSigningKeyRepository repository, PlatformProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    @Transactional
    public synchronized RSAKey getOrCreateActiveKey() {
        if (activeSigningKey != null) {
            return activeSigningKey;
        }
        reloadKeysInternal();
        if (activeSigningKey != null) {
            return activeSigningKey;
        }
        PlatformSigningKey created = generateAndPersistKey();
        RSAKey rsaKey = toRsaKey(created);
        this.activeSigningKey = rsaKey;
        this.verifyingKeys.put(rsaKey.getKeyID(), rsaKey);
        log.info("Generated initial Platform RS256 signing key kid={}", rsaKey.getKeyID());
        return rsaKey;
    }

    @Transactional
    public synchronized String rotateSigningKey() {
        Instant now = Instant.now();
        List<PlatformSigningKey> currentActive = repository.findByStatusInOrderByCreatedAtDesc(
                List.of(SigningKeyStatus.ACTIVE)
        );
        for (PlatformSigningKey old : currentActive) {
            old.setStatus(SigningKeyStatus.VERIFY_ONLY);
            old.setRotatedAt(now);
            repository.save(old);
        }
        PlatformSigningKey next = generateAndPersistKey();
        RSAKey nextRsa = toRsaKey(next);
        this.activeSigningKey = nextRsa;
        this.verifyingKeys.put(nextRsa.getKeyID(), nextRsa);
        log.info("Rotated Platform RS256 signing key to kid={}", nextRsa.getKeyID());
        return nextRsa.getKeyID();
    }

    @Transactional
    public Map<String, Object> getPublicJwks() {
        getOrCreateActiveKey();
        List<PlatformSigningKey> publishable = repository.findByStatusInOrderByCreatedAtDesc(
                List.of(SigningKeyStatus.ACTIVE, SigningKeyStatus.VERIFY_ONLY)
        );
        List<JWK> jwks = new ArrayList<>();
        for (PlatformSigningKey keyEntity : publishable) {
            RSAKey rsa = toRsaKey(keyEntity);
            verifyingKeys.put(rsa.getKeyID(), rsa);
            jwks.add(rsa.toPublicJWK());
        }
        return new JWKSet(jwks).toJSONObject();
    }

    @Transactional
    public String signProjectJwt(
            String projectId,
            String ownerUserId,
            String keyPrefix,
            List<String> scopes
    ) {
        RSAKey signingKey = getOrCreateActiveKey();
        Instant now = Instant.now();
        long ttl = properties.getProjectJwtTtlSeconds();
        Instant expiresAt = now.plusSeconds(ttl);

        JWTClaimsSet claims = buildProjectJwtClaims(
                properties.getJwtIssuer(),
                projectId,
                ownerUserId,
                keyPrefix,
                scopes,
                now,
                expiresAt
        );

        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT)
                .keyID(signingKey.getKeyID())
                .build();

        SignedJWT signedJWT = new SignedJWT(header, claims);
        try {
            signedJWT.sign(new RSASSASigner(signingKey));
            return signedJWT.serialize();
        } catch (JOSEException ex) {
            throw new PlatformException(ErrorCode.INTERNAL_ERROR, "Failed to sign Project JWT");
        }
    }

    public static JWTClaimsSet buildProjectJwtClaims(
            String issuer,
            String projectId,
            String ownerUserId,
            String keyPrefix,
            List<String> scopes,
            Instant issuedAt,
            Instant expiresAt
    ) {
        return new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(projectId)
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .claim("project_id", projectId)
                .claim("owner_user_id", ownerUserId)
                .claim("key_prefix", keyPrefix)
                .claim("scopes", scopes)
                .claim("token_type", "PROJECT")
                .build();
    }

    public JWTClaimsSet verifyProjectJwt(String token) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            String kid = jwt.getHeader().getKeyID();
            RSAKey key = verifyingKeys.get(kid);
            if (key == null) {
                reloadKeysInternal();
                key = verifyingKeys.get(kid);
            }
            if (key == null) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Unknown project token signing key");
            }
            if (!jwt.verify(new RSASSAVerifier(key.toRSAPublicKey()))) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Invalid project token signature");
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            if (claims.getExpirationTime() == null || claims.getExpirationTime().toInstant().isBefore(Instant.now())) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Project token has expired");
            }
            if (!properties.getJwtIssuer().equals(claims.getIssuer())) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Invalid project token issuer");
            }
            if (!"PROJECT".equals(claims.getStringClaim("token_type"))) {
                throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Unexpected token_type");
            }
            return claims;
        } catch (PlatformException ex) {
            throw ex;
        } catch (ParseException | JOSEException ex) {
            throw new PlatformException(ErrorCode.UNAUTHENTICATED, "Invalid project JWT");
        }
    }

    private void reloadKeysInternal() {
        List<PlatformSigningKey> keys = repository.findByStatusInOrderByCreatedAtDesc(
                List.of(SigningKeyStatus.ACTIVE, SigningKeyStatus.VERIFY_ONLY)
        );
        for (PlatformSigningKey entity : keys) {
            RSAKey rsa = toRsaKey(entity);
            verifyingKeys.put(rsa.getKeyID(), rsa);
            if (entity.getStatus() == SigningKeyStatus.ACTIVE && activeSigningKey == null) {
                activeSigningKey = rsa;
            }
        }
    }

    private PlatformSigningKey generateAndPersistKey() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048);
            KeyPair keyPair = kpg.generateKeyPair();

            String kid = "um-plat-" + UUID.randomUUID().toString().substring(0, 12);
            String pubPem = toPem(PEM_PUBLIC_HEADER, PEM_PUBLIC_FOOTER, keyPair.getPublic().getEncoded());
            String privPem = toPem(PEM_PRIVATE_HEADER, PEM_PRIVATE_FOOTER, keyPair.getPrivate().getEncoded());

            PlatformSigningKey entity = new PlatformSigningKey(
                    UUID.randomUUID().toString(),
                    kid,
                    "RS256",
                    pubPem,
                    privPem,
                    SigningKeyStatus.ACTIVE,
                    Instant.now()
            );
            return repository.save(entity);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate RSA signing key", ex);
        }
    }

    private static RSAKey toRsaKey(PlatformSigningKey entity) {
        try {
            KeyFactory kf = KeyFactory.getInstance("RSA");
            byte[] pubBytes = fromPem(entity.getPublicKeyPem(), PEM_PUBLIC_HEADER, PEM_PUBLIC_FOOTER);
            byte[] privBytes = fromPem(entity.getPrivateKeyPem(), PEM_PRIVATE_HEADER, PEM_PRIVATE_FOOTER);
            RSAPublicKey pub = (RSAPublicKey) kf.generatePublic(new X509EncodedKeySpec(pubBytes));
            RSAPrivateKey priv = (RSAPrivateKey) kf.generatePrivate(new PKCS8EncodedKeySpec(privBytes));
            return new RSAKey.Builder(pub)
                    .privateKey(priv)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .keyID(entity.getKeyId())
                    .build();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to decode RSA key " + entity.getKeyId(), ex);
        }
    }

    private static String toPem(String header, String footer, byte[] encoded) {
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(encoded);
        return header + "\n" + base64 + "\n" + footer;
    }

    private static byte[] fromPem(String pem, String header, String footer) {
        String stripped = pem
                .replace(header, "")
                .replace(footer, "")
                .replaceAll("\\s+", "");
        return Base64.getDecoder().decode(stripped);
    }
}
