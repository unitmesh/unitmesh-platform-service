package io.unitmesh.platform.shared.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class PlatformMetrics {

    private final MeterRegistry registry;
    private final Timer webhookDeliveryTimer;

    public PlatformMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.webhookDeliveryTimer = Timer.builder("unitmesh.platform.webhook.delivery.latency")
                .description("Latency of outbound webhook HTTP deliveries")
                .register(registry);
    }

    public void recordApiKeyExchange(String outcome) {
        Counter.builder("unitmesh.platform.apikey.exchange.total")
                .tag("outcome", outcome)
                .register(registry)
                .increment();
    }

    public void recordEventIngested(String eventType, boolean duplicate) {
        Counter.builder("unitmesh.platform.events.ingested.total")
                .tag("event_type", eventType)
                .tag("duplicate", String.valueOf(duplicate))
                .register(registry)
                .increment();
    }

    public void recordWebhookDelivery(String status, long latencyMs) {
        Counter.builder("unitmesh.platform.webhook.deliveries.total")
                .tag("status", status)
                .register(registry)
                .increment();
        webhookDeliveryTimer.record(Duration.ofMillis(Math.max(0, latencyMs)));
    }
}
