# UnitMesh Platform Service

`unitmesh-platform-service` is the Developer Platform & Integration service for **UnitMesh** (open-source virtual accounting & ledger infrastructure).

> **Important Legal & Non-Cryptocurrency Disclaimer:** UnitMesh is **NOT** a cryptocurrency, coin, token, blockchain, bank, or financial service. It is open-source double-entry virtual accounting software provided "AS IS" under the [MIT License](LICENSE). All units managed by UnitMesh have **zero real-world monetary value**. See [DISCLAIMER.md](DISCLAIMER.md).

## Responsibilities

- **Developer Projects**: project lifecycle (`ACTIVE`, `SUSPENDED`, `ARCHIVED`), strict owner isolation, and per-project permission scopes.
- **API Keys & Project JWTs**: secure API key generation (`um_live_<prefix>_<random>`), hashed secret storage (raw secret returned once and never stored), scope & expiry enforcement, and short-lived (5-minute) RS256 Project JWT exchange (`POST /api/v1/auth/api-key/token`).
- **Platform JWKS**: RS256 signing key lifecycle and rotation, published at `GET /.well-known/jwks.json` and `GET /platform/.well-known/jwks.json` so Payment Service verifies Project JWTs locally without ever receiving raw API keys.
- **Webhook System**: project webhook subscriptions, idempotent internal outbox event ingestion (`POST /internal/v1/events/{eventType}`), HMAC-SHA256 signed HTTP delivery (`v1=<hex>` over `"<timestamp>.<eventId>.<rawBody>"`), exponential backoff retries (`[1m, 5m, 30m, 2h, 12h, 12h, 12h, 12h, 12h]`, max 10 attempts), dead-lettering, delivery logs, and manual retry.
- **Cross-Service Integrations**: authenticated internal REST calls to Identity Service (`/internal/v1/oauth-clients`) and Payment Service (`/internal/v1/project-accounts`).
- **Developer Request Logs & Audit Trail**: paginated per-project request logs and append-only `platform_audit_logs`.
- **Platform Admin APIs**: role-restricted (`/api/v1/admin/**`, `ADMIN` role) inspection and governance for projects, API keys, webhooks, deliveries, and audit logs.

## Technology Stack

- Java 21 LTS, Spring Boot 3.4.3, Maven
- MySQL 8.0+ (InnoDB, `utf8mb4`, UTC `TIMESTAMP(6)`, `CHAR(36)` UUID PKs)
- Liquibase (`db/changelog/db.changelog-master.yaml` + formatted SQL changesets, separate `required` and `dev` contexts)
- Nimbus JOSE + JWT (RS256 signing & Identity JWKS verification with key rotation support)
- Springdoc OpenAPI 3 (`/swagger-ui`, `/v3/api-docs`)
- Spring Boot Actuator + Micrometer Prometheus (`/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`, `/actuator/prometheus`)

## Running Locally

### Prerequisites
- Java 21 + Maven 3.9+ (or Docker)
- MySQL 8.0+ database `unitmesh_platform`

### Build & Test
```bash
mvn test
```

### Run with `dev` profile
```bash
SPRING_PROFILES_ACTIVE=dev \
SPRING_DATASOURCE_URL="jdbc:mysql://localhost:3306/unitmesh_platform?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=utf8" \
SPRING_DATASOURCE_USERNAME=unitmesh \
SPRING_DATASOURCE_PASSWORD=unitmesh \
UNITMESH_INTERNAL_SERVICE_TOKEN=dev-internal-service-token \
mvn spring-boot:run
```

### Build OCI Image
```bash
docker build -t ghcr.io/unitmesh/unitmesh-platform-service:1.0.0 .
```

## Documentation

- **Live Per-Repo Docs (GitHub Pages)**: [https://unitmesh.github.io/unitmesh-platform-service/](https://unitmesh.github.io/unitmesh-platform-service/)
- **Interactive Platform API Reference**: [https://unitmesh.github.io/unitmesh-platform-service/api/](https://unitmesh.github.io/unitmesh-platform-service/api/)
- **Unified UnitMesh API Portal**: [https://unitmesh.github.io/api/](https://unitmesh.github.io/api/)
- **Authoritative OpenAPI 3.0 Spec**: [`docs/openapi/openapi.yaml`](docs/openapi/openapi.yaml) | [`docs/openapi/openapi.json`](docs/openapi/openapi.json) | [`docs/openapi/codegen-config.yaml`](docs/openapi/codegen-config.yaml)
- [Runtime Contract](docs/RUNTIME-CONTRACT.md) — ports, environment variables, secrets, database & Liquibase contract, health/readiness probes, and compatibility matrix.
- Local OpenAPI 3 UI (when running): `http://localhost:8083/swagger-ui`
- Local OpenAPI 3 JSON/YAML: `http://localhost:8083/v3/api-docs` | `http://localhost:8083/v3/api-docs.yaml`

### OpenAPI Export & Codegen
```bash
# Re-export authoritative OpenAPI YAML & JSON from Springdoc
mvn test -Dtest=OpenApiContractExportTest -Dunitmesh.export-openapi=true -Dopenapi.generator.maven.plugin.skip=true

# Generate Spring Boot 3 contract interfaces/models and verify full test suite + OpenAPI snapshot
mvn clean test
```
