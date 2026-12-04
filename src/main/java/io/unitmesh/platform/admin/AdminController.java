package io.unitmesh.platform.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.unitmesh.platform.apikey.ApiKeyDtos;
import io.unitmesh.platform.apikey.ApiKeyService;
import io.unitmesh.platform.apikey.ApiKeyStatus;
import io.unitmesh.platform.audit.AuditLogResponse;
import io.unitmesh.platform.audit.AuditService;
import io.unitmesh.platform.project.ProjectDtos;
import io.unitmesh.platform.project.ProjectService;
import io.unitmesh.platform.project.ProjectStatus;
import io.unitmesh.platform.security.AuthenticatedPrincipal;
import io.unitmesh.platform.security.PlatformKeyService;
import io.unitmesh.platform.shared.api.ApiResponse;
import io.unitmesh.platform.shared.web.HttpRequestUtils;
import io.unitmesh.platform.shared.web.PaginationUtils;
import io.unitmesh.platform.webhook.WebhookDeliveryStatus;
import io.unitmesh.platform.webhook.WebhookDtos;
import io.unitmesh.platform.webhook.WebhookService;
import io.unitmesh.platform.webhook.WebhookStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Platform Admin", description = "Administrative inspection and management of projects, API keys, webhooks, and audit logs")
public class AdminController {

    private static final Set<String> PROJECT_SORT_FIELDS = Set.of("createdAt", "updatedAt", "name", "slug", "status");
    private static final Set<String> KEY_SORT_FIELDS = Set.of("createdAt", "name", "status", "lastUsedAt", "expiresAt");
    private static final Set<String> WEBHOOK_SORT_FIELDS = Set.of("createdAt", "updatedAt", "status", "url");
    private static final Set<String> DELIVERY_SORT_FIELDS = Set.of("createdAt", "updatedAt", "status", "attemptCount", "eventType");
    private static final Set<String> AUDIT_SORT_FIELDS = Set.of("createdAt", "action", "targetType");

    private final ProjectService projectService;
    private final ApiKeyService apiKeyService;
    private final WebhookService webhookService;
    private final AuditService auditService;
    private final PlatformKeyService platformKeyService;

    public AdminController(
            ProjectService projectService,
            ApiKeyService apiKeyService,
            WebhookService webhookService,
            AuditService auditService,
            PlatformKeyService platformKeyService
    ) {
        this.projectService = projectService;
        this.apiKeyService = apiKeyService;
        this.webhookService = webhookService;
        this.auditService = auditService;
        this.platformKeyService = platformKeyService;
    }

    @GetMapping("/projects")
    @Operation(summary = "List all developer projects with optional filters")
    public ResponseEntity<ApiResponse<List<ProjectDtos.ProjectResponse>>> listProjects(
            @RequestParam(required = false) ProjectStatus status,
            @RequestParam(required = false) String ownerUserId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", PROJECT_SORT_FIELDS);
        Page<ProjectDtos.ProjectResponse> projects = projectService.searchAdmin(status, ownerUserId, search, pageable);
        return ResponseEntity.ok(ApiResponse.page(projects));
    }

    @PatchMapping("/projects/{id}/status")
    @Operation(summary = "Update project status (ACTIVE, SUSPENDED, ARCHIVED)")
    public ResponseEntity<ApiResponse<ProjectDtos.ProjectResponse>> updateProjectStatus(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal admin,
            @Valid @RequestBody AdminDtos.UpdateProjectStatusRequest request,
            HttpServletRequest httpRequest
    ) {
        ProjectDtos.ProjectResponse updated = projectService.adminUpdateStatus(
                id,
                request.status(),
                request.reason(),
                admin,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok(updated));
    }

    @GetMapping("/api-keys")
    @Operation(summary = "List all project API keys with optional filters")
    public ResponseEntity<ApiResponse<List<ApiKeyDtos.ApiKeySummaryResponse>>> listApiKeys(
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) ApiKeyStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", KEY_SORT_FIELDS);
        Page<ApiKeyDtos.ApiKeySummaryResponse> keys = apiKeyService.searchAdmin(projectId, status, pageable);
        return ResponseEntity.ok(ApiResponse.page(keys));
    }

    @DeleteMapping("/api-keys/{keyId}")
    @Operation(summary = "Revoke any project API key")
    public ResponseEntity<ApiResponse<Map<String, Object>>> revokeApiKey(
            @PathVariable String keyId,
            @AuthenticationPrincipal AuthenticatedPrincipal admin,
            HttpServletRequest httpRequest
    ) {
        apiKeyService.adminRevokeApiKey(
                keyId,
                admin,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok(Map.of("id", keyId, "status", "REVOKED")));
    }

    @GetMapping("/webhooks")
    @Operation(summary = "List all configured webhooks across projects")
    public ResponseEntity<ApiResponse<List<WebhookDtos.WebhookResponse>>> listWebhooks(
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) WebhookStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", WEBHOOK_SORT_FIELDS);
        Page<WebhookDtos.WebhookResponse> webhooks = webhookService.searchAdminWebhooks(projectId, status, pageable);
        return ResponseEntity.ok(ApiResponse.page(webhooks));
    }

    @GetMapping("/webhooks/deliveries")
    @Operation(summary = "Inspect webhook delivery attempts across projects")
    public ResponseEntity<ApiResponse<List<WebhookDtos.WebhookDeliveryResponse>>> listWebhookDeliveries(
            @RequestParam(required = false) String webhookId,
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) WebhookDeliveryStatus status,
            @RequestParam(required = false) String eventType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", DELIVERY_SORT_FIELDS);
        Page<WebhookDtos.WebhookDeliveryResponse> deliveries =
                webhookService.searchAdminDeliveries(webhookId, projectId, status, eventType, pageable);
        return ResponseEntity.ok(ApiResponse.page(deliveries));
    }

    @GetMapping({"/audit-logs", "/platform/audit-logs"})
    @Operation(summary = "Inspect append-only platform audit logs")
    public ResponseEntity<ApiResponse<List<AuditLogResponse>>> listAuditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actorId,
            @RequestParam(required = false) String targetType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", AUDIT_SORT_FIELDS);
        Page<AuditLogResponse> logs = auditService.search(action, actorId, targetType, pageable);
        return ResponseEntity.ok(ApiResponse.page(logs));
    }

    @PostMapping("/platform/rotate-keys")
    @Operation(summary = "Rotate Platform RS256 Project JWT signing key")
    public ResponseEntity<ApiResponse<Map<String, Object>>> rotatePlatformKeys(
            @AuthenticationPrincipal AuthenticatedPrincipal admin,
            HttpServletRequest httpRequest
    ) {
        String newKid = platformKeyService.rotateSigningKey();
        auditService.record(
                "ADMIN",
                admin.userId(),
                "PLATFORM_SIGNING_KEY_ROTATED",
                "SIGNING_KEY",
                newKid,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest),
                Map.of("newKeyId", newKid)
        );
        return ResponseEntity.ok(ApiResponse.ok(Map.of("activeKeyId", newKid)));
    }
}
