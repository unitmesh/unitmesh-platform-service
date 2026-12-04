package io.unitmesh.platform.integration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.unitmesh.platform.project.Project;
import io.unitmesh.platform.project.ProjectRepository;
import io.unitmesh.platform.project.ProjectStatus;
import io.unitmesh.platform.shared.config.PlatformProperties;
import io.unitmesh.platform.shared.exception.ErrorCode;
import io.unitmesh.platform.shared.exception.PlatformException;
import io.unitmesh.platform.shared.metrics.PlatformMetrics;
import io.unitmesh.platform.webhook.Webhook;
import io.unitmesh.platform.webhook.WebhookDelivery;
import io.unitmesh.platform.webhook.WebhookDeliveryRepository;
import io.unitmesh.platform.webhook.WebhookDeliveryStatus;
import io.unitmesh.platform.webhook.WebhookRepository;
import io.unitmesh.platform.webhook.WebhookStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class WebhookEventIngestionService {

    private static final Logger log = LoggerFactory.getLogger(WebhookEventIngestionService.class);

    private final ConsumedIntegrationEventRepository consumedEventRepository;
    private final WebhookRepository webhookRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final ProjectRepository projectRepository;
    private final PlatformProperties properties;
    private final ObjectMapper objectMapper;
    private final PlatformMetrics metrics;

    public WebhookEventIngestionService(
            ConsumedIntegrationEventRepository consumedEventRepository,
            WebhookRepository webhookRepository,
            WebhookDeliveryRepository deliveryRepository,
            ProjectRepository projectRepository,
            PlatformProperties properties,
            ObjectMapper objectMapper,
            PlatformMetrics metrics
    ) {
        this.consumedEventRepository = consumedEventRepository;
        this.webhookRepository = webhookRepository;
        this.deliveryRepository = deliveryRepository;
        this.projectRepository = projectRepository;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.metrics = metrics;
    }

    @Transactional
    public IntegrationDtos.EventIngestResponse ingestEvent(
            String pathEventType,
            IntegrationDtos.IntegrationEventRequest request
    ) {
        String effectiveEventType = (request.eventType() != null && !request.eventType().isBlank())
                ? request.eventType().trim()
                : pathEventType.trim();

        if (consumedEventRepository.existsByEventId(request.eventId())) {
            metrics.recordEventIngested(effectiveEventType, true);
            log.debug("Ignoring duplicate integration eventId={} eventType={}", request.eventId(), effectiveEventType);
            return new IntegrationDtos.EventIngestResponse(request.eventId(), effectiveEventType, true, 0);
        }

        Instant now = Instant.now();
        Instant occurredAt = request.occurredAt() != null ? request.occurredAt() : now;

        try {
            consumedEventRepository.saveAndFlush(new ConsumedIntegrationEvent(
                    UUID.randomUUID().toString(),
                    request.eventId(),
                    effectiveEventType,
                    request.producer(),
                    request.aggregateId(),
                    occurredAt,
                    now
            ));
        } catch (DataIntegrityViolationException duplicateEx) {
            metrics.recordEventIngested(effectiveEventType, true);
            log.debug("Concurrent duplicate integration eventId={} ignored", request.eventId());
            return new IntegrationDtos.EventIngestResponse(request.eventId(), effectiveEventType, true, 0);
        }

        List<Webhook> candidates = findCandidateWebhooks(request.payload());
        List<Webhook> matching = candidates.stream()
                .filter(w -> w.getSubscribedEvents() != null && w.getSubscribedEvents().contains(effectiveEventType))
                .toList();

        if (matching.isEmpty()) {
            metrics.recordEventIngested(effectiveEventType, false);
            return new IntegrationDtos.EventIngestResponse(request.eventId(), effectiveEventType, false, 0);
        }

        String serializedPayload = serializeWebhookBody(
                request.eventId(),
                effectiveEventType,
                occurredAt,
                request.producer(),
                request.aggregateId(),
                request.payload()
        );

        int maxAttempts = Math.max(1, properties.getWebhook().getMaxAttempts());
        int scheduled = 0;

        for (Webhook webhook : matching) {
            WebhookDelivery delivery = new WebhookDelivery(
                    UUID.randomUUID().toString(),
                    webhook.getId(),
                    webhook.getProjectId(),
                    request.eventId(),
                    effectiveEventType,
                    serializedPayload,
                    WebhookDeliveryStatus.PENDING,
                    0,
                    maxAttempts,
                    now,
                    now,
                    now
            );
            deliveryRepository.save(delivery);
            scheduled++;
        }

        metrics.recordEventIngested(effectiveEventType, false);
        log.info("Ingested integration eventId={} eventType={} scheduledDeliveries={}",
                request.eventId(), effectiveEventType, scheduled);
        return new IntegrationDtos.EventIngestResponse(request.eventId(), effectiveEventType, false, scheduled);
    }

    private List<Webhook> findCandidateWebhooks(Map<String, Object> payload) {
        Set<String> scopedProjectIds = extractScopedValues(payload, "projectId", "project_id", "fromProjectId", "toProjectId");
        if (!scopedProjectIds.isEmpty()) {
            Set<String> activeProjectIds = projectRepository.findAllById(scopedProjectIds).stream()
                    .filter(p -> p.getStatus() == ProjectStatus.ACTIVE)
                    .map(Project::getId)
                    .collect(java.util.stream.Collectors.toSet());
            if (activeProjectIds.isEmpty()) {
                return List.of();
            }
            return webhookRepository.findByProjectIdInAndStatus(activeProjectIds, WebhookStatus.ACTIVE);
        }

        Set<String> scopedOwnerIds = extractScopedValues(
                payload, "ownerUserId", "owner_user_id", "userId", "fromOwnerUserId", "toOwnerUserId"
        );
        if (!scopedOwnerIds.isEmpty()) {
            List<String> projectIds = projectRepository.findByOwnerUserIdInAndStatus(scopedOwnerIds, ProjectStatus.ACTIVE)
                    .stream()
                    .map(Project::getId)
                    .toList();
            if (projectIds.isEmpty()) {
                return List.of();
            }
            return webhookRepository.findByProjectIdInAndStatus(projectIds, WebhookStatus.ACTIVE);
        }

        // Global platform/currency event (e.g. currency.created, currency.rate.updated)
        List<Webhook> allActive = webhookRepository.findByStatus(WebhookStatus.ACTIVE);
        if (allActive.isEmpty()) {
            return List.of();
        }
        Set<String> projectIds = allActive.stream()
                .map(Webhook::getProjectId)
                .collect(java.util.stream.Collectors.toSet());
        Set<String> activeProjects = projectRepository.findAllById(projectIds).stream()
                .filter(p -> p.getStatus() == ProjectStatus.ACTIVE)
                .map(Project::getId)
                .collect(java.util.stream.Collectors.toSet());
        return allActive.stream()
                .filter(w -> activeProjects.contains(w.getProjectId()))
                .toList();
    }

    private static Set<String> extractScopedValues(Map<String, Object> payload, String... keys) {
        Set<String> values = new HashSet<>();
        if (payload == null || payload.isEmpty()) {
            return values;
        }
        for (String key : keys) {
            Object raw = payload.get(key);
            if (raw instanceof String s && !s.isBlank()) {
                values.add(s.trim());
            } else if (raw instanceof Collection<?> col) {
                for (Object item : col) {
                    if (item instanceof String s && !s.isBlank()) {
                        values.add(s.trim());
                    }
                }
            }
        }
        return values;
    }

    private String serializeWebhookBody(
            String eventId,
            String eventType,
            Instant occurredAt,
            String producer,
            String aggregateId,
            Map<String, Object> payload
    ) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", eventType);
        envelope.put("occurredAt", occurredAt.toString());
        envelope.put("producer", producer);
        envelope.put("aggregateId", aggregateId);
        envelope.put("data", payload != null ? payload : Map.of());
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException ex) {
            throw new PlatformException(ErrorCode.INTERNAL_ERROR, "Failed to serialize webhook event payload");
        }
    }
}
