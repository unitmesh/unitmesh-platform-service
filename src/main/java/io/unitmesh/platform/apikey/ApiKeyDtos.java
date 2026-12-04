package io.unitmesh.platform.apikey;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class ApiKeyDtos {

    private ApiKeyDtos() {
    }

    public record CreateApiKeyRequest(
            @NotBlank(message = "API key name is required")
            @Size(min = 2, max = 120, message = "API key name must be between 2 and 120 characters")
            String name,

            @NotEmpty(message = "At least one scope is required")
            List<String> scopes,

            @Min(value = 1, message = "expiresInDays must be at least 1")
            @Max(value = 3650, message = "expiresInDays must be at most 3650")
            Integer expiresInDays,

            Instant expiresAt
    ) {
    }

    public record ApiKeyCreatedResponse(
            String id,
            String projectId,
            String name,
            String keyPrefix,
            String apiKey,
            List<String> scopes,
            ApiKeyStatus status,
            Instant expiresAt,
            Instant createdAt
    ) {
    }

    public record ApiKeySummaryResponse(
            String id,
            String projectId,
            String name,
            String keyPrefix,
            List<String> scopes,
            ApiKeyStatus status,
            Instant expiresAt,
            Instant lastUsedAt,
            Instant revokedAt,
            Instant createdAt
    ) {
        public static ApiKeySummaryResponse from(ApiKey entity) {
            return new ApiKeySummaryResponse(
                    entity.getId(),
                    entity.getProjectId(),
                    entity.getName(),
                    entity.getKeyPrefix(),
                    entity.getScopes(),
                    entity.getStatus(),
                    entity.getExpiresAt(),
                    entity.getLastUsedAt(),
                    entity.getRevokedAt(),
                    entity.getCreatedAt()
            );
        }
    }

    public record ExchangeTokenRequest(
            String apiKey
    ) {
    }

    public record ProjectTokenResponse(
            String accessToken,
            String tokenType,
            long expiresIn,
            String projectId,
            String keyPrefix,
            List<String> scopes
    ) {
    }
}
