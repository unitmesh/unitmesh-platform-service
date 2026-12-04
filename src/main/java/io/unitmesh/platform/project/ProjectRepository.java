package io.unitmesh.platform.project;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, String> {

    boolean existsBySlug(String slug);

    Optional<Project> findByIdAndOwnerUserId(String id, String ownerUserId);

    Page<Project> findByOwnerUserId(String ownerUserId, Pageable pageable);

    List<Project> findByOwnerUserIdInAndStatus(Collection<String> ownerUserIds, ProjectStatus status);

    @Query("""
            SELECT p FROM Project p
            WHERE (:status IS NULL OR p.status = :status)
              AND (:ownerUserId IS NULL OR p.ownerUserId = :ownerUserId)
              AND (:search IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(p.slug) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Project> searchAdmin(
            @Param("status") ProjectStatus status,
            @Param("ownerUserId") String ownerUserId,
            @Param("search") String search,
            Pageable pageable
    );
}
