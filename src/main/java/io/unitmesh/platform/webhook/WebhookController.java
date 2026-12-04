package io.unitmesh.platform.webhook;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.unitmesh.platform.security.AuthenticatedPrincipal;
import io.unitmesh.platform.shared.api.ApiResponse;
import io.unitmesh.platform.shared.web.HttpRequestUtils;
import io.unitmesh.platform.shared.web.PaginationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/projects/{id}/webhooks")
@Tag(name = "Webhooks", description = "Webhook endpoints, delivery logs, and manual retries")
public class WebhookController {

    private static final Set<String> WEBHOOK_SORT_FIELDS = Set.of("createdAt", "updatedAt", "status", "url");
    private static final Set<String> DELIVERY_SORT_FIELDS = Set.of("createdAt", "updatedAt", "status", "attemptCount", "eventType");

    private final WebhookService webhookService;

    public WebhookController(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping
    @Operation(summary = "Create a webhook endpoint for a project (signing secret returned ONCE)")
    public ResponseEntity<ApiResponse<WebhookDtos.WebhookCreatedResponse>> createWebhook(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody WebhookDtos.CreateWebhookRequest request,
            HttpServletRequest httpRequest
    ) {
        WebhookDtos.WebhookCreatedResponse created = webhookService.createWebhook(
                id,
                principal,
                request,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @GetMapping
    @Operation(summary = "List webhooks configured for a project")
    public ResponseEntity<ApiResponse<List<WebhookDtos.WebhookResponse>>> listWebhooks(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", WEBHOOK_SORT_FIELDS);
        Page<WebhookDtos.WebhookResponse> webhooks = webhookService.listProjectWebhooks(id, principal, pageable);
        return ResponseEntity.ok(ApiResponse.page(webhooks));
    }

    @PatchMapping("/{webhookId}")
    @Operation(summary = "Update a webhook endpoint (URL, events, status, or rotate signing secret)")
    public ResponseEntity<ApiResponse<WebhookDtos.WebhookResponse>> updateWebhook(
            @PathVariable String id,
            @PathVariable String webhookId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody WebhookDtos.UpdateWebhookRequest request,
            HttpServletRequest httpRequest
    ) {
        WebhookDtos.WebhookResponse updated = webhookService.updateWebhook(
                id,
                webhookId,
                principal,
                request,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok(updated));
    }

    @DeleteMapping("/{webhookId}")
    @Operation(summary = "Delete a webhook endpoint")
    public ResponseEntity<ApiResponse<Map<String, Object>>> deleteWebhook(
            @PathVariable String id,
            @PathVariable String webhookId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            HttpServletRequest httpRequest
    ) {
        webhookService.deleteWebhook(
                id,
                webhookId,
                principal,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok(Map.of("id", webhookId, "deleted", true)));
    }

    @GetMapping("/{webhookId}/deliveries")
    @Operation(summary = "List delivery attempts for a webhook")
    public ResponseEntity<ApiResponse<List<WebhookDtos.WebhookDeliveryResponse>>> listDeliveries(
            @PathVariable String id,
            @PathVariable String webhookId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) WebhookDeliveryStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildPageable(page, size, sort, "createdAt", DELIVERY_SORT_FIELDS);
        Page<WebhookDtos.WebhookDeliveryResponse> deliveries =
                webhookService.listDeliveries(id, webhookId, principal, status, pageable);
        return ResponseEntity.ok(ApiResponse.page(deliveries));
    }

    @PostMapping("/{webhookId}/deliveries/{deliveryId}/retry")
    @Operation(summary = "Manually retry a failed or dead-lettered webhook delivery")
    public ResponseEntity<ApiResponse<WebhookDtos.WebhookDeliveryResponse>> retryDelivery(
            @PathVariable String id,
            @PathVariable String webhookId,
            @PathVariable String deliveryId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            HttpServletRequest httpRequest
    ) {
        WebhookDtos.WebhookDeliveryResponse retried = webhookService.manualRetryDelivery(
                id,
                webhookId,
                deliveryId,
                principal,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok(retried));
    }
}
