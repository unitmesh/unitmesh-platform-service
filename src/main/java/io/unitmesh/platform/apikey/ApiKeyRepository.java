package io.unitmesh.platform.apikey;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ApiKeyRepository extends JpaRepository<ApiKey, String> {

    Optional<ApiKey> findByKeyPrefix(String keyPrefix);

    Optional<ApiKey> findByIdAndProjectId(String id, String projectId);

    Page<ApiKey> findByProjectId(String projectId, Pageable pageable);

    @Query("""
            SELECT k FROM ApiKey k
            WHERE (:projectId IS NULL OR k.projectId = :projectId)
              AND (:status IS NULL OR k.status = :status)
            """)
    Page<ApiKey> searchAdmin(
            @Param("projectId") String projectId,
            @Param("status") ApiKeyStatus status,
            Pageable pageable
    );
}
