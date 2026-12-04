package io.unitmesh.platform.apikey;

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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
@RequestMapping("/api/v1/projects/{id}/api-keys")
@Tag(name = "API Keys", description = "Project API key creation, listing, and revocation")
public class ApiKeyController {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "name", "status", "lastUsedAt", "expiresAt");

    private final ApiKeyService apiKeyService;

    public ApiKeyController(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    @PostMapping
    @Operation(summary = "Create an API key for a project (raw secret returned ONCE)")
    public ResponseEntity<ApiResponse<ApiKeyDtos.ApiKeyCreatedResponse>> createApiKey(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody ApiKeyDtos.CreateApiKeyRequest request,
            HttpServletRequest httpRequest
    ) {
        ApiKeyDtos.ApiKeyCreatedResponse created = apiKeyService.createApiKey(
                id,
                principal,
                request,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @GetMapping
    @Operation(summary = "List API keys for a project (never exposes secrets)")
    public ResponseEntity<ApiResponse<List<ApiKeyDtos.ApiKeySummaryResponse>>> listApiKeys(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", ALLOWED_SORT_FIELDS);
        Page<ApiKeyDtos.ApiKeySummaryResponse> keys = apiKeyService.listProjectApiKeys(id, principal, pageable);
        return ResponseEntity.ok(ApiResponse.page(keys));
    }

    @DeleteMapping("/{keyId}")
    @Operation(summary = "Revoke an API key")
    public ResponseEntity<ApiResponse<Map<String, Object>>> revokeApiKey(
            @PathVariable String id,
            @PathVariable String keyId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            HttpServletRequest httpRequest
    ) {
        apiKeyService.revokeProjectApiKey(
                id,
                keyId,
                principal,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok(Map.of("id", keyId, "status", "REVOKED")));
    }
}
