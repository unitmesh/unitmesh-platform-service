--liquibase formatted sql

--changeset unitmesh:001-create-projects context:required
CREATE TABLE projects (
    id CHAR(36) NOT NULL,
    owner_user_id CHAR(36) NOT NULL,
    name VARCHAR(120) NOT NULL,
    slug VARCHAR(100) NOT NULL,
    description VARCHAR(500) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_projects PRIMARY KEY (id),
    CONSTRAINT uq_projects_slug UNIQUE (slug),
    CONSTRAINT chk_projects_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'ARCHIVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_projects_owner_user_id ON projects (owner_user_id);
CREATE INDEX idx_projects_status ON projects (status);

--changeset unitmesh:002-create-api-keys context:required
CREATE TABLE api_keys (
    id CHAR(36) NOT NULL,
    project_id CHAR(36) NOT NULL,
    name VARCHAR(120) NOT NULL,
    key_prefix VARCHAR(32) NOT NULL,
    secret_hash VARCHAR(128) NOT NULL,
    scopes JSON NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    expires_at TIMESTAMP(6) NULL,
    last_used_at TIMESTAMP(6) NULL,
    revoked_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_api_keys PRIMARY KEY (id),
    CONSTRAINT uq_api_keys_key_prefix UNIQUE (key_prefix),
    CONSTRAINT fk_api_keys_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT chk_api_keys_status CHECK (status IN ('ACTIVE', 'REVOKED', 'EXPIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_api_keys_project_id ON api_keys (project_id);
CREATE INDEX idx_api_keys_status ON api_keys (status);

--changeset unitmesh:003-create-project-permissions context:required
CREATE TABLE project_permissions (
    id CHAR(36) NOT NULL,
    project_id CHAR(36) NOT NULL,
    permission_scope VARCHAR(64) NOT NULL,
    granted_by CHAR(36) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_project_permissions PRIMARY KEY (id),
    CONSTRAINT uq_project_permissions_scope UNIQUE (project_id, permission_scope),
    CONSTRAINT fk_project_permissions_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

--changeset unitmesh:004-create-webhooks context:required
CREATE TABLE webhooks (
    id CHAR(36) NOT NULL,
    project_id CHAR(36) NOT NULL,
    url VARCHAR(512) NOT NULL,
    description VARCHAR(255) NULL,
    subscribed_events JSON NOT NULL,
    signing_secret VARCHAR(128) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_webhooks PRIMARY KEY (id),
    CONSTRAINT fk_webhooks_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT chk_webhooks_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_webhooks_project_id ON webhooks (project_id);
CREATE INDEX idx_webhooks_status ON webhooks (status);

--changeset unitmesh:005-create-webhook-deliveries context:required
CREATE TABLE webhook_deliveries (
    id CHAR(36) NOT NULL,
    webhook_id CHAR(36) NOT NULL,
    project_id CHAR(36) NOT NULL,
    event_id CHAR(36) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload LONGTEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 10,
    next_attempt_at TIMESTAMP(6) NULL,
    last_http_status INT NULL,
    last_latency_ms BIGINT NULL,
    last_error VARCHAR(1000) NULL,
    last_attempt_at TIMESTAMP(6) NULL,
    delivered_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_webhook_deliveries PRIMARY KEY (id),
    CONSTRAINT fk_webhook_deliveries_webhook FOREIGN KEY (webhook_id) REFERENCES webhooks (id) ON DELETE CASCADE,
    CONSTRAINT fk_webhook_deliveries_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT chk_webhook_deliveries_status CHECK (status IN ('PENDING', 'DELIVERED', 'FAILED', 'DEAD_LETTER')),
    CONSTRAINT chk_webhook_deliveries_attempts CHECK (attempt_count >= 0 AND max_attempts > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_webhook_deliveries_webhook_status ON webhook_deliveries (webhook_id, status);
CREATE INDEX idx_webhook_deliveries_status_next_attempt ON webhook_deliveries (status, next_attempt_at);
CREATE INDEX idx_webhook_deliveries_project_created ON webhook_deliveries (project_id, created_at);
CREATE INDEX idx_webhook_deliveries_event_id ON webhook_deliveries (event_id);

--changeset unitmesh:006-create-api-request-logs context:required
CREATE TABLE api_request_logs (
    id CHAR(36) NOT NULL,
    project_id CHAR(36) NOT NULL,
    api_key_id CHAR(36) NULL,
    request_id VARCHAR(64) NOT NULL,
    http_method VARCHAR(16) NOT NULL,
    path VARCHAR(255) NOT NULL,
    status_code INT NOT NULL,
    latency_ms BIGINT NOT NULL,
    client_ip VARCHAR(64) NULL,
    user_agent VARCHAR(255) NULL,
    error_code VARCHAR(64) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_api_request_logs PRIMARY KEY (id),
    CONSTRAINT fk_api_request_logs_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_api_request_logs_project_created ON api_request_logs (project_id, created_at);
CREATE INDEX idx_api_request_logs_api_key ON api_request_logs (api_key_id);

--changeset unitmesh:007-create-platform-audit-logs context:required
CREATE TABLE platform_audit_logs (
    id CHAR(36) NOT NULL,
    actor_type VARCHAR(32) NOT NULL,
    actor_id VARCHAR(64) NOT NULL,
    action VARCHAR(100) NOT NULL,
    target_type VARCHAR(64) NOT NULL,
    target_id VARCHAR(64) NOT NULL,
    ip VARCHAR(64) NULL,
    user_agent VARCHAR(255) NULL,
    metadata JSON NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_platform_audit_logs PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_platform_audit_logs_actor ON platform_audit_logs (actor_id, created_at);
CREATE INDEX idx_platform_audit_logs_target ON platform_audit_logs (target_type, target_id);
CREATE INDEX idx_platform_audit_logs_action ON platform_audit_logs (action, created_at);

--changeset unitmesh:008-create-consumed-integration-events context:required
CREATE TABLE consumed_integration_events (
    id CHAR(36) NOT NULL,
    event_id CHAR(36) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    producer VARCHAR(100) NOT NULL,
    aggregate_id VARCHAR(64) NULL,
    occurred_at TIMESTAMP(6) NOT NULL,
    consumed_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_consumed_integration_events PRIMARY KEY (id),
    CONSTRAINT uq_consumed_integration_events_event_id UNIQUE (event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_consumed_events_type_consumed ON consumed_integration_events (event_type, consumed_at);

--changeset unitmesh:009-create-platform-signing-keys context:required
CREATE TABLE platform_signing_keys (
    id CHAR(36) NOT NULL,
    key_id VARCHAR(64) NOT NULL,
    algorithm VARCHAR(16) NOT NULL DEFAULT 'RS256',
    public_key_pem TEXT NOT NULL,
    private_key_pem TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    rotated_at TIMESTAMP(6) NULL,
    expires_at TIMESTAMP(6) NULL,
    CONSTRAINT pk_platform_signing_keys PRIMARY KEY (id),
    CONSTRAINT uq_platform_signing_keys_key_id UNIQUE (key_id),
    CONSTRAINT chk_platform_signing_keys_status CHECK (status IN ('ACTIVE', 'VERIFY_ONLY', 'RETIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_platform_signing_keys_status ON platform_signing_keys (status);
