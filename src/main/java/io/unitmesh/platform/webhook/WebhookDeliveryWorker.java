package io.unitmesh.platform.webhook;

import io.unitmesh.platform.shared.config.PlatformProperties;
import io.unitmesh.platform.shared.metrics.PlatformMetrics;
import io.unitmesh.platform.shared.web.HttpRequestUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Component
public class WebhookDeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryWorker.class);
    private static final List<WebhookDeliveryStatus> DUE_STATUSES = List.of(
            WebhookDeliveryStatus.PENDING,
            WebhookDeliveryStatus.FAILED
    );

    private final WebhookDeliveryRepository deliveryRepository;
    private final WebhookRepository webhookRepository;
    private final WebhookRetryPolicy retryPolicy;
    private final RestClient webhookRestClient;
    private final PlatformProperties properties;
    private final PlatformMetrics metrics;

    public WebhookDeliveryWorker(
            WebhookDeliveryRepository deliveryRepository,
            WebhookRepository webhookRepository,
            WebhookRetryPolicy retryPolicy,
            @Qualifier("webhookRestClient") RestClient webhookRestClient,
            PlatformProperties properties,
            PlatformMetrics metrics
    ) {
        this.deliveryRepository = deliveryRepository;
        this.webhookRepository = webhookRepository;
        this.retryPolicy = retryPolicy;
        this.webhookRestClient = webhookRestClient;
        this.properties = properties;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${unitmesh.platform.webhook.poll-interval-ms:5000}")
    public void scheduledPoll() {
        if (!properties.getWebhook().isWorkerEnabled()) {
            return;
        }
        processDueDeliveries();
    }

    public int processDueDeliveries() {
        int batchSize = Math.max(1, properties.getWebhook().getBatchSize());
        List<WebhookDelivery> due = deliveryRepository.findDueDeliveries(
                DUE_STATUSES,
                Instant.now(),
                PageRequest.of(0, batchSize)
        );
        int processed = 0;
        for (WebhookDelivery delivery : due) {
            deliverById(delivery.getId());
            processed++;
        }
        return processed;
    }

    @Transactional
    public WebhookDelivery deliverById(String deliveryId) {
        WebhookDelivery delivery = deliveryRepository.findById(deliveryId).orElse(null);
        if (delivery == null) {
            return null;
        }
        Optional<Webhook> webhookOpt = webhookRepository.findById(delivery.getWebhookId());
        if (webhookOpt.isEmpty() || webhookOpt.get().getStatus() != WebhookStatus.ACTIVE) {
            Instant now = Instant.now();
            delivery.setStatus(WebhookDeliveryStatus.DEAD_LETTER);
            delivery.setLastError("Webhook is disabled or deleted");
            delivery.setNextAttemptAt(null);
            delivery.setLastAttemptAt(now);
            delivery.setUpdatedAt(now);
            metrics.recordWebhookDelivery("dead_letter", 0L);
            return deliveryRepository.save(delivery);
        }

        Webhook webhook = webhookOpt.get();
        Instant attemptStartedAt = Instant.now();
        String timestamp = String.valueOf(attemptStartedAt.getEpochSecond());
        String signature = WebhookSigner.sign(
                webhook.getSigningSecret(),
                timestamp,
                delivery.getEventId(),
                delivery.getPayload()
        );

        long startNanos = System.nanoTime();
        Integer httpStatus = null;
        String errorMessage = null;
        boolean delivered = false;

        try {
            httpStatus = webhookRestClient.post()
                    .uri(webhook.getUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(WebhookSigner.SIGNATURE_HEADER, signature)
                    .header(WebhookSigner.TIMESTAMP_HEADER, timestamp)
                    .header(WebhookSigner.EVENT_ID_HEADER, delivery.getEventId())
                    .header("User-Agent", "UnitMesh-Webhook/1.0")
                    .body(delivery.getPayload())
                    .exchange((req, res) -> res.getStatusCode().value());

            if (httpStatus != null && httpStatus >= 200 && httpStatus < 300) {
                delivered = true;
            } else {
                errorMessage = "Endpoint returned HTTP status " + httpStatus;
            }
        } catch (Exception ex) {
            errorMessage = ex.getClass().getSimpleName() + ": " + (ex.getMessage() != null ? ex.getMessage() : "Delivery error");
        }

        long latencyMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        Instant now = Instant.now();
        int newAttempts = delivery.getAttemptCount() + 1;

        delivery.setAttemptCount(newAttempts);
        delivery.setLastAttemptAt(now);
        delivery.setLastHttpStatus(httpStatus);
        delivery.setLastLatencyMs(latencyMs);
        delivery.setUpdatedAt(now);

        if (delivered) {
            delivery.setStatus(WebhookDeliveryStatus.DELIVERED);
            delivery.setDeliveredAt(now);
            delivery.setNextAttemptAt(null);
            delivery.setLastError(null);
            metrics.recordWebhookDelivery("delivered", latencyMs);
            log.debug("Delivered webhook deliveryId={} eventId={} status={} latencyMs={}",
                    delivery.getId(), delivery.getEventId(), httpStatus, latencyMs);
        } else {
            delivery.setLastError(HttpRequestUtils.truncate(errorMessage, 1000));
            if (retryPolicy.shouldDeadLetter(newAttempts, delivery.getMaxAttempts())) {
                delivery.setStatus(WebhookDeliveryStatus.DEAD_LETTER);
                delivery.setNextAttemptAt(null);
                metrics.recordWebhookDelivery("dead_letter", latencyMs);
                log.warn("Webhook delivery dead-lettered deliveryId={} eventId={} attempts={} error={}",
                        delivery.getId(), delivery.getEventId(), newAttempts, delivery.getLastError());
            } else {
                delivery.setStatus(WebhookDeliveryStatus.FAILED);
                delivery.setNextAttemptAt(retryPolicy.computeNextAttemptAt(now, newAttempts));
                metrics.recordWebhookDelivery("failed", latencyMs);
                log.debug("Webhook delivery failed deliveryId={} attempt={} nextAttemptAt={} error={}",
                        delivery.getId(), newAttempts, delivery.getNextAttemptAt(), delivery.getLastError());
            }
        }

        return deliveryRepository.save(delivery);
    }
}
