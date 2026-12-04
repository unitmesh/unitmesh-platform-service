package io.unitmesh.platform.developerlog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ApiRequestLogRepository extends JpaRepository<ApiRequestLog, String> {

    @Query("""
            SELECT l FROM ApiRequestLog l
            WHERE l.projectId = :projectId
              AND (:statusCode IS NULL OR l.statusCode = :statusCode)
              AND (:method IS NULL OR l.httpMethod = :method)
            """)
    Page<ApiRequestLog> findByProjectFiltered(
            @Param("projectId") String projectId,
            @Param("statusCode") Integer statusCode,
            @Param("method") String method,
            Pageable pageable
    );
}
