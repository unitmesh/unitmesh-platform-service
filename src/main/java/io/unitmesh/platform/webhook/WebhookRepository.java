package io.unitmesh.platform.webhook;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WebhookRepository extends JpaRepository<Webhook, String> {

    Optional<Webhook> findByIdAndProjectId(String id, String projectId);

    Page<Webhook> findByProjectId(String projectId, Pageable pageable);

    List<Webhook> findByStatus(WebhookStatus status);

    List<Webhook> findByProjectIdInAndStatus(Collection<String> projectIds, WebhookStatus status);

    @Query("""
            SELECT w FROM Webhook w
            WHERE (:projectId IS NULL OR w.projectId = :projectId)
              AND (:status IS NULL OR w.status = :status)
            """)
    Page<Webhook> searchAdmin(
            @Param("projectId") String projectId,
            @Param("status") WebhookStatus status,
            Pageable pageable
    );
}
