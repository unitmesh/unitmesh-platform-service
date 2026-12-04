package io.unitmesh.platform.developerlog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "api_request_logs")
public class ApiRequestLog {

    @Id
    @Column(name = "id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String id;

    @Column(name = "project_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String projectId;

    @Column(name = "api_key_id", length = 36, columnDefinition = "CHAR(36)")
    private String apiKeyId;

    @Column(name = "request_id", nullable = false, length = 64)
    private String requestId;

    @Column(name = "http_method", nullable = false, length = 16)
    private String httpMethod;

    @Column(name = "path", nullable = false, length = 255)
    private String path;

    @Column(name = "status_code", nullable = false)
    private int statusCode;

    @Column(name = "latency_ms", nullable = false)
    private long latencyMs;

    @Column(name = "client_ip", length = 64)
    private String clientIp;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public ApiRequestLog() {
    }

    public ApiRequestLog(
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
        this.id = id;
        this.projectId = projectId;
        this.apiKeyId = apiKeyId;
        this.requestId = requestId;
        this.httpMethod = httpMethod;
        this.path = path;
        this.statusCode = statusCode;
        this.latencyMs = latencyMs;
        this.clientIp = clientIp;
        this.userAgent = userAgent;
        this.errorCode = errorCode;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getProjectId() {
        return projectId;
    }

    public String getApiKeyId() {
        return apiKeyId;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getHttpMethod() {
        return httpMethod;
    }

    public String getPath() {
        return path;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public long getLatencyMs() {
        return latencyMs;
    }

    public String getClientIp() {
        return clientIp;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
