package io.unitmesh.platform.webhook;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class WebhookDtos {

    private WebhookDtos() {
    }

    public record CreateWebhookRequest(
            @NotBlank(message = "Webhook URL is required")
            @Pattern(regexp = "^https?://.+", message = "Webhook URL must start with http:// or https://")
            @Size(max = 512, message = "Webhook URL must be at most 512 characters")
            String url,

            @Size(max = 255, message = "Description must be at most 255 characters")
            String description,

            @NotEmpty(message = "At least one subscribed event is required")
            List<String> subscribedEvents
    ) {
    }

    public record UpdateWebhookRequest(
            @Pattern(regexp = "^https?://.+", message = "Webhook URL must start with http:// or https://")
            @Size(max = 512, message = "Webhook URL must be at most 512 characters")
            String url,

            @Size(max = 255, message = "Description must be at most 255 characters")
            String description,

            List<String> subscribedEvents,

            WebhookStatus status,

            Boolean rotateSecret
    ) {
    }

    public record WebhookCreatedResponse(
            String id,
            String projectId,
            String url,
            String description,
            List<String> subscribedEvents,
            String signingSecret,
            WebhookStatus status,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record WebhookResponse(
            String id,
            String projectId,
            String url,
            String description,
            List<String> subscribedEvents,
            String signingSecretHint,
            String rotatedSigningSecret,
            WebhookStatus status,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static WebhookResponse from(Webhook entity, String rotatedSecret) {
            return new WebhookResponse(
                    entity.getId(),
                    entity.getProjectId(),
                    entity.getUrl(),
                    entity.getDescription(),
                    entity.getSubscribedEvents(),
                    WebhookSigner.maskSecret(entity.getSigningSecret()),
                    rotatedSecret,
                    entity.getStatus(),
                    entity.getCreatedAt(),
                    entity.getUpdatedAt()
            );
        }
    }

    public record WebhookDeliveryResponse(
            String id,
            String webhookId,
            String projectId,
            String eventId,
            String eventType,
            WebhookDeliveryStatus status,
            int attemptCount,
            int maxAttempts,
            Instant nextAttemptAt,
            Integer lastHttpStatus,
            Long lastLatencyMs,
            String lastError,
            Instant lastAttemptAt,
            Instant deliveredAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static WebhookDeliveryResponse from(WebhookDelivery entity) {
            return new WebhookDeliveryResponse(
                    entity.getId(),
                    entity.getWebhookId(),
                    entity.getProjectId(),
                    entity.getEventId(),
                    entity.getEventType(),
                    entity.getStatus(),
                    entity.getAttemptCount(),
                    entity.getMaxAttempts(),
                    entity.getNextAttemptAt(),
                    entity.getLastHttpStatus(),
                    entity.getLastLatencyMs(),
                    entity.getLastError(),
                    entity.getLastAttemptAt(),
                    entity.getDeliveredAt(),
                    entity.getCreatedAt(),
                    entity.getUpdatedAt()
            );
        }
    }
}
