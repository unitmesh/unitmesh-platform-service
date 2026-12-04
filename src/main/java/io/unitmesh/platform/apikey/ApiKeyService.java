package io.unitmesh.platform.apikey;

import io.unitmesh.platform.audit.AuditService;
import io.unitmesh.platform.developerlog.DeveloperLogService;
import io.unitmesh.platform.project.Project;
import io.unitmesh.platform.project.ProjectRepository;
import io.unitmesh.platform.project.ProjectService;
import io.unitmesh.platform.project.ProjectStatus;
import io.unitmesh.platform.security.AuthenticatedPrincipal;
import io.unitmesh.platform.security.PlatformKeyService;
import io.unitmesh.platform.shared.config.PlatformProperties;
import io.unitmesh.platform.shared.exception.ErrorCode;
import io.unitmesh.platform.shared.exception.PlatformException;
import io.unitmesh.platform.shared.metrics.PlatformMetrics;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ApiKeyService {

    private final ApiKeyRepository apiKeyRepository;
    private final ProjectRepository projectRepository;
    private final ProjectService projectService;
    private final PlatformKeyService platformKeyService;
    private final PlatformProperties properties;
    private final DeveloperLogService developerLogService;
    private final AuditService auditService;
    private final PlatformMetrics metrics;

    public ApiKeyService(
            ApiKeyRepository apiKeyRepository,
            ProjectRepository projectRepository,
            ProjectService projectService,
            PlatformKeyService platformKeyService,
            PlatformProperties properties,
            DeveloperLogService developerLogService,
            AuditService auditService,
            PlatformMetrics metrics
    ) {
        this.apiKeyRepository = apiKeyRepository;
        this.projectRepository = projectRepository;
        this.projectService = projectService;
        this.platformKeyService = platformKeyService;
        this.properties = properties;
        this.developerLogService = developerLogService;
        this.auditService = auditService;
        this.metrics = metrics;
    }

    @Transactional
    public ApiKeyDtos.ApiKeyCreatedResponse createApiKey(
            String projectId,
            AuthenticatedPrincipal principal,
            ApiKeyDtos.CreateApiKeyRequest request,
            String ip,
            String userAgent
    ) {
        ProjectService.requireUserPrincipal(principal);
        Project project = projectService.requireActiveOwnedProject(projectId, principal);

        List<String> scopes = List.copyOf(new LinkedHashSet<>(request.scopes()));
        if (!ApiKeyCrypto.areValidScopes(scopes)) {
            throw new PlatformException(
                    ErrorCode.VALIDATION_ERROR,
                    "Unsupported API key scope requested",
                    Map.of("supportedScopes", ApiKeyCrypto.SUPPORTED_SCOPES)
            );
        }

        Instant now = Instant.now();
        Instant expiresAt = resolveExpiry(request, now);

        ApiKeyCrypto.GeneratedKey generated = ApiKeyCrypto.generate();
        String secretHash = ApiKeyCrypto.hashSecret(generated.rawKey(), properties.getApiKeyPepper());

        ApiKey apiKey = new ApiKey(
                UUID.randomUUID().toString(),
                project.getId(),
                request.name().trim(),
                generated.keyPrefix(),
                secretHash,
                scopes,
                ApiKeyStatus.ACTIVE,
                expiresAt,
                now,
                now
        );
        apiKeyRepository.save(apiKey);

        auditService.record(
                "USER",
                principal.userId(),
                "API_KEY_CREATED",
                "API_KEY",
                apiKey.getId(),
                ip,
                userAgent,
                Map.of("projectId", project.getId(), "keyPrefix", apiKey.getKeyPrefix(), "scopes", scopes)
        );

        return new ApiKeyDtos.ApiKeyCreatedResponse(
                apiKey.getId(),
                apiKey.getProjectId(),
                apiKey.getName(),
                apiKey.getKeyPrefix(),
                generated.rawKey(),
                apiKey.getScopes(),
                apiKey.getStatus(),
                apiKey.getExpiresAt(),
                apiKey.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public Page<ApiKeyDtos.ApiKeySummaryResponse> listProjectApiKeys(
            String projectId,
            AuthenticatedPrincipal principal,
            Pageable pageable
    ) {
        ProjectService.requireUserPrincipal(principal);
        projectService.requireOwnedProject(projectId, principal);
        return apiKeyRepository.findByProjectId(projectId, pageable)
                .map(ApiKeyDtos.ApiKeySummaryResponse::from);
    }

    @Transactional
    public void revokeProjectApiKey(
            String projectId,
            String keyId,
            AuthenticatedPrincipal principal,
            String ip,
            String userAgent
    ) {
        ProjectService.requireUserPrincipal(principal);
        projectService.requireOwnedProject(projectId, principal);

        ApiKey apiKey = apiKeyRepository.findByIdAndProjectId(keyId, projectId)
                .orElseThrow(() -> new PlatformException(ErrorCode.API_KEY_INVALID, "API key not found"));

        if (apiKey.getStatus() != ApiKeyStatus.REVOKED) {
            Instant now = Instant.now();
            apiKey.setStatus(ApiKeyStatus.REVOKED);
            apiKey.setRevokedAt(now);
            apiKey.setUpdatedAt(now);
            apiKeyRepository.save(apiKey);

            auditService.record(
                    "USER",
                    principal.userId(),
                    "API_KEY_REVOKED",
                    "API_KEY",
                    apiKey.getId(),
                    ip,
                    userAgent,
                    Map.of("projectId", projectId, "keyPrefix", apiKey.getKeyPrefix())
            );
        }
    }

    @Transactional
    public ApiKeyDtos.ProjectTokenResponse exchangeApiKeyForToken(
            String rawApiKey,
            String ip,
            String userAgent
    ) {
        long startNanos = System.nanoTime();
        if (rawApiKey == null || rawApiKey.isBlank()) {
            metrics.recordApiKeyExchange("missing");
            throw new PlatformException(ErrorCode.API_KEY_INVALID, "API key is required via X-API-Key header or request body");
        }

        ApiKeyCrypto.ParsedKey parsed = ApiKeyCrypto.parse(rawApiKey.trim())
                .orElseThrow(() -> {
                    metrics.recordApiKeyExchange("malformed");
                    return new PlatformException(ErrorCode.API_KEY_INVALID, "Invalid API key");
                });

        ApiKey apiKey = apiKeyRepository.findByKeyPrefix(parsed.keyPrefix())
                .orElseThrow(() -> {
                    metrics.recordApiKeyExchange("not_found");
                    return new PlatformException(ErrorCode.API_KEY_INVALID, "Invalid API key");
                });

        if (!ApiKeyCrypto.verifySecret(rawApiKey.trim(), apiKey.getSecretHash(), properties.getApiKeyPepper())) {
            recordExchangeLog(apiKey.getProjectId(), apiKey.getId(), 401, startNanos, ip, userAgent, ErrorCode.API_KEY_INVALID.name());
            metrics.recordApiKeyExchange("bad_secret");
            throw new PlatformException(ErrorCode.API_KEY_INVALID, "Invalid API key");
        }

        if (apiKey.getStatus() == ApiKeyStatus.REVOKED) {
            recordExchangeLog(apiKey.getProjectId(), apiKey.getId(), 401, startNanos, ip, userAgent, ErrorCode.API_KEY_INVALID.name());
            metrics.recordApiKeyExchange("revoked");
            throw new PlatformException(ErrorCode.API_KEY_INVALID, "API key has been revoked");
        }

        Instant now = Instant.now();
        if (apiKey.getStatus() == ApiKeyStatus.EXPIRED
                || (apiKey.getExpiresAt() != null && apiKey.getExpiresAt().isBefore(now))) {
            if (apiKey.getStatus() != ApiKeyStatus.EXPIRED) {
                apiKey.setStatus(ApiKeyStatus.EXPIRED);
                apiKey.setUpdatedAt(now);
                apiKeyRepository.save(apiKey);
            }
            recordExchangeLog(apiKey.getProjectId(), apiKey.getId(), 401, startNanos, ip, userAgent, ErrorCode.API_KEY_EXPIRED.name());
            metrics.recordApiKeyExchange("expired");
            throw new PlatformException(ErrorCode.API_KEY_EXPIRED, "API key has expired");
        }

        Project project = projectRepository.findById(apiKey.getProjectId())
                .orElseThrow(() -> new PlatformException(ErrorCode.PROJECT_NOT_FOUND, "Project not found"));

        if (project.getStatus() != ProjectStatus.ACTIVE) {
            recordExchangeLog(apiKey.getProjectId(), apiKey.getId(), 403, startNanos, ip, userAgent, ErrorCode.FORBIDDEN.name());
            metrics.recordApiKeyExchange("project_inactive");
            throw new PlatformException(ErrorCode.FORBIDDEN, "Project is not active");
        }

        apiKey.setLastUsedAt(now);
        apiKey.setUpdatedAt(now);
        apiKeyRepository.save(apiKey);

        String jwt = platformKeyService.signProjectJwt(
                project.getId(),
                project.getOwnerUserId(),
                apiKey.getKeyPrefix(),
                apiKey.getScopes()
        );

        recordExchangeLog(project.getId(), apiKey.getId(), 200, startNanos, ip, userAgent, null);
        metrics.recordApiKeyExchange("success");

        return new ApiKeyDtos.ProjectTokenResponse(
                jwt,
                "Bearer",
                properties.getProjectJwtTtlSeconds(),
                project.getId(),
                apiKey.getKeyPrefix(),
                apiKey.getScopes()
        );
    }

    @Transactional(readOnly = true)
    public Page<ApiKeyDtos.ApiKeySummaryResponse> searchAdmin(String projectId, ApiKeyStatus status, Pageable pageable) {
        String cleanProjectId = (projectId == null || projectId.isBlank()) ? null : projectId.trim();
        return apiKeyRepository.searchAdmin(cleanProjectId, status, pageable)
                .map(ApiKeyDtos.ApiKeySummaryResponse::from);
    }

    @Transactional
    public void adminRevokeApiKey(String keyId, AuthenticatedPrincipal admin, String ip, String userAgent) {
        ApiKey apiKey = apiKeyRepository.findById(keyId)
                .orElseThrow(() -> new PlatformException(ErrorCode.API_KEY_INVALID, "API key not found"));

        Instant now = Instant.now();
        apiKey.setStatus(ApiKeyStatus.REVOKED);
        apiKey.setRevokedAt(now);
        apiKey.setUpdatedAt(now);
        apiKeyRepository.save(apiKey);

        auditService.record(
                "ADMIN",
                admin.userId(),
                "ADMIN_API_KEY_REVOKED",
                "API_KEY",
                apiKey.getId(),
                ip,
                userAgent,
                Map.of("projectId", apiKey.getProjectId(), "keyPrefix", apiKey.getKeyPrefix())
        );
    }

    private Instant resolveExpiry(ApiKeyDtos.CreateApiKeyRequest request, Instant now) {
        if (request.expiresAt() != null) {
            if (!request.expiresAt().isAfter(now)) {
                throw new PlatformException(ErrorCode.VALIDATION_ERROR, "expiresAt must be in the future");
            }
            return request.expiresAt();
        }
        if (request.expiresInDays() != null) {
            return now.plus(request.expiresInDays(), ChronoUnit.DAYS);
        }
        return null;
    }

    private void recordExchangeLog(
            String projectId,
            String apiKeyId,
            int statusCode,
            long startNanos,
            String ip,
            String userAgent,
            String errorCode
    ) {
        long latencyMs = (System.nanoTime() - startNanos) / 1_000_000L;
        developerLogService.record(
                projectId,
                apiKeyId,
                "POST",
                "/api/v1/auth/api-key/token",
                statusCode,
                latencyMs,
                ip,
                userAgent,
                errorCode
        );
    }
}
