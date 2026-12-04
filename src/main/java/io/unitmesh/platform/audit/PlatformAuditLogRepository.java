package io.unitmesh.platform.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlatformAuditLogRepository extends JpaRepository<PlatformAuditLog, String> {

    @Query("""
            SELECT a FROM PlatformAuditLog a
            WHERE (:action IS NULL OR a.action = :action)
              AND (:actorId IS NULL OR a.actorId = :actorId)
              AND (:targetType IS NULL OR a.targetType = :targetType)
            """)
    Page<PlatformAuditLog> search(
            @Param("action") String action,
            @Param("actorId") String actorId,
            @Param("targetType") String targetType,
            Pageable pageable
    );
}
