package io.unitmesh.platform.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MySQLContainer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class BasePlatformIntegrationTest {

    protected static final String INTERNAL_TOKEN = "test-internal-service-token";
    protected static final String MOCK_IDENTITY_ISSUER = "http://mock-identity-service";

    static final MySQLContainer<?> MYSQL;
    static final HttpServer MOCK_SERVER;
    static final String MOCK_BASE_URL;

    static final List<RSAKey> IDENTITY_KEYS = new CopyOnWriteArrayList<>();
    static volatile RSAKey CURRENT_IDENTITY_KEY;

    static final List<CapturedWebhook> CAPTURED_WEBHOOKS = new CopyOnWriteArrayList<>();
    static final AtomicInteger WEBHOOK_HTTP_STATUS = new AtomicInteger(200);
    static final List<Map<String, Object>> MOCK_OAUTH_CLIENTS = new CopyOnWriteArrayList<>();
    static final List<Map<String, Object>> MOCK_PROJECT_ACCOUNTS = new CopyOnWriteArrayList<>();

    static {
        MYSQL = new MySQLContainer<>("mysql:8.0")
                .withDatabaseName("unitmesh_platform")
                .withUsername("unitmesh")
                .withPassword("unitmesh")
                .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci", "--default-time-zone=+00:00");
        MYSQL.start();

        CURRENT_IDENTITY_KEY = generateRsaKey("id-key-1");
        IDENTITY_KEYS.add(CURRENT_IDENTITY_KEY);

        try {
            MOCK_SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            registerMockRoutes(MOCK_SERVER);
            MOCK_SERVER.start();
            MOCK_BASE_URL = "http://127.0.0.1:" + MOCK_SERVER.getAddress().getPort();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to start mock HTTP server", ex);
        }
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @DynamicPropertySource
    static void registerDynamicProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () ->
                MYSQL.getJdbcUrl() + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=utf8");
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("unitmesh.platform.identity.base-url", () -> MOCK_BASE_URL);
        registry.add("unitmesh.platform.identity.jwks-url", () -> MOCK_BASE_URL + "/.well-known/jwks.json");
        registry.add("unitmesh.platform.identity.jwt-issuer", () -> MOCK_IDENTITY_ISSUER);
        registry.add("unitmesh.platform.payment.base-url", () -> MOCK_BASE_URL);
        registry.add("unitmesh.platform.internal-service-token", () -> INTERNAL_TOKEN);
    }

    protected static String webhookReceiverUrl() {
        return MOCK_BASE_URL + "/webhook-receiver";
    }

    protected static RSAKey rotateIdentityKey(String newKid) {
        RSAKey rotated = generateRsaKey(newKid);
        IDENTITY_KEYS.add(rotated);
        CURRENT_IDENTITY_KEY = rotated;
        return rotated;
    }

    protected static String mintUserJwt(String userId, String username, List<String> roles) {
        return mintUserJwt(CURRENT_IDENTITY_KEY, userId, username, roles, "ACTIVE");
    }

    protected static String mintUserJwt(RSAKey signingKey, String userId, String username, List<String> roles, String status) {
        try {
            Instant now = Instant.now();
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(MOCK_IDENTITY_ISSUER)
                    .subject(userId)
                    .jwtID(UUID.randomUUID().toString())
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plusSeconds(900)))
                    .claim("username", username)
                    .claim("email", username + "@unitmesh.test")
                    .claim("email_verified", true)
                    .claim("status", status)
                    .claim("roles", roles)
                    .claim("token_type", "USER")
                    .build();

            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build(),
                    claims
            );
            jwt.sign(new RSASSASigner(signingKey));
            return jwt.serialize();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to mint test JWT", ex);
        }
    }

    private static RSAKey generateRsaKey(String kid) {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048);
            KeyPair kp = kpg.generateKeyPair();
            return new RSAKey.Builder((RSAPublicKey) kp.getPublic())
                    .privateKey((RSAPrivateKey) kp.getPrivate())
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .keyID(kid)
                    .build();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void registerMockRoutes(HttpServer server) {
        ObjectMapper mapper = new ObjectMapper();

        server.createContext("/.well-known/jwks.json", exchange -> {
            List<JWK> pubKeys = new ArrayList<>();
            for (RSAKey key : IDENTITY_KEYS) {
                pubKeys.add(key.toPublicJWK());
            }
            String json = new JWKSet(pubKeys).toString();
            sendJson(exchange, 200, json);
        });

        server.createContext("/internal/v1/oauth-clients", exchange -> {
            if (!INTERNAL_TOKEN.equals(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"))) {
                sendJson(exchange, 401, "{\"success\":false,\"error\":{\"code\":\"UNAUTHENTICATED\",\"message\":\"Invalid token\"}}");
                return;
            }
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if ("POST".equalsIgnoreCase(method)) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                @SuppressWarnings("unchecked")
                Map<String, Object> req = mapper.readValue(body, Map.class);
                Map<String, Object> client = Map.of(
                        "clientId", "um_oauth_" + UUID.randomUUID().toString().substring(0, 8),
                        "clientSecret", "secret_once_" + UUID.randomUUID().toString().substring(0, 8),
                        "projectId", req.get("projectId"),
                        "clientName", req.get("clientName"),
                        "redirectUris", req.get("redirectUris"),
                        "scopes", req.get("scopes")
                );
                MOCK_OAUTH_CLIENTS.add(client);
                sendJson(exchange, 201, mapper.writeValueAsString(Map.of("success", true, "data", client)));
            } else if ("GET".equalsIgnoreCase(method)) {
                String query = exchange.getRequestURI().getQuery();
                String projectId = query != null && query.startsWith("projectId=") ? query.substring("projectId=".length()) : "";
                List<Map<String, Object>> filtered = MOCK_OAUTH_CLIENTS.stream()
                        .filter(c -> projectId.equals(c.get("projectId")))
                        .toList();
                sendJson(exchange, 200, mapper.writeValueAsString(Map.of("success", true, "data", filtered)));
            } else if ("DELETE".equalsIgnoreCase(method)) {
                String clientId = path.substring(path.lastIndexOf('/') + 1);
                MOCK_OAUTH_CLIENTS.removeIf(c -> clientId.equals(c.get("clientId")));
                sendJson(exchange, 200, mapper.writeValueAsString(Map.of("success", true, "data", Map.of("clientId", clientId, "revoked", true))));
            } else {
                sendJson(exchange, 405, "{}");
            }
        });

        server.createContext("/internal/v1/project-accounts", exchange -> {
            if (!INTERNAL_TOKEN.equals(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"))) {
                sendJson(exchange, 401, "{\"success\":false,\"error\":{\"code\":\"UNAUTHENTICATED\",\"message\":\"Invalid token\"}}");
                return;
            }
            String method = exchange.getRequestMethod();
            if ("POST".equalsIgnoreCase(method)) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                @SuppressWarnings("unchecked")
                Map<String, Object> req = mapper.readValue(body, Map.class);
                Map<String, Object> account = Map.of(
                        "id", UUID.randomUUID().toString(),
                        "accountNumber", "UM9876543210",
                        "projectId", req.get("projectId"),
                        "ownerUserId", req.get("ownerUserId"),
                        "accountType", "APPLICATION",
                        "currencyCode", req.get("currencyCode"),
                        "accountName", req.get("accountName"),
                        "availableBalance", "0.00",
                        "status", "ACTIVE"
                );
                MOCK_PROJECT_ACCOUNTS.add(account);
                sendJson(exchange, 201, mapper.writeValueAsString(Map.of("success", true, "data", account)));
            } else if ("GET".equalsIgnoreCase(method)) {
                String query = exchange.getRequestURI().getQuery();
                String projectId = query != null && query.startsWith("projectId=") ? query.substring("projectId=".length()) : "";
                List<Map<String, Object>> filtered = MOCK_PROJECT_ACCOUNTS.stream()
                        .filter(a -> projectId.equals(a.get("projectId")))
                        .toList();
                sendJson(exchange, 200, mapper.writeValueAsString(Map.of("success", true, "data", filtered)));
            } else {
                sendJson(exchange, 405, "{}");
            }
        });

        server.createContext("/webhook-receiver", exchange -> {
            String rawBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String signature = exchange.getRequestHeaders().getFirst("X-UnitMesh-Signature");
            String timestamp = exchange.getRequestHeaders().getFirst("X-UnitMesh-Timestamp");
            String eventId = exchange.getRequestHeaders().getFirst("X-UnitMesh-Event-Id");
            CAPTURED_WEBHOOKS.add(new CapturedWebhook(signature, timestamp, eventId, rawBody));
            int status = WEBHOOK_HTTP_STATUS.get();
            sendJson(exchange, status, status >= 200 && status < 300 ? "{\"received\":true}" : "{\"error\":\"simulated failure\"}");
        });
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    public record CapturedWebhook(
            String signature,
            String timestamp,
            String eventId,
            String rawBody
    ) {
    }
}
