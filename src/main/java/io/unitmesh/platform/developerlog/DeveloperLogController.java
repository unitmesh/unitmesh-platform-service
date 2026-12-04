package io.unitmesh.platform.developerlog;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.unitmesh.platform.security.AuthenticatedPrincipal;
import io.unitmesh.platform.shared.api.ApiResponse;
import io.unitmesh.platform.shared.web.PaginationUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/projects/{id}/logs")
@Tag(name = "Developer Logs", description = "Per-project API request logs")
public class DeveloperLogController {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "statusCode", "latencyMs");

    private final DeveloperLogService developerLogService;

    public DeveloperLogController(DeveloperLogService developerLogService) {
        this.developerLogService = developerLogService;
    }

    @GetMapping
    @Operation(summary = "List paginated API request logs for a project")
    public ResponseEntity<ApiResponse<List<DeveloperLogDtos.ApiRequestLogResponse>>> listLogs(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) Integer statusCode,
            @RequestParam(required = false) String method,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", ALLOWED_SORT_FIELDS);
        Page<DeveloperLogDtos.ApiRequestLogResponse> logs =
                developerLogService.listProjectLogs(id, principal, statusCode, method, pageable);
        return ResponseEntity.ok(ApiResponse.page(logs));
    }
}
