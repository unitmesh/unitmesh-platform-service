package io.unitmesh.platform.developerlog;

import io.unitmesh.platform.project.ProjectService;
import io.unitmesh.platform.security.AuthenticatedPrincipal;
import io.unitmesh.platform.shared.web.HttpRequestUtils;
import io.unitmesh.platform.shared.web.RequestIdHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class DeveloperLogService {

    private static final Logger log = LoggerFactory.getLogger(DeveloperLogService.class);

    private final ApiRequestLogRepository repository;
    private final ProjectService projectService;

    public DeveloperLogService(ApiRequestLogRepository repository, ProjectService projectService) {
        this.repository = repository;
        this.projectService = projectService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(
            String projectId,
            String apiKeyId,
            String httpMethod,
            String path,
            int statusCode,
            long latencyMs,
            String clientIp,
            String userAgent,
            String errorCode
    ) {
        try {
            ApiRequestLog entry = new ApiRequestLog(
                    UUID.randomUUID().toString(),
                    projectId,
                    apiKeyId,
                    HttpRequestUtils.truncate(RequestIdHolder.getOrGenerate(), 64),
                    HttpRequestUtils.truncate(httpMethod, 16),
                    HttpRequestUtils.truncate(path, 255),
                    statusCode,
                    Math.max(0L, latencyMs),
                    HttpRequestUtils.truncate(clientIp, 64),
                    HttpRequestUtils.truncate(userAgent, 255),
                    HttpRequestUtils.truncate(errorCode, 64),
                    Instant.now()
            );
            repository.save(entry);
        } catch (Exception ex) {
            log.warn("Failed to record api_request_logs entry for project={}: {}", projectId, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public Page<DeveloperLogDtos.ApiRequestLogResponse> listProjectLogs(
            String projectId,
            AuthenticatedPrincipal principal,
            Integer statusCode,
            String method,
            Pageable pageable
    ) {
        projectService.requireOwnedProject(projectId, principal);
        String cleanMethod = (method == null || method.isBlank()) ? null : method.trim().toUpperCase();
        return repository.findByProjectFiltered(projectId, statusCode, cleanMethod, pageable)
                .map(DeveloperLogDtos.ApiRequestLogResponse::from);
    }
}
