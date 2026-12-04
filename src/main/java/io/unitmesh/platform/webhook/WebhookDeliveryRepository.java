package io.unitmesh.platform.webhook;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, String> {

    Optional<WebhookDelivery> findByIdAndWebhookIdAndProjectId(String id, String webhookId, String projectId);

    @Query("""
            SELECT d FROM WebhookDelivery d
            WHERE d.webhookId = :webhookId
              AND d.projectId = :projectId
              AND (:status IS NULL OR d.status = :status)
            """)
    Page<WebhookDelivery> findByWebhookFiltered(
            @Param("webhookId") String webhookId,
            @Param("projectId") String projectId,
            @Param("status") WebhookDeliveryStatus status,
            Pageable pageable
    );

    @Query("""
            SELECT d FROM WebhookDelivery d
            WHERE d.status IN :statuses
              AND d.nextAttemptAt IS NOT NULL
              AND d.nextAttemptAt <= :now
            ORDER BY d.nextAttemptAt ASC
            """)
    List<WebhookDelivery> findDueDeliveries(
            @Param("statuses") Collection<WebhookDeliveryStatus> statuses,
            @Param("now") Instant now,
            Pageable pageable
    );

    @Query("""
            SELECT d FROM WebhookDelivery d
            WHERE (:webhookId IS NULL OR d.webhookId = :webhookId)
              AND (:projectId IS NULL OR d.projectId = :projectId)
              AND (:status IS NULL OR d.status = :status)
              AND (:eventType IS NULL OR d.eventType = :eventType)
            """)
    Page<WebhookDelivery> searchAdmin(
            @Param("webhookId") String webhookId,
            @Param("projectId") String projectId,
            @Param("status") WebhookDeliveryStatus status,
            @Param("eventType") String eventType,
            Pageable pageable
    );
}
