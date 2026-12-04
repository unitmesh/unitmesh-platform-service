package io.unitmesh.platform.webhook;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Component
public class WebhookRetryPolicy {

    public static final int DEFAULT_MAX_ATTEMPTS = 10;

    public static final List<Duration> BACKOFF_SCHEDULE = List.of(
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

    public Duration delayAfterFailedAttempt(int failedAttemptCount) {
        if (failedAttemptCount <= 0) {
            return Duration.ZERO;
        }
        int index = Math.min(failedAttemptCount - 1, BACKOFF_SCHEDULE.size() - 1);
        return BACKOFF_SCHEDULE.get(index);
    }

    public boolean shouldDeadLetter(int failedAttemptCount, int maxAttempts) {
        return failedAttemptCount >= maxAttempts;
    }

    public Instant computeNextAttemptAt(Instant now, int failedAttemptCount) {
        return now.plus(delayAfterFailedAttempt(failedAttemptCount));
    }
}
