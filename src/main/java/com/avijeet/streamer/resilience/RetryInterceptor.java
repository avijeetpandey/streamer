package com.avijeet.streamer.resilience;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import com.avijeet.streamer.interceptor.InterceptorChain;
import com.avijeet.streamer.interceptor.RequestInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

// Exponential backoff with full jitter; only retries idempotent requests on 5xx.
@Component
public class RetryInterceptor implements RequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RetryInterceptor.class);

    private static final int  MAX_ATTEMPTS  = 3;
    private static final long BASE_DELAY_MS = 100L;
    private static final long MAX_DELAY_MS  = 2_000L;

    private static final Set<String> IDEMPOTENT_METHODS = Set.of("GET", "HEAD", "PUT", "DELETE");

    @Override
    public StreamerResponse intercept(StreamerRequest request, InterceptorChain chain) throws Exception {
        boolean retryEligible = request.idempotent()
                || IDEMPOTENT_METHODS.contains(request.method().toUpperCase());

        if (!retryEligible) {
            log.debug("Request is not retry-eligible (non-idempotent {}). Skipping retry.", request.method());
            return chain.proceed(request);
        }

        Exception lastException = null;

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            try {
                StreamerResponse response = chain.proceed(request);

                if (!isRetryableStatus(response.statusCode())) {
                    return response;
                }

                log.warn("Retryable status {} on attempt {}/{} for url={}",
                        response.statusCode(), attempt + 1, MAX_ATTEMPTS, request.url());
            } catch (Exception e) {
                lastException = e;
                log.warn("Attempt {}/{} threw exception for url={}: {}",
                        attempt + 1, MAX_ATTEMPTS, request.url(), e.getMessage());
            }

            if (attempt < MAX_ATTEMPTS - 1) {
                long delay = exponentialBackoffWithFullJitter(attempt);
                log.debug("Backoff {}ms before attempt {} for url={}", delay, attempt + 2, request.url());
                Thread.sleep(delay);
            }
        }

        if (lastException != null) {
            throw new RetriesExhaustedException(request.url(), lastException);
        }
        throw new RetriesExhaustedException(request.url());
    }

    private boolean isRetryableStatus(int status) {
        return status >= 500 && status < 600;
    }

    // Full jitter: sleep = random(0, min(cap, base * 2^attempt))
    // Avoids thundering-herd by spreading retries across the full backoff window.
    private long exponentialBackoffWithFullJitter(int attempt) {
        long ceiling = Math.min(MAX_DELAY_MS, BASE_DELAY_MS * (1L << attempt));
        return ThreadLocalRandom.current().nextLong(0, ceiling + 1);
    }
}
