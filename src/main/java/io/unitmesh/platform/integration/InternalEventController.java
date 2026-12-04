package io.unitmesh.platform.integration;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.unitmesh.platform.shared.api.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/events")
@Tag(name = "Internal Events", description = "Authenticated internal outbox event consumer")
public class InternalEventController {

    private final WebhookEventIngestionService ingestionService;

    public InternalEventController(WebhookEventIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping("/{eventType}")
    @Operation(summary = "Idempotently consume an outbox integration event and enqueue matching webhook deliveries")
    public ResponseEntity<ApiResponse<IntegrationDtos.EventIngestResponse>> consumeEvent(
            @PathVariable String eventType,
            @Valid @RequestBody IntegrationDtos.IntegrationEventRequest request
    ) {
        IntegrationDtos.EventIngestResponse result = ingestionService.ingestEvent(eventType, request);
        return ResponseEntity.ok(ApiResponse.ok(result));
    }
}
