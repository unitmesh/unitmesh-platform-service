package io.unitmesh.platform.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.unitmesh.platform.security.InternalServiceAuthFilter;
import io.unitmesh.platform.shared.config.PlatformProperties;
import io.unitmesh.platform.shared.exception.ErrorCode;
import io.unitmesh.platform.shared.exception.PlatformException;
import io.unitmesh.platform.shared.web.RequestIdHolder;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class PaymentServiceClient {

    private final RestClient restClient;
    private final PlatformProperties properties;
    private final ObjectMapper objectMapper;

    public PaymentServiceClient(
            RestClient.Builder restClientBuilder,
            PlatformProperties properties,
            ObjectMapper objectMapper
    ) {
        this.restClient = restClientBuilder.build();
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public Object createProjectAccount(
            String projectId,
            String ownerUserId,
            IntegrationDtos.CreateProjectAccountRequest request
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("projectId", projectId);
        body.put("ownerUserId", ownerUserId);
        body.put("currencyCode", request.currencyCode().trim().toUpperCase());
        body.put("accountName", request.accountName().trim());

        String url = properties.getPayment().getBaseUrl() + "/internal/v1/project-accounts";
        try {
            String raw = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(InternalServiceAuthFilter.HEADER_NAME, properties.getInternalServiceToken())
                    .header(RequestIdHolder.HEADER_NAME, RequestIdHolder.getOrGenerate())
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return unwrapData(raw);
        } catch (RestClientResponseException ex) {
            throw mapUpstreamException("Payment Service failed to create project application account", ex);
        } catch (Exception ex) {
            throw new PlatformException(ErrorCode.UPSTREAM_SERVICE_ERROR, "Payment Service unavailable: " + ex.getMessage());
        }
    }

    public Object listProjectAccounts(String projectId) {
        String url = properties.getPayment().getBaseUrl() + "/internal/v1/project-accounts?projectId=" + projectId;
        try {
            String raw = restClient.get()
                    .uri(url)
                    .header(InternalServiceAuthFilter.HEADER_NAME, properties.getInternalServiceToken())
                    .header(RequestIdHolder.HEADER_NAME, RequestIdHolder.getOrGenerate())
                    .retrieve()
                    .body(String.class);
            return unwrapData(raw);
        } catch (RestClientResponseException ex) {
            throw mapUpstreamException("Payment Service failed to list project application accounts", ex);
        } catch (Exception ex) {
            throw new PlatformException(ErrorCode.UPSTREAM_SERVICE_ERROR, "Payment Service unavailable: " + ex.getMessage());
        }
    }

    private Object unwrapData(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            if (root.isObject() && root.has("success") && root.has("data")) {
                return objectMapper.treeToValue(root.get("data"), Object.class);
            }
            return objectMapper.treeToValue(root, Object.class);
        } catch (Exception ex) {
            return raw;
        }
    }

    private PlatformException mapUpstreamException(String prefix, RestClientResponseException ex) {
        String message = prefix + " (HTTP " + ex.getStatusCode().value() + ")";
        try {
            JsonNode root = objectMapper.readTree(ex.getResponseBodyAsString());
            if (root.has("error") && root.get("error").has("message")) {
                message = root.get("error").get("message").asText();
            }
        } catch (Exception ignored) {
            // Keep default message
        }
        if (ex.getStatusCode().value() == 400 || ex.getStatusCode().value() == 422) {
            return new PlatformException(ErrorCode.VALIDATION_ERROR, message);
        }
        return new PlatformException(ErrorCode.UPSTREAM_SERVICE_ERROR, message);
    }
}
