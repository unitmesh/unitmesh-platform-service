package io.unitmesh.platform.audit;

import io.unitmesh.platform.shared.web.HttpRequestUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final PlatformAuditLogRepository repository;

    public AuditService(PlatformAuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(
            String actorType,
            String actorId,
            String action,
            String targetType,
            String targetId,
            String ip,
            String userAgent,
            Map<String, Object> metadata
    ) {
        try {
            PlatformAuditLog entry = new PlatformAuditLog(
                    UUID.randomUUID().toString(),
                    actorType != null ? actorType : "SYSTEM",
                    actorId != null ? actorId : "system",
                    action,
                    targetType,
                    targetId,
                    HttpRequestUtils.truncate(ip, 64),
                    HttpRequestUtils.truncate(userAgent, 255),
                    metadata,
                    Instant.now()
            );
            repository.save(entry);
        } catch (Exception ex) {
            log.error("Failed to write platform audit log for action={} target={}:{}", action, targetType, targetId, ex);
        }
    }

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> search(String action, String actorId, String targetType, Pageable pageable) {
        return repository.search(
                blankToNull(action),
                blankToNull(actorId),
                blankToNull(targetType),
                pageable
        ).map(AuditLogResponse::from);
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
