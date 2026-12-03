package com.musictransfer.common;

import com.musictransfer.config.AppProperties;
import com.musictransfer.exception.PlatformApiException;
import com.musictransfer.exception.QuotaExceededException;
import com.musictransfer.exception.RateLimitExceededException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * Executes transient platform operations with bounded exponential backoff and Retry-After respect.
 */
@Slf4j
@Component
public class RetryExecutor {

    private final AppProperties appProperties;

    public RetryExecutor(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public <T> T execute(String operationName, Supplier<T> action) {
        int maxRetries = Math.max(0, appProperties.getHttp().getMaxRetries());
        long backoffMs = Math.max(1L, appProperties.getHttp().getInitialBackoffMs());
        int attempt = 0;

        while (true) {
            try {
                return action.get();
            } catch (QuotaExceededException ex) {
                throw ex;
            } catch (PlatformApiException ex) {
                if (!ex.isRetryable() || attempt >= maxRetries) {
                    throw ex;
                }
                long delayMs = computeDelayMs(ex, backoffMs);
                log.warn(
                        "Retryable failure during {} (attempt {}/{}): status={}, code={}, waiting {} ms",
                        operationName,
                        attempt + 1,
                        maxRetries,
                        ex.getHttpStatus(),
                        ex.getErrorCode(),
                        delayMs
                );
                sleepQuietly(delayMs);
                attempt++;
                backoffMs = Math.min(backoffMs * 2, 10_000L);
            }
        }
    }

    private long computeDelayMs(PlatformApiException ex, long defaultBackoffMs) {
        if (ex instanceof RateLimitExceededException rateLimit && rateLimit.getRetryAfterSeconds() != null) {
            long retryAfterMs = Math.max(1L, rateLimit.getRetryAfterSeconds()) * 1000L;
            return Math.min(retryAfterMs, 15_000L);
        }
        return defaultBackoffMs;
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during retry backoff", ie);
        }
    }
}
