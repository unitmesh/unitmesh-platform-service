# syntax=docker/dockerfile:1.7

FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY docs/openapi/openapi.yaml ./docs/openapi/openapi.yaml
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine AS runtime

LABEL org.opencontainers.image.title="unitmesh-platform-service" \
      org.opencontainers.image.description="UnitMesh Platform Service - Developer projects, API keys, Project JWT/JWKS, webhooks, and integration administration" \
      org.opencontainers.image.version="1.0.0" \
      org.opencontainers.image.vendor="UnitMesh" \
      org.opencontainers.image.source="https://github.com/unitmesh/unitmesh-platform-service"

RUN addgroup -S unitmesh && adduser -S -G unitmesh unitmesh \
    && apk add --no-cache curl

WORKDIR /app
COPY --from=builder /build/target/unitmesh-platform-service-*.jar /app/app.jar
RUN chown -R unitmesh:unitmesh /app

USER unitmesh

EXPOSE 8083

HEALTHCHECK --interval=15s --timeout=5s --start-period=30s --retries=5 \
  CMD curl -fsS http://localhost:8083/actuator/health/readiness || exit 1

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-Djava.security.egd=file:/dev/./urandom", "-jar", "/app/app.jar"]
