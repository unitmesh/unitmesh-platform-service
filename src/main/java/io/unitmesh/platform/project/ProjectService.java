package io.unitmesh.platform.project;

import io.unitmesh.platform.apikey.ApiKeyCrypto;
import io.unitmesh.platform.audit.AuditService;
import io.unitmesh.platform.security.AuthenticatedPrincipal;
import io.unitmesh.platform.shared.exception.ErrorCode;
import io.unitmesh.platform.shared.exception.PlatformException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectPermissionRepository permissionRepository;
    private final AuditService auditService;

    public ProjectService(
            ProjectRepository projectRepository,
            ProjectPermissionRepository permissionRepository,
            AuditService auditService
    ) {
        this.projectRepository = projectRepository;
        this.permissionRepository = permissionRepository;
        this.auditService = auditService;
    }

    @Transactional
    public ProjectDtos.ProjectResponse createProject(
            AuthenticatedPrincipal principal,
            ProjectDtos.CreateProjectRequest request,
            String ip,
            String userAgent
    ) {
        requireUserPrincipal(principal);
        String slug = request.slug().trim().toLowerCase();
        if (projectRepository.existsBySlug(slug)) {
            throw new PlatformException(ErrorCode.PROJECT_SLUG_TAKEN, "Project slug is already in use: " + slug);
        }

        Instant now = Instant.now();
        Project project = new Project(
                UUID.randomUUID().toString(),
                principal.userId(),
                request.name().trim(),
                slug,
                request.description() != null ? request.description().trim() : null,
                ProjectStatus.ACTIVE,
                now,
                now
        );
        projectRepository.save(project);

        for (String scope : ApiKeyCrypto.DEFAULT_PROJECT_PERMISSIONS) {
            permissionRepository.save(new ProjectPermission(
                    UUID.randomUUID().toString(),
                    project.getId(),
                    scope,
                    principal.userId(),
                    now
            ));
        }

        auditService.record(
                "USER",
                principal.userId(),
                "PROJECT_CREATED",
                "PROJECT",
                project.getId(),
                ip,
                userAgent,
                Map.of("slug", project.getSlug(), "name", project.getName())
        );

        return ProjectDtos.ProjectResponse.from(project, ApiKeyCrypto.DEFAULT_PROJECT_PERMISSIONS);
    }

    @Transactional(readOnly = true)
    public Page<ProjectDtos.ProjectResponse> listUserProjects(AuthenticatedPrincipal principal, Pageable pageable) {
        requireUserPrincipal(principal);
        return projectRepository.findByOwnerUserId(principal.userId(), pageable)
                .map(p -> ProjectDtos.ProjectResponse.from(p, loadPermissionScopes(p.getId())));
    }

    @Transactional(readOnly = true)
    public ProjectDtos.ProjectResponse getProject(String projectId, AuthenticatedPrincipal principal) {
        Project project = requireOwnedProject(projectId, principal);
        return ProjectDtos.ProjectResponse.from(project, loadPermissionScopes(project.getId()));
    }

    @Transactional
    public ProjectDtos.ProjectResponse updateProject(
            String projectId,
            AuthenticatedPrincipal principal,
            ProjectDtos.UpdateProjectRequest request,
            String ip,
            String userAgent
    ) {
        requireUserPrincipal(principal);
        Project project = requireOwnedProject(projectId, principal);

        if (request.name() != null && !request.name().isBlank()) {
            project.setName(request.name().trim());
        }
        if (request.description() != null) {
            project.setDescription(request.description().trim());
        }
        if (request.status() != null) {
            if (project.getStatus() == ProjectStatus.SUSPENDED) {
                throw new PlatformException(ErrorCode.FORBIDDEN, "Suspended projects can only be restored by an administrator");
            }
            if (request.status() == ProjectStatus.SUSPENDED) {
                throw new PlatformException(ErrorCode.FORBIDDEN, "Only administrators can suspend a project");
            }
            project.setStatus(request.status());
        }
        project.setUpdatedAt(Instant.now());
        projectRepository.save(project);

        auditService.record(
                "USER",
                principal.userId(),
                "PROJECT_UPDATED",
                "PROJECT",
                project.getId(),
                ip,
                userAgent,
                Map.of("name", project.getName(), "status", project.getStatus().name())
        );

        return ProjectDtos.ProjectResponse.from(project, loadPermissionScopes(project.getId()));
    }

    @Transactional
    public List<String> updatePermissions(
            String projectId,
            AuthenticatedPrincipal principal,
            ProjectDtos.UpdatePermissionsRequest request,
            String ip,
            String userAgent
    ) {
        requireUserPrincipal(principal);
        Project project = requireOwnedProject(projectId, principal);
        List<String> uniqueScopes = List.copyOf(new LinkedHashSet<>(request.scopes()));
        if (!ApiKeyCrypto.areValidScopes(uniqueScopes)) {
            throw new PlatformException(
                    ErrorCode.VALIDATION_ERROR,
                    "One or more permission scopes are unsupported",
                    Map.of("supportedScopes", ApiKeyCrypto.SUPPORTED_SCOPES)
            );
        }

        permissionRepository.deleteByProjectId(project.getId());
        permissionRepository.flush();
        Instant now = Instant.now();
        for (String scope : uniqueScopes) {
            permissionRepository.save(new ProjectPermission(
                    UUID.randomUUID().toString(),
                    project.getId(),
                    scope,
                    principal.userId(),
                    now
            ));
        }

        auditService.record(
                "USER",
                principal.userId(),
                "PROJECT_PERMISSIONS_UPDATED",
                "PROJECT",
                project.getId(),
                ip,
                userAgent,
                Map.of("scopes", uniqueScopes)
        );
        return uniqueScopes;
    }

    @Transactional(readOnly = true)
    public Project requireOwnedProject(String projectId, AuthenticatedPrincipal principal) {
        if (principal.isProjectToken()) {
            if (!projectId.equals(principal.projectId())) {
                throw new PlatformException(ErrorCode.PROJECT_NOT_FOUND, "Project not found");
            }
            return projectRepository.findById(projectId)
                    .orElseThrow(() -> new PlatformException(ErrorCode.PROJECT_NOT_FOUND, "Project not found"));
        }
        return projectRepository.findByIdAndOwnerUserId(projectId, principal.userId())
                .orElseThrow(() -> new PlatformException(ErrorCode.PROJECT_NOT_FOUND, "Project not found"));
    }

    @Transactional(readOnly = true)
    public Project requireActiveOwnedProject(String projectId, AuthenticatedPrincipal principal) {
        Project project = requireOwnedProject(projectId, principal);
        if (project.getStatus() != ProjectStatus.ACTIVE) {
            throw new PlatformException(ErrorCode.FORBIDDEN, "Project is not active");
        }
        return project;
    }

    @Transactional(readOnly = true)
    public List<String> loadPermissionScopes(String projectId) {
        return permissionRepository.findByProjectIdOrderByPermissionScopeAsc(projectId).stream()
                .map(ProjectPermission::getPermissionScope)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<ProjectDtos.ProjectResponse> searchAdmin(
            ProjectStatus status,
            String ownerUserId,
            String search,
            Pageable pageable
    ) {
        String cleanOwner = (ownerUserId == null || ownerUserId.isBlank()) ? null : ownerUserId.trim();
        String cleanSearch = (search == null || search.isBlank()) ? null : search.trim();
        return projectRepository.searchAdmin(status, cleanOwner, cleanSearch, pageable)
                .map(p -> ProjectDtos.ProjectResponse.from(p, loadPermissionScopes(p.getId())));
    }

    @Transactional
    public ProjectDtos.ProjectResponse adminUpdateStatus(
            String projectId,
            ProjectStatus newStatus,
            String reason,
            AuthenticatedPrincipal admin,
            String ip,
            String userAgent
    ) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new PlatformException(ErrorCode.PROJECT_NOT_FOUND, "Project not found"));
        ProjectStatus previous = project.getStatus();
        project.setStatus(newStatus);
        project.setUpdatedAt(Instant.now());
        projectRepository.save(project);

        auditService.record(
                "ADMIN",
                admin.userId(),
                "ADMIN_PROJECT_STATUS_CHANGED",
                "PROJECT",
                project.getId(),
                ip,
                userAgent,
                Map.of(
                        "previousStatus", previous.name(),
                        "newStatus", newStatus.name(),
                        "reason", reason != null ? reason : ""
                )
        );

        return ProjectDtos.ProjectResponse.from(project, loadPermissionScopes(project.getId()));
    }

    public static void requireUserPrincipal(AuthenticatedPrincipal principal) {
        if (principal == null || principal.isProjectToken()) {
            throw new PlatformException(ErrorCode.FORBIDDEN, "User authentication is required for this operation");
        }
    }
}
