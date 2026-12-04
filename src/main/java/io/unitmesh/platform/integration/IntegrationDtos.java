package io.unitmesh.platform.integration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class IntegrationDtos {

    private IntegrationDtos() {
    }

    public record IntegrationEventRequest(
            @NotBlank(message = "eventId is required")
            String eventId,

            String eventType,

            Instant occurredAt,

            @NotBlank(message = "producer is required")
            String producer,

            String aggregateId,

            Map<String, Object> payload
    ) {
    }

    public record EventIngestResponse(
            String eventId,
            String eventType,
            boolean duplicate,
            int deliveriesScheduled
    ) {
    }

    public record CreateOAuthClientRequest(
            @NotBlank(message = "clientName is required")
            @Size(min = 2, max = 120, message = "clientName must be between 2 and 120 characters")
            String clientName,

            @NotEmpty(message = "At least one redirect URI is required")
            List<String> redirectUris,

            @NotEmpty(message = "At least one scope is required")
            List<String> scopes
    ) {
    }

    public record CreateProjectAccountRequest(
            @NotBlank(message = "currencyCode is required")
            @Size(min = 2, max = 32, message = "currencyCode must be between 2 and 32 characters")
            String currencyCode,

            @NotBlank(message = "accountName is required")
            @Size(min = 2, max = 120, message = "accountName must be between 2 and 120 characters")
            String accountName
    ) {
    }
}
