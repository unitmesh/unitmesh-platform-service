package io.unitmesh.platform.unit;

import io.unitmesh.platform.webhook.WebhookRetryPolicy;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookRetryPolicyTest {

    private final WebhookRetryPolicy policy = new WebhookRetryPolicy();

    @Test
    void backoffScheduleMatchesContractExactly() {
        List<Duration> expected = List.of(
                Duration.ofMinutes(1),
                Duration.ofMinutes(5),
                Duration.ofMinutes(30),
                Duration.ofHours(2),
                Duration.ofHours(12),
                Duration.ofHours(12),
                Duration.ofHours(12),
                Duration.ofHours(12),
                Duration.ofHours(12)
        );

        assertThat(WebhookRetryPolicy.BACKOFF_SCHEDULE).isEqualTo(expected);
        for (int attempt = 1; attempt <= 9; attempt++) {
            assertThat(policy.delayAfterFailedAttempt(attempt)).isEqualTo(expected.get(attempt - 1));
        }
        // Beyond schedule length caps at 12h
        assertThat(policy.delayAfterFailedAttempt(10)).isEqualTo(Duration.ofHours(12));
    }

    @Test
    void deadLetterTriggersAtMaxAttemptsTen() {
        for (int attempt = 1; attempt < 10; attempt++) {
            assertThat(policy.shouldDeadLetter(attempt, WebhookRetryPolicy.DEFAULT_MAX_ATTEMPTS)).isFalse();
        }
        assertThat(policy.shouldDeadLetter(10, WebhookRetryPolicy.DEFAULT_MAX_ATTEMPTS)).isTrue();
        assertThat(policy.shouldDeadLetter(11, WebhookRetryPolicy.DEFAULT_MAX_ATTEMPTS)).isTrue();
    }

    @Test
    void computeNextAttemptAtAddsExpectedDelay() {
        Instant base = Instant.parse("2026-12-04T07:00:00Z");
        assertThat(policy.computeNextAttemptAt(base, 1)).isEqualTo(Instant.parse("2026-12-04T07:01:00Z"));
        assertThat(policy.computeNextAttemptAt(base, 2)).isEqualTo(Instant.parse("2026-12-04T07:05:00Z"));
        assertThat(policy.computeNextAttemptAt(base, 3)).isEqualTo(Instant.parse("2026-12-04T07:30:00Z"));
        assertThat(policy.computeNextAttemptAt(base, 4)).isEqualTo(Instant.parse("2026-12-04T09:00:00Z"));
        assertThat(policy.computeNextAttemptAt(base, 5)).isEqualTo(Instant.parse("2026-12-04T19:00:00Z"));
    }
}
