package io.unitmesh.platform.integration;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "consumed_integration_events")
public class ConsumedIntegrationEvent {

    @Id
    @Column(name = "id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String id;

    @Column(name = "event_id", nullable = false, length = 36, columnDefinition = "CHAR(36)", unique = true)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "producer", nullable = false, length = 100)
    private String producer;

    @Column(name = "aggregate_id", length = 64)
    private String aggregateId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "consumed_at", nullable = false)
    private Instant consumedAt;

    public ConsumedIntegrationEvent() {
    }

    public ConsumedIntegrationEvent(
            String id,
            String eventId,
            String eventType,
            String producer,
            String aggregateId,
            Instant occurredAt,
            Instant consumedAt
    ) {
        this.id = id;
        this.eventId = eventId;
        this.eventType = eventType;
        this.producer = producer;
        this.aggregateId = aggregateId;
        this.occurredAt = occurredAt;
        this.consumedAt = consumedAt;
    }

    public String getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getProducer() {
        return producer;
    }

    public String getAggregateId() {
        return aggregateId;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }
}
