package io.unitmesh.platform.integration;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.unitmesh.platform.audit.AuditService;
import io.unitmesh.platform.developerlog.DeveloperLogService;
import io.unitmesh.platform.project.Project;
import io.unitmesh.platform.project.ProjectService;
import io.unitmesh.platform.security.AuthenticatedPrincipal;
import io.unitmesh.platform.shared.api.ApiResponse;
import io.unitmesh.platform.shared.web.HttpRequestUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/projects/{id}")
@Tag(name = "Project Integrations", description = "OAuth2 clients (via Identity Service) and application accounts (via Payment Service)")
public class ProjectIntegrationController {

    private final ProjectService projectService;
    private final IdentityServiceClient identityServiceClient;
    private final PaymentServiceClient paymentServiceClient;
    private final AuditService auditService;
    private final DeveloperLogService developerLogService;

    public ProjectIntegrationController(
            ProjectService projectService,
            IdentityServiceClient identityServiceClient,
            PaymentServiceClient paymentServiceClient,
            AuditService auditService,
            DeveloperLogService developerLogService
    ) {
        this.projectService = projectService;
        this.identityServiceClient = identityServiceClient;
        this.paymentServiceClient = paymentServiceClient;
        this.auditService = auditService;
        this.developerLogService = developerLogService;
    }

    @PostMapping("/oauth-clients")
    @Operation(summary = "Register an OAuth2 client for a project via Identity Service")
    public ResponseEntity<ApiResponse<Object>> createOAuthClient(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody IntegrationDtos.CreateOAuthClientRequest request,
            HttpServletRequest httpRequest
    ) {
        long start = System.nanoTime();
        ProjectService.requireUserPrincipal(principal);
        Project project = projectService.requireActiveOwnedProject(id, principal);
        String ip = HttpRequestUtils.extractClientIp(httpRequest);
        String ua = HttpRequestUtils.extractUserAgent(httpRequest);

        Object result = identityServiceClient.createOAuthClient(project.getId(), project.getOwnerUserId(), request);
        developerLogService.record(project.getId(), null, "POST", "/api/v1/projects/" + id + "/oauth-clients", 201, elapsedMs(start), ip, ua, null);
        auditService.record("USER", principal.userId(), "OAUTH_CLIENT_CREATED", "PROJECT", project.getId(), ip, ua,
                Map.of("clientName", request.clientName(), "scopes", request.scopes()));

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(result));
    }

    @GetMapping("/oauth-clients")
    @Operation(summary = "List OAuth2 clients for a project via Identity Service")
    public ResponseEntity<ApiResponse<Object>> listOAuthClients(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        ProjectService.requireUserPrincipal(principal);
        Project project = projectService.requireOwnedProject(id, principal);
        Object result = identityServiceClient.listOAuthClients(project.getId());
        return ResponseEntity.ok(ApiResponse.ok(result));
    }

    @DeleteMapping("/oauth-clients/{clientId}")
    @Operation(summary = "Revoke an OAuth2 client for a project via Identity Service")
    public ResponseEntity<ApiResponse<Object>> deleteOAuthClient(
            @PathVariable String id,
            @PathVariable String clientId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            HttpServletRequest httpRequest
    ) {
        long start = System.nanoTime();
        ProjectService.requireUserPrincipal(principal);
        Project project = projectService.requireOwnedProject(id, principal);
        String ip = HttpRequestUtils.extractClientIp(httpRequest);
        String ua = HttpRequestUtils.extractUserAgent(httpRequest);

        Object result = identityServiceClient.deleteOAuthClient(clientId);
        developerLogService.record(project.getId(), null, "DELETE", "/api/v1/projects/" + id + "/oauth-clients/" + clientId, 200, elapsedMs(start), ip, ua, null);
        auditService.record("USER", principal.userId(), "OAUTH_CLIENT_REVOKED", "OAUTH_CLIENT", clientId, ip, ua,
                Map.of("projectId", project.getId()));

        return ResponseEntity.ok(ApiResponse.ok(result));
    }

    @PostMapping("/accounts")
    @Operation(summary = "Create an APPLICATION account for a project via Payment Service")
    public ResponseEntity<ApiResponse<Object>> createProjectAccount(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody IntegrationDtos.CreateProjectAccountRequest request,
            HttpServletRequest httpRequest
    ) {
        long start = System.nanoTime();
        ProjectService.requireUserPrincipal(principal);
        Project project = projectService.requireActiveOwnedProject(id, principal);
        String ip = HttpRequestUtils.extractClientIp(httpRequest);
        String ua = HttpRequestUtils.extractUserAgent(httpRequest);

        Object result = paymentServiceClient.createProjectAccount(project.getId(), project.getOwnerUserId(), request);
        developerLogService.record(project.getId(), null, "POST", "/api/v1/projects/" + id + "/accounts", 201, elapsedMs(start), ip, ua, null);
        auditService.record("USER", principal.userId(), "PROJECT_ACCOUNT_CREATED", "PROJECT", project.getId(), ip, ua,
                Map.of("currencyCode", request.currencyCode().toUpperCase(), "accountName", request.accountName()));

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(result));
    }

    @GetMapping("/accounts")
    @Operation(summary = "List APPLICATION accounts for a project via Payment Service")
    public ResponseEntity<ApiResponse<Object>> listProjectAccounts(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        ProjectService.requireUserPrincipal(principal);
        Project project = projectService.requireOwnedProject(id, principal);
        Object result = paymentServiceClient.listProjectAccounts(project.getId());
        return ResponseEntity.ok(ApiResponse.ok(result));
    }

    private static long elapsedMs(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }
}
