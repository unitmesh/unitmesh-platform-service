package io.unitmesh.platform.developerlog;

import java.time.Instant;

public final class DeveloperLogDtos {

    private DeveloperLogDtos() {
    }

    public record ApiRequestLogResponse(
            String id,
            String projectId,
            String apiKeyId,
            String requestId,
            String httpMethod,
            String path,
            int statusCode,
            long latencyMs,
            String clientIp,
            String userAgent,
            String errorCode,
            Instant createdAt
    ) {
        public static ApiRequestLogResponse from(ApiRequestLog entity) {
            return new ApiRequestLogResponse(
                    entity.getId(),
                    entity.getProjectId(),
                    entity.getApiKeyId(),
                    entity.getRequestId(),
                    entity.getHttpMethod(),
                    entity.getPath(),
                    entity.getStatusCode(),
                    entity.getLatencyMs(),
                    entity.getClientIp(),
                    entity.getUserAgent(),
                    entity.getErrorCode(),
                    entity.getCreatedAt()
            );
        }
    }
}
