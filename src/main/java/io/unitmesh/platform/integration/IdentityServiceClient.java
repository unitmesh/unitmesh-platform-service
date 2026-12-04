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
public class IdentityServiceClient {

    private final RestClient restClient;
    private final PlatformProperties properties;
    private final ObjectMapper objectMapper;

    public IdentityServiceClient(
            RestClient.Builder restClientBuilder,
            PlatformProperties properties,
            ObjectMapper objectMapper
    ) {
        this.restClient = restClientBuilder.build();
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public Object createOAuthClient(
            String projectId,
            String ownerUserId,
            IntegrationDtos.CreateOAuthClientRequest request
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("projectId", projectId);
        body.put("ownerUserId", ownerUserId);
        body.put("clientName", request.clientName());
        body.put("redirectUris", request.redirectUris());
        body.put("scopes", request.scopes());

        String url = properties.getIdentity().getBaseUrl() + "/internal/v1/oauth-clients";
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
            throw mapUpstreamException("Identity Service failed to create OAuth client", ex);
        } catch (Exception ex) {
            throw new PlatformException(ErrorCode.UPSTREAM_SERVICE_ERROR, "Identity Service unavailable: " + ex.getMessage());
        }
    }

    public Object listOAuthClients(String projectId) {
        String url = properties.getIdentity().getBaseUrl() + "/internal/v1/oauth-clients?projectId=" + projectId;
        try {
            String raw = restClient.get()
                    .uri(url)
                    .header(InternalServiceAuthFilter.HEADER_NAME, properties.getInternalServiceToken())
                    .header(RequestIdHolder.HEADER_NAME, RequestIdHolder.getOrGenerate())
                    .retrieve()
                    .body(String.class);
            return unwrapData(raw);
        } catch (RestClientResponseException ex) {
            throw mapUpstreamException("Identity Service failed to list OAuth clients", ex);
        } catch (Exception ex) {
            throw new PlatformException(ErrorCode.UPSTREAM_SERVICE_ERROR, "Identity Service unavailable: " + ex.getMessage());
        }
    }

    public Object deleteOAuthClient(String clientId) {
        String url = properties.getIdentity().getBaseUrl() + "/internal/v1/oauth-clients/" + clientId;
        try {
            String raw = restClient.delete()
                    .uri(url)
                    .header(InternalServiceAuthFilter.HEADER_NAME, properties.getInternalServiceToken())
                    .header(RequestIdHolder.HEADER_NAME, RequestIdHolder.getOrGenerate())
                    .retrieve()
                    .body(String.class);
            Object unwrapped = unwrapData(raw);
            return unwrapped != null ? unwrapped : Map.of("clientId", clientId, "revoked", true);
        } catch (RestClientResponseException ex) {
            throw mapUpstreamException("Identity Service failed to revoke OAuth client", ex);
        } catch (Exception ex) {
            throw new PlatformException(ErrorCode.UPSTREAM_SERVICE_ERROR, "Identity Service unavailable: " + ex.getMessage());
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
