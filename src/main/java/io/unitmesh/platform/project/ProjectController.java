package io.unitmesh.platform.project;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.unitmesh.platform.security.AuthenticatedPrincipal;
import io.unitmesh.platform.shared.api.ApiResponse;
import io.unitmesh.platform.shared.web.HttpRequestUtils;
import io.unitmesh.platform.shared.web.PaginationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/projects")
@Tag(name = "Projects", description = "Developer project management")
public class ProjectController {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "updatedAt", "name", "slug", "status");

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping
    @Operation(summary = "Create a developer project")
    public ResponseEntity<ApiResponse<ProjectDtos.ProjectResponse>> createProject(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody ProjectDtos.CreateProjectRequest request,
            HttpServletRequest httpRequest
    ) {
        ProjectDtos.ProjectResponse created = projectService.createProject(
                principal,
                request,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @GetMapping
    @Operation(summary = "List projects owned by the authenticated user")
    public ResponseEntity<ApiResponse<List<ProjectDtos.ProjectResponse>>> listProjects(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", ALLOWED_SORT_FIELDS);
        Page<ProjectDtos.ProjectResponse> projects = projectService.listUserProjects(principal, pageable);
        return ResponseEntity.ok(ApiResponse.page(projects));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a project by ID (owner only)")
    public ResponseEntity<ApiResponse<ProjectDtos.ProjectResponse>> getProject(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(projectService.getProject(id, principal)));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update a project (owner only)")
    public ResponseEntity<ApiResponse<ProjectDtos.ProjectResponse>> updateProject(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody ProjectDtos.UpdateProjectRequest request,
            HttpServletRequest httpRequest
    ) {
        ProjectDtos.ProjectResponse updated = projectService.updateProject(
                id,
                principal,
                request,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok(updated));
    }

    @GetMapping("/{id}/permissions")
    @Operation(summary = "List configured permission scopes for a project")
    public ResponseEntity<ApiResponse<List<String>>> getPermissions(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        projectService.requireOwnedProject(id, principal);
        return ResponseEntity.ok(ApiResponse.ok(projectService.loadPermissionScopes(id)));
    }

    @PutMapping("/{id}/permissions")
    @Operation(summary = "Replace configured permission scopes for a project")
    public ResponseEntity<ApiResponse<List<String>>> updatePermissions(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody ProjectDtos.UpdatePermissionsRequest request,
            HttpServletRequest httpRequest
    ) {
        List<String> updated = projectService.updatePermissions(
                id,
                principal,
                request,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok(updated));
    }
}
