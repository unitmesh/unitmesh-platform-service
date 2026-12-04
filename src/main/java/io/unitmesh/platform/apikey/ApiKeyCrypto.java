package io.unitmesh.platform.apikey;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class ApiKeyCrypto {

    public static final String KEY_TYPE_PREFIX = "um_live_";
    public static final int PREFIX_LENGTH = 12;
    public static final int SECRET_LENGTH = 32;

    public static final Set<String> SUPPORTED_SCOPES = Set.of(
            "accounts:read",
            "accounts:create",
            "balances:read",
            "transfers:create",
            "transactions:read",
            "webhooks:manage"
    );

    public static final List<String> DEFAULT_PROJECT_PERMISSIONS = List.of(
            "accounts:read",
            "accounts:create",
            "balances:read",
            "transfers:create",
            "transactions:read",
            "webhooks:manage"
    );

    private static final char[] ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private ApiKeyCrypto() {
    }

    public record GeneratedKey(String rawKey, String keyPrefix, String secretPart) {
    }

    public record ParsedKey(String keyPrefix, String secretPart) {
    }

    public static GeneratedKey generate() {
        String prefix = randomString(PREFIX_LENGTH);
        String secret = randomString(SECRET_LENGTH);
        String raw = KEY_TYPE_PREFIX + prefix + "_" + secret;
        return new GeneratedKey(raw, prefix, secret);
    }

    public static Optional<ParsedKey> parse(String rawKey) {
        if (rawKey == null || !rawKey.startsWith(KEY_TYPE_PREFIX)) {
            return Optional.empty();
        }
        String remainder = rawKey.substring(KEY_TYPE_PREFIX.length());
        int underscore = remainder.indexOf('_');
        if (underscore <= 0 || underscore >= remainder.length() - 1) {
            return Optional.empty();
        }
        String prefix = remainder.substring(0, underscore);
        String secret = remainder.substring(underscore + 1);
        if (prefix.length() < 6 || prefix.length() > 32 || secret.length() < 16) {
            return Optional.empty();
        }
        return Optional.of(new ParsedKey(prefix, secret));
    }

    public static String hashSecret(String rawKey, String pepper) {
        try {
            byte[] data = rawKey.getBytes(StandardCharsets.UTF_8);
            byte[] digest;
            if (pepper != null && !pepper.isBlank()) {
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
                digest = mac.doFinal(data);
            } else {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                digest = md.digest(data);
            }
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to hash API key secret", ex);
        }
    }

    public static boolean verifySecret(String rawKey, String storedHash, String pepper) {
        if (rawKey == null || storedHash == null || storedHash.isBlank()) {
            return false;
        }
        String computed = hashSecret(rawKey, pepper);
        return MessageDigest.isEqual(
                computed.getBytes(StandardCharsets.UTF_8),
                storedHash.getBytes(StandardCharsets.UTF_8)
        );
    }

    public static boolean areValidScopes(List<String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return false;
        }
        for (String scope : scopes) {
            if (scope == null || !SUPPORTED_SCOPES.contains(scope)) {
                return false;
            }
        }
        return true;
    }

    private static String randomString(int length) {
        char[] chars = new char[length];
        for (int i = 0; i < length; i++) {
            chars[i] = ALPHABET[SECURE_RANDOM.nextInt(ALPHABET.length)];
        }
        return new String(chars);
    }
}
