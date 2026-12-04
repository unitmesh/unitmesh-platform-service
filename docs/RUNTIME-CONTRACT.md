# Runtime Contract — `unitmesh-platform-service`

This document defines the runtime configuration and operational contract for `ghcr.io/unitmesh/unitmesh-platform-service:1.0.0`.

> **Deployment Artifacts Notice:** UnitMesh publishes source code, independently versioned OCI container images, and local Docker Compose orchestration (`unitmesh-compose`) only. **Kubernetes manifests, Helm charts, Kustomize overlays, ArgoCD applications, and GitOps repositories are explicitly NOT supplied.** Operators targeting Kubernetes, ArgoCD, Nomad, ECS, or other orchestrators author their own deployment definitions from this runtime contract. This service makes no runtime assumptions about Kubernetes or ArgoCD.

## 1. Network & Ports

| Port | Protocol | Purpose |
|------|----------|---------|
| `8083` (configurable via `SERVER_PORT`) | HTTP | REST API, JWKS, Internal Event Consumer, OpenAPI, Actuator |

## 2. Health, Readiness & Observability Endpoints

| Path | Auth | Purpose |
|------|------|---------|
| `GET /actuator/health` | Public | Aggregate service health |
| `GET /actuator/health/liveness` | Public | Process liveness probe |
| `GET /actuator/health/readiness` | Public | Traffic readiness probe (includes DB connectivity) |
| `GET /actuator/info` | Public | Application build metadata |
| `GET /actuator/metrics` | Public | Micrometer metric catalog |
| `GET /actuator/prometheus` | Public | Prometheus scrape endpoint |
| `GET /.well-known/jwks.json` | Public | Platform RS256 public JWKS (RFC 7517) |
| `GET /platform/.well-known/jwks.json` | Public | Reverse-proxy alias for Platform public JWKS |

## 3. Environment Variables & Secrets

### Required in Production
| Variable | Secret | Default | Description |
|----------|--------|---------|-------------|
| `SPRING_DATASOURCE_URL` | No | `jdbc:mysql://localhost:3306/unitmesh_platform?...` | MySQL 8 JDBC URL (must use UTC timezone and utf8mb4) |
| `SPRING_DATASOURCE_USERNAME` | No | `unitmesh` | Platform DB username |
| `SPRING_DATASOURCE_PASSWORD` | **Yes** | `unitmesh` | Platform DB password |
| `UNITMESH_INTERNAL_SERVICE_TOKEN` | **Yes** | `dev-internal-service-token` | Shared token for `X-Internal-Service-Token` on `/internal/v1/**` |
| `UNITMESH_API_KEY_PEPPER` | **Yes** | *(empty)* | HMAC-SHA256 pepper for hashing API key secrets (strongly recommended in production) |

### Service Configuration
| Variable | Default | Description |
|----------|---------|-------------|
| `SERVER_PORT` | `8083` | HTTP listen port |
| `SPRING_PROFILES_ACTIVE` | *(none)* | Spring profile (`dev`, `test`, `prod`) |
| `SPRING_LIQUIBASE_ENABLED` | `true` | Set to `false` to run Liquibase migrations as a separate pre-deployment step |
| `SPRING_LIQUIBASE_CONTEXTS` | `required` (`required,dev` in `dev`) | Liquibase contexts (`required` for production; never include `dev` in production) |
| `UNITMESH_PLATFORM_JWT_ISSUER` | `http://unitmesh-platform-service:8083` | `iss` claim in issued RS256 Project JWTs |
| `UNITMESH_PROJECT_JWT_TTL_SECONDS` | `300` | Lifetime of issued Project JWTs in seconds (5 minutes) |
| `UNITMESH_CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | Comma-separated CORS origin allowlist |
| `UNITMESH_IDENTITY_BASE_URL` | `http://unitmesh-identity-service:8081` | Identity Service base URL for `/internal/v1/oauth-clients` |
| `UNITMESH_IDENTITY_JWKS_URL` | `http://unitmesh-identity-service:8081/.well-known/jwks.json` | Identity JWKS endpoint for local user JWT verification |
| `UNITMESH_JWT_ISSUER` | `http://unitmesh-identity-service:8081` | Expected `iss` claim for Identity Service user JWTs |
| `UNITMESH_IDENTITY_JWKS_CACHE_TTL_SECONDS` | `300` | Identity JWKS cache TTL (unknown `kid` triggers immediate refresh) |
| `UNITMESH_PAYMENT_BASE_URL` | `http://unitmesh-payment-service:8082` | Payment Service base URL for `/internal/v1/project-accounts` |
| `UNITMESH_WEBHOOK_WORKER_ENABLED` | `true` | Enables/disables the scheduled outbound webhook delivery worker |
| `UNITMESH_WEBHOOK_POLL_INTERVAL_MS` | `5000` | Fixed delay between webhook delivery polls |
| `UNITMESH_WEBHOOK_BATCH_SIZE` | `50` | Maximum due deliveries processed per poll |
| `UNITMESH_WEBHOOK_CONNECT_TIMEOUT_MS` | `5000` | Outbound webhook TCP connect timeout |
| `UNITMESH_WEBHOOK_READ_TIMEOUT_MS` | `10000` | Outbound webhook HTTP read timeout |
| `UNITMESH_WEBHOOK_MAX_ATTEMPTS` | `10` | Maximum delivery attempts before marking `DEAD_LETTER` |

## 4. Database Requirements & Migration Strategy

- **Engine**: MySQL 8.0+, InnoDB, `utf8mb4_unicode_ci`, UTC session timezone.
- **Database Isolation**: Dedicated schema `unitmesh_platform`. Never shares tables or foreign keys with Identity or Payment databases.
- **Liquibase**: Master changelog at `classpath:db/changelog/db.changelog-master.yaml`. No production secrets exist in any changeset.
- **Rolling Upgrades**: Disable startup migration (`SPRING_LIQUIBASE_ENABLED=false`) when running migrations as an external pre-deployment job.

## 5. Startup Order & Service Compatibility

1. MySQL 8 (`unitmesh_platform`) must be reachable before startup.
2. `unitmesh-identity-service` (`1.0.x`) should be reachable for user JWT JWKS verification and OAuth client management.
3. `unitmesh-payment-service` (`1.0.x`) should be reachable for project application account management and will verify Platform Project JWTs via `GET /.well-known/jwks.json`.

### Compatible Service Versions
| Component | Compatible Version |
|-----------|-------------------|
| `unitmesh-identity-service` | `1.0.x` |
| `unitmesh-payment-service` | `1.0.x` |
| `unitmesh-web` | `1.0.x` |
| MySQL | `8.0+` |
