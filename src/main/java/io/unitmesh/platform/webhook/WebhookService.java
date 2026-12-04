package io.unitmesh.platform.webhook;

import io.unitmesh.platform.audit.AuditService;
import io.unitmesh.platform.project.Project;
import io.unitmesh.platform.project.ProjectService;
import io.unitmesh.platform.security.AuthenticatedPrincipal;
import io.unitmesh.platform.shared.exception.ErrorCode;
import io.unitmesh.platform.shared.exception.PlatformException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WebhookService {

    private final WebhookRepository webhookRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final ProjectService projectService;
    private final WebhookDeliveryWorker deliveryWorker;
    private final AuditService auditService;

    public WebhookService(
            WebhookRepository webhookRepository,
            WebhookDeliveryRepository deliveryRepository,
            ProjectService projectService,
            WebhookDeliveryWorker deliveryWorker,
            AuditService auditService
    ) {
        this.webhookRepository = webhookRepository;
        this.deliveryRepository = deliveryRepository;
        this.projectService = projectService;
        this.deliveryWorker = deliveryWorker;
        this.auditService = auditService;
    }

    @Transactional
    public WebhookDtos.WebhookCreatedResponse createWebhook(
            String projectId,
            AuthenticatedPrincipal principal,
            WebhookDtos.CreateWebhookRequest request,
            String ip,
            String userAgent
    ) {
        enforceWebhookAccess(principal);
        Project project = projectService.requireActiveOwnedProject(projectId, principal);
        validateUrl(request.url());
        List<String> events = validateEvents(request.subscribedEvents());

        String signingSecret = WebhookSigner.generateSigningSecret();
        Instant now = Instant.now();

        Webhook webhook = new Webhook(
                UUID.randomUUID().toString(),
                project.getId(),
                request.url().trim(),
                request.description() != null ? request.description().trim() : null,
                events,
                signingSecret,
                WebhookStatus.ACTIVE,
                now,
                now
        );
        webhookRepository.save(webhook);

        auditService.record(
                principal.isProjectToken() ? "PROJECT" : "USER",
                principal.getName(),
                "WEBHOOK_CREATED",
                "WEBHOOK",
                webhook.getId(),
                ip,
                userAgent,
                Map.of("projectId", project.getId(), "url", webhook.getUrl(), "events", events)
        );

        return new WebhookDtos.WebhookCreatedResponse(
                webhook.getId(),
                webhook.getProjectId(),
                webhook.getUrl(),
                webhook.getDescription(),
                webhook.getSubscribedEvents(),
                signingSecret,
                webhook.getStatus(),
                webhook.getCreatedAt(),
                webhook.getUpdatedAt()
        );
    }

    @Transactional(readOnly = true)
    public Page<WebhookDtos.WebhookResponse> listProjectWebhooks(
            String projectId,
            AuthenticatedPrincipal principal,
            Pageable pageable
    ) {
        enforceWebhookAccess(principal);
        projectService.requireOwnedProject(projectId, principal);
        return webhookRepository.findByProjectId(projectId, pageable)
                .map(w -> WebhookDtos.WebhookResponse.from(w, null));
    }

    @Transactional
    public WebhookDtos.WebhookResponse updateWebhook(
            String projectId,
            String webhookId,
            AuthenticatedPrincipal principal,
            WebhookDtos.UpdateWebhookRequest request,
            String ip,
            String userAgent
    ) {
        enforceWebhookAccess(principal);
        projectService.requireOwnedProject(projectId, principal);

        Webhook webhook = webhookRepository.findByIdAndProjectId(webhookId, projectId)
                .orElseThrow(() -> new PlatformException(ErrorCode.WEBHOOK_NOT_FOUND, "Webhook not found"));

        if (request.url() != null && !request.url().isBlank()) {
            validateUrl(request.url());
            webhook.setUrl(request.url().trim());
        }
        if (request.description() != null) {
            webhook.setDescription(request.description().trim());
        }
        if (request.subscribedEvents() != null) {
            webhook.setSubscribedEvents(validateEvents(request.subscribedEvents()));
        }
        if (request.status() != null) {
            webhook.setStatus(request.status());
        }

        String rotatedSecret = null;
        if (Boolean.TRUE.equals(request.rotateSecret())) {
            rotatedSecret = WebhookSigner.generateSigningSecret();
            webhook.setSigningSecret(rotatedSecret);
        }

        webhook.setUpdatedAt(Instant.now());
        webhookRepository.save(webhook);

        auditService.record(
                principal.isProjectToken() ? "PROJECT" : "USER",
                principal.getName(),
                "WEBHOOK_UPDATED",
                "WEBHOOK",
                webhook.getId(),
                ip,
                userAgent,
                Map.of(
                        "projectId", projectId,
                        "status", webhook.getStatus().name(),
                        "secretRotated", rotatedSecret != null
                )
        );

        return WebhookDtos.WebhookResponse.from(webhook, rotatedSecret);
    }

    @Transactional
    public void deleteWebhook(
            String projectId,
            String webhookId,
            AuthenticatedPrincipal principal,
            String ip,
            String userAgent
    ) {
        enforceWebhookAccess(principal);
        projectService.requireOwnedProject(projectId, principal);

        Webhook webhook = webhookRepository.findByIdAndProjectId(webhookId, projectId)
                .orElseThrow(() -> new PlatformException(ErrorCode.WEBHOOK_NOT_FOUND, "Webhook not found"));

        webhookRepository.delete(webhook);

        auditService.record(
                principal.isProjectToken() ? "PROJECT" : "USER",
                principal.getName(),
                "WEBHOOK_DELETED",
                "WEBHOOK",
                webhookId,
                ip,
                userAgent,
                Map.of("projectId", projectId, "url", webhook.getUrl())
        );
    }

    @Transactional(readOnly = true)
    public Page<WebhookDtos.WebhookDeliveryResponse> listDeliveries(
            String projectId,
            String webhookId,
            AuthenticatedPrincipal principal,
            WebhookDeliveryStatus status,
            Pageable pageable
    ) {
        enforceWebhookAccess(principal);
        projectService.requireOwnedProject(projectId, principal);
        webhookRepository.findByIdAndProjectId(webhookId, projectId)
                .orElseThrow(() -> new PlatformException(ErrorCode.WEBHOOK_NOT_FOUND, "Webhook not found"));

        return deliveryRepository.findByWebhookFiltered(webhookId, projectId, status, pageable)
                .map(WebhookDtos.WebhookDeliveryResponse::from);
    }

    public WebhookDtos.WebhookDeliveryResponse manualRetryDelivery(
            String projectId,
            String webhookId,
            String deliveryId,
            AuthenticatedPrincipal principal,
            String ip,
            String userAgent
    ) {
        enforceWebhookAccess(principal);
        projectService.requireOwnedProject(projectId, principal);

        Webhook webhook = webhookRepository.findByIdAndProjectId(webhookId, projectId)
                .orElseThrow(() -> new PlatformException(ErrorCode.WEBHOOK_NOT_FOUND, "Webhook not found"));

        if (webhook.getStatus() != WebhookStatus.ACTIVE) {
            throw new PlatformException(ErrorCode.FORBIDDEN, "Cannot retry delivery for a disabled webhook");
        }

        WebhookDelivery delivery = deliveryRepository.findByIdAndWebhookIdAndProjectId(deliveryId, webhookId, projectId)
                .orElseThrow(() -> new PlatformException(ErrorCode.DELIVERY_NOT_FOUND, "Webhook delivery not found"));

        Instant now = Instant.now();
        delivery.setStatus(WebhookDeliveryStatus.PENDING);
        delivery.setNextAttemptAt(now);
        if (delivery.getAttemptCount() >= delivery.getMaxAttempts()) {
            delivery.setMaxAttempts(delivery.getAttemptCount() + 1);
        }
        delivery.setUpdatedAt(now);
        deliveryRepository.saveAndFlush(delivery);

        WebhookDelivery attempted = deliveryWorker.deliverById(delivery.getId());

        auditService.record(
                principal.isProjectToken() ? "PROJECT" : "USER",
                principal.getName(),
                "WEBHOOK_DELIVERY_MANUAL_RETRY",
                "WEBHOOK_DELIVERY",
                deliveryId,
                ip,
                userAgent,
                Map.of(
                        "projectId", projectId,
                        "webhookId", webhookId,
                        "resultStatus", attempted != null ? attempted.getStatus().name() : "UNKNOWN"
                )
        );

        return WebhookDtos.WebhookDeliveryResponse.from(attempted != null ? attempted : delivery);
    }

    @Transactional(readOnly = true)
    public Page<WebhookDtos.WebhookResponse> searchAdminWebhooks(String projectId, WebhookStatus status, Pageable pageable) {
        String cleanProjectId = (projectId == null || projectId.isBlank()) ? null : projectId.trim();
        return webhookRepository.searchAdmin(cleanProjectId, status, pageable)
                .map(w -> WebhookDtos.WebhookResponse.from(w, null));
    }

    @Transactional(readOnly = true)
    public Page<WebhookDtos.WebhookDeliveryResponse> searchAdminDeliveries(
            String webhookId,
            String projectId,
            WebhookDeliveryStatus status,
            String eventType,
            Pageable pageable
    ) {
        String cleanWebhook = (webhookId == null || webhookId.isBlank()) ? null : webhookId.trim();
        String cleanProject = (projectId == null || projectId.isBlank()) ? null : projectId.trim();
        String cleanEvent = (eventType == null || eventType.isBlank()) ? null : eventType.trim();
        return deliveryRepository.searchAdmin(cleanWebhook, cleanProject, status, cleanEvent, pageable)
                .map(WebhookDtos.WebhookDeliveryResponse::from);
    }

    private static void enforceWebhookAccess(AuthenticatedPrincipal principal) {
        if (principal.isProjectToken() && !principal.hasScope("webhooks:manage")) {
            throw new PlatformException(ErrorCode.FORBIDDEN, "Missing required scope: webhooks:manage");
        }
    }

    private static void validateUrl(String url) {
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                    || uri.getHost() == null || uri.getHost().isBlank()) {
                throw new PlatformException(ErrorCode.VALIDATION_ERROR, "Invalid webhook URL");
            }
        } catch (IllegalArgumentException ex) {
            throw new PlatformException(ErrorCode.VALIDATION_ERROR, "Invalid webhook URL");
        }
    }

    private static List<String> validateEvents(List<String> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new PlatformException(ErrorCode.VALIDATION_ERROR, "At least one subscribed event is required");
        }
        List<String> unique = List.copyOf(new LinkedHashSet<>(requested));
        for (String event : unique) {
            if (!WebhookSigner.SUPPORTED_EVENTS.contains(event)) {
                throw new PlatformException(
                        ErrorCode.VALIDATION_ERROR,
                        "Unsupported webhook event type: " + event,
                        Map.of("supportedEvents", WebhookSigner.SUPPORTED_EVENTS)
                );
            }
        }
        return unique;
    }
}
