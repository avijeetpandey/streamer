package com.avijeet.streamer.resilience;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import com.avijeet.streamer.interceptor.InterceptorChain;
import com.avijeet.streamer.interceptor.RequestInterceptor;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

// Trips when error rate > 50% over a sliding window.
// Fails fast if OPEN so no network I/O is attempted.
@Component
public class CircuitBreakerInterceptor implements RequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerInterceptor.class);
    private static final String CB_NAME = "streamer";

    private final CircuitBreaker circuitBreaker;

    public CircuitBreakerInterceptor(CircuitBreakerRegistry registry) {
        this.circuitBreaker = registry.circuitBreaker(CB_NAME);
    }

    @Override
    public StreamerResponse intercept(StreamerRequest request, InterceptorChain chain) throws Exception {
        if (!circuitBreaker.tryAcquirePermission()) {
            log.warn("Circuit breaker OPEN — failing fast. url={}", request.url());
            throw CallNotPermittedException.createCallNotPermittedException(circuitBreaker);
        }

        long startNanos = System.nanoTime();
        try {
            StreamerResponse response = chain.proceed(request);
            long durationNanos = System.nanoTime() - startNanos;

            if (isServerError(response.statusCode())) {
                circuitBreaker.onError(durationNanos, TimeUnit.NANOSECONDS,
                        new RuntimeException("Downstream server error: HTTP " + response.statusCode()));
            } else {
                circuitBreaker.onSuccess(durationNanos, TimeUnit.NANOSECONDS);
            }
            return response;
        } catch (Exception e) {
            long durationNanos = System.nanoTime() - startNanos;
            circuitBreaker.onError(durationNanos, TimeUnit.NANOSECONDS, e);
            throw e;
        }
    }

    private boolean isServerError(int statusCode) {
        return statusCode >= 500 && statusCode < 600;
    }
}
