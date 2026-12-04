package io.unitmesh.platform.project;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProjectPermissionRepository extends JpaRepository<ProjectPermission, String> {

    List<ProjectPermission> findByProjectIdOrderByPermissionScopeAsc(String projectId);

    void deleteByProjectId(String projectId);
}
