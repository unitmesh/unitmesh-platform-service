package io.unitmesh.platform.project;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "project_permissions")
public class ProjectPermission {

    @Id
    @Column(name = "id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String id;

    @Column(name = "project_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String projectId;

    @Column(name = "permission_scope", nullable = false, length = 64)
    private String permissionScope;

    @Column(name = "granted_by", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String grantedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public ProjectPermission() {
    }

    public ProjectPermission(String id, String projectId, String permissionScope, String grantedBy, Instant createdAt) {
        this.id = id;
        this.projectId = projectId;
        this.permissionScope = permissionScope;
        this.grantedBy = grantedBy;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getProjectId() {
        return projectId;
    }

    public String getPermissionScope() {
        return permissionScope;
    }

    public String getGrantedBy() {
        return grantedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
