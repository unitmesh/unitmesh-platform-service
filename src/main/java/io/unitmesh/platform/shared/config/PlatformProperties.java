package io.unitmesh.platform.shared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "unitmesh.platform")
public class PlatformProperties {

    private String jwtIssuer = "http://unitmesh-platform-service:8083";
    private long projectJwtTtlSeconds = 300L;
    private String apiKeyPepper = "";
    private String internalServiceToken = "";
    private String corsAllowedOrigins = "http://localhost:3000";
    private IdentityProperties identity = new IdentityProperties();
    private PaymentProperties payment = new PaymentProperties();
    private WebhookProperties webhook = new WebhookProperties();

    public String getJwtIssuer() {
        return jwtIssuer;
    }

    public void setJwtIssuer(String jwtIssuer) {
        this.jwtIssuer = jwtIssuer;
    }

    public long getProjectJwtTtlSeconds() {
        return projectJwtTtlSeconds;
    }

    public void setProjectJwtTtlSeconds(long projectJwtTtlSeconds) {
        this.projectJwtTtlSeconds = projectJwtTtlSeconds;
    }

    public String getApiKeyPepper() {
        return apiKeyPepper;
    }

    public void setApiKeyPepper(String apiKeyPepper) {
        this.apiKeyPepper = apiKeyPepper;
    }

    public String getInternalServiceToken() {
        return internalServiceToken;
    }

    public void setInternalServiceToken(String internalServiceToken) {
        this.internalServiceToken = internalServiceToken;
    }

    public String getCorsAllowedOrigins() {
        return corsAllowedOrigins;
    }

    public void setCorsAllowedOrigins(String corsAllowedOrigins) {
        this.corsAllowedOrigins = corsAllowedOrigins;
    }

    public List<String> getCorsAllowedOriginList() {
        if (corsAllowedOrigins == null || corsAllowedOrigins.isBlank()) {
            return List.of();
        }
        return List.of(corsAllowedOrigins.split(",")).stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public IdentityProperties getIdentity() {
        return identity;
    }

    public void setIdentity(IdentityProperties identity) {
        this.identity = identity;
    }

    public PaymentProperties getPayment() {
        return payment;
    }

    public void setPayment(PaymentProperties payment) {
        this.payment = payment;
    }

    public WebhookProperties getWebhook() {
        return webhook;
    }

    public void setWebhook(WebhookProperties webhook) {
        this.webhook = webhook;
    }

    public static class IdentityProperties {
        private String baseUrl = "http://unitmesh-identity-service:8081";
        private String jwksUrl = "http://unitmesh-identity-service:8081/.well-known/jwks.json";
        private String jwtIssuer = "http://unitmesh-identity-service:8081";
        private long jwksCacheTtlSeconds = 300L;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getJwksUrl() {
            return jwksUrl;
        }

        public void setJwksUrl(String jwksUrl) {
            this.jwksUrl = jwksUrl;
        }

        public String getJwtIssuer() {
            return jwtIssuer;
        }

        public void setJwtIssuer(String jwtIssuer) {
            this.jwtIssuer = jwtIssuer;
        }

        public long getJwksCacheTtlSeconds() {
            return jwksCacheTtlSeconds;
        }

        public void setJwksCacheTtlSeconds(long jwksCacheTtlSeconds) {
            this.jwksCacheTtlSeconds = jwksCacheTtlSeconds;
        }
    }

    public static class PaymentProperties {
        private String baseUrl = "http://unitmesh-payment-service:8082";

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }
    }

    public static class WebhookProperties {
        private boolean workerEnabled = true;
        private long pollIntervalMs = 5000L;
        private int batchSize = 50;
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 10000;
        private int maxAttempts = 10;

        public boolean isWorkerEnabled() {
            return workerEnabled;
        }

        public void setWorkerEnabled(boolean workerEnabled) {
            this.workerEnabled = workerEnabled;
        }

        public long getPollIntervalMs() {
            return pollIntervalMs;
        }

        public void setPollIntervalMs(long pollIntervalMs) {
            this.pollIntervalMs = pollIntervalMs;
        }

        public int getBatchSize() {
            return batchSize;
        }

        public void setBatchSize(int batchSize) {
            this.batchSize = batchSize;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }
    }
}
