package io.unitmesh.platform.audit;

import java.time.Instant;
import java.util.Map;

public record AuditLogResponse(
        String id,
        String actorType,
        String actorId,
        String action,
        String targetType,
        String targetId,
        String ip,
        String userAgent,
        Map<String, Object> metadata,
        Instant createdAt
) {
    public static AuditLogResponse from(PlatformAuditLog entity) {
        return new AuditLogResponse(
                entity.getId(),
                entity.getActorType(),
                entity.getActorId(),
                entity.getAction(),
                entity.getTargetType(),
                entity.getTargetId(),
                entity.getIp(),
                entity.getUserAgent(),
                entity.getMetadata(),
                entity.getCreatedAt()
        );
    }
}
