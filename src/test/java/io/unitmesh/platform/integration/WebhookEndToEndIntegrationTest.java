package io.unitmesh.platform.integration;

import com.fasterxml.jackson.databind.JsonNode;
import io.unitmesh.platform.webhook.WebhookDelivery;
import io.unitmesh.platform.webhook.WebhookDeliveryRepository;
import io.unitmesh.platform.webhook.WebhookDeliveryStatus;
import io.unitmesh.platform.webhook.WebhookDeliveryWorker;
import io.unitmesh.platform.webhook.WebhookSigner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WebhookEndToEndIntegrationTest extends BasePlatformIntegrationTest {

    @Autowired
    private WebhookDeliveryWorker deliveryWorker;

    @Autowired
    private WebhookDeliveryRepository deliveryRepository;

    @BeforeEach
    void resetMockReceiver() {
        CAPTURED_WEBHOOKS.clear();
        WEBHOOK_HTTP_STATUS.set(200);
    }

    @Test
    void eventConsumptionDeduplicationSignedDeliveryRetryDeadLetterManualRetryAndAdminApis() throws Exception {
        String ownerId = UUID.randomUUID().toString();
        String adminId = UUID.randomUUID().toString();
        String ownerJwt = mintUserJwt(ownerId, "whowner", List.of("USER", "DEVELOPER"));
        String adminJwt = mintUserJwt(adminId, "sysadmin", List.of("USER", "ADMIN"));

        // 1. Create project & webhook
        String slug = "wh-proj-" + UUID.randomUUID().toString().substring(0, 8);
        MvcResult projRes = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + ownerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Webhook Project",
                                "slug", slug
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = objectMapper.readTree(projRes.getResponse().getContentAsString()).at("/data/id").asText();

        MvcResult whRes = mockMvc.perform(post("/api/v1/projects/" + projectId + "/webhooks")
                        .header("Authorization", "Bearer " + ownerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "url", webhookReceiverUrl(),
                                "description", "Local test receiver",
                                "subscribedEvents", List.of("transfer.completed", "balance.minted")
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.signingSecret").isString())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andReturn();
        JsonNode whData = objectMapper.readTree(whRes.getResponse().getContentAsString()).get("data");
        String webhookId = whData.get("id").asText();
        String signingSecret = whData.get("signingSecret").asText();
        assertThat(signingSecret).startsWith("whsec_");

        // 2. Internal event endpoint enforces X-Internal-Service-Token
        String eventId1 = UUID.randomUUID().toString();
        Map<String, Object> event1 = Map.of(
                "eventId", eventId1,
                "eventType", "transfer.completed",
                "occurredAt", Instant.now().toString(),
                "producer", "unitmesh-payment-service",
                "aggregateId", UUID.randomUUID().toString(),
                "payload", Map.of(
                        "projectId", projectId,
                        "reference", "TX-001",
                        "amount", "250.00",
                        "currency", "HTS"
                )
        );

        mockMvc.perform(post("/internal/v1/events/transfer.completed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(event1)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

        // 3. Valid event ingestion schedules 1 PENDING delivery
        mockMvc.perform(post("/internal/v1/events/transfer.completed")
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(event1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eventId").value(eventId1))
                .andExpect(jsonPath("$.data.duplicate").value(false))
                .andExpect(jsonPath("$.data.deliveriesScheduled").value(1));

        // 4. Duplicate eventId is idempotent (200 OK, duplicate=true, deliveriesScheduled=0)
        mockMvc.perform(post("/internal/v1/events/transfer.completed")
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(event1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.duplicate").value(true))
                .andExpect(jsonPath("$.data.deliveriesScheduled").value(0));

        // 5. Run delivery worker -> HTTP 200 -> verify exact HMAC-SHA256 signature & headers
        int processed = deliveryWorker.processDueDeliveries();
        assertThat(processed).isGreaterThanOrEqualTo(1);
        assertThat(CAPTURED_WEBHOOKS).hasSize(1);

        CapturedWebhook captured = CAPTURED_WEBHOOKS.get(0);
        assertThat(captured.eventId()).isEqualTo(eventId1);
        assertThat(captured.timestamp()).matches("^\\d+$");
        assertThat(captured.signature()).startsWith("v1=");
        assertThat(WebhookSigner.verify(
                signingSecret,
                captured.timestamp(),
                captured.eventId(),
                captured.rawBody(),
                captured.signature()
        )).isTrue();

        // Check delivery log via API
        mockMvc.perform(get("/api/v1/projects/" + projectId + "/webhooks/" + webhookId + "/deliveries")
                        .header("Authorization", "Bearer " + ownerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.totalElements").value(1))
                .andExpect(jsonPath("$.data[0].status").value("DELIVERED"))
                .andExpect(jsonPath("$.data[0].attemptCount").value(1))
                .andExpect(jsonPath("$.data[0].lastHttpStatus").value(200));

        // 6. Test failure -> retry backoff -> dead-letter after 10 attempts -> manual retry succeeds!
        WEBHOOK_HTTP_STATUS.set(500);
        CAPTURED_WEBHOOKS.clear();

        String eventId2 = UUID.randomUUID().toString();
        Map<String, Object> event2 = Map.of(
                "eventId", eventId2,
                "eventType", "balance.minted",
                "occurredAt", Instant.now().toString(),
                "producer", "unitmesh-payment-service",
                "aggregateId", UUID.randomUUID().toString(),
                "payload", Map.of(
                        "projectId", projectId,
                        "amount", "1000.00",
                        "currency", "HTS"
                )
        );

        mockMvc.perform(post("/internal/v1/events/balance.minted")
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(event2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deliveriesScheduled").value(1));

        WebhookDelivery failingDelivery = deliveryRepository.findAll().stream()
                .filter(d -> eventId2.equals(d.getEventId()))
                .findFirst()
                .orElseThrow();

        // Attempt 1 fails -> FAILED with nextAttemptAt ~ 1 minute in future
        WebhookDelivery after1 = deliveryWorker.deliverById(failingDelivery.getId());
        assertThat(after1.getStatus()).isEqualTo(WebhookDeliveryStatus.FAILED);
        assertThat(after1.getAttemptCount()).isEqualTo(1);
        assertThat(after1.getLastHttpStatus()).isEqualTo(500);
        assertThat(after1.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(50));

        // Exhaust remaining attempts 2..10
        WebhookDelivery current = after1;
        for (int attempt = 2; attempt <= 10; attempt++) {
            current.setNextAttemptAt(Instant.now().minusSeconds(1));
            deliveryRepository.saveAndFlush(current);
            current = deliveryWorker.deliverById(current.getId());
        }

        assertThat(current.getStatus()).isEqualTo(WebhookDeliveryStatus.DEAD_LETTER);
        assertThat(current.getAttemptCount()).isEqualTo(10);
        assertThat(current.getNextAttemptAt()).isNull();

        // Recover receiver -> manual retry via REST API succeeds!
        WEBHOOK_HTTP_STATUS.set(200);
        CAPTURED_WEBHOOKS.clear();

        mockMvc.perform(post("/api/v1/projects/" + projectId + "/webhooks/" + webhookId
                        + "/deliveries/" + current.getId() + "/retry")
                        .header("Authorization", "Bearer " + ownerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DELIVERED"))
                .andExpect(jsonPath("$.data.attemptCount").value(11))
                .andExpect(jsonPath("$.data.lastHttpStatus").value(200));

        assertThat(CAPTURED_WEBHOOKS).hasSize(1);
        CapturedWebhook retriedCapture = CAPTURED_WEBHOOKS.get(0);
        assertThat(WebhookSigner.verify(
                signingSecret,
                retriedCapture.timestamp(),
                retriedCapture.eventId(),
                retriedCapture.rawBody(),
                retriedCapture.signature()
        )).isTrue();

        // 7. Admin API authorization & endpoints
        mockMvc.perform(get("/api/v1/admin/projects")
                        .header("Authorization", "Bearer " + ownerJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/v1/admin/projects")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.meta.totalElements").isNumber());

        mockMvc.perform(get("/api/v1/admin/webhooks")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").isNotEmpty());

        mockMvc.perform(get("/api/v1/admin/webhooks/deliveries")
                        .param("eventType", "balance.minted")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].eventId").value(eventId2));

        mockMvc.perform(patch("/api/v1/admin/projects/" + projectId + "/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "SUSPENDED",
                                "reason", "Policy review"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"));

        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.totalElements").isNumber());

        mockMvc.perform(get("/api/v1/admin/platform/audit-logs")
                        .param("action", "ADMIN_PROJECT_STATUS_CHANGED")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].action").value("ADMIN_PROJECT_STATUS_CHANGED"));
    }
}
