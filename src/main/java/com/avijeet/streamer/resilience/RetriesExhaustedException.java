package com.avijeet.streamer.resilience;

/**
 * Thrown by {@link RetryInterceptor} when all retry attempts have been exhausted.
 * Caught by {@link FallbackInterceptor} to trigger safe-default degradation.
 */
public class RetriesExhaustedException extends RuntimeException {

    public RetriesExhaustedException(String url, Throwable cause) {
        super("Retries exhausted for " + url, cause);
    }

    public RetriesExhaustedException(String url) {
        super("Retries exhausted for " + url);
    }
}
