package io.unitmesh.platform.webhook;

public enum WebhookDeliveryStatus {
    PENDING,
    DELIVERED,
    FAILED,
    DEAD_LETTER
}
