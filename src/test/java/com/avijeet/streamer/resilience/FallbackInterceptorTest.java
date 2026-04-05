package com.avijeet.streamer.resilience;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import com.avijeet.streamer.interceptor.InterceptorChain;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FallbackInterceptorTest {

    @Mock
    InterceptorChain chain;

    FallbackInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new FallbackInterceptor();
    }

    private StreamerRequest request() {
        return new StreamerRequest("GET", "http://svc/api",
                Map.of("X-Trace-Id", "trace-123"), null, true);
    }

    @Test
    void passesResponseThroughWhenNoException() throws Exception {
        StreamerResponse upstream = new StreamerResponse(200, Map.of(), "body".getBytes(), false);
        when(chain.proceed(any())).thenReturn(upstream);

        StreamerResponse result = interceptor.intercept(request(), chain);

        assertThat(result).isSameAs(upstream);
        assertThat(result.fromFallback()).isFalse();
    }

    @Test
    void returnsSafeDefaultOnOpenCircuitBreaker() throws Exception {
        CircuitBreaker cb = CircuitBreakerRegistry.ofDefaults().circuitBreaker("test");
        when(chain.proceed(any()))
                .thenThrow(CallNotPermittedException.createCallNotPermittedException(cb));

        StreamerResponse result = interceptor.intercept(request(), chain);

        assertFallback(result);
    }

    @Test
    void returnsSafeDefaultOnRateLimitExceeded() throws Exception {
        RateLimiterConfig cfg = RateLimiterConfig.custom()
                .limitForPeriod(1)
                .limitRefreshPeriod(Duration.ofSeconds(60))
                .timeoutDuration(Duration.ZERO)
                .build();
        RateLimiter rl = RateLimiterRegistry.of(cfg).rateLimiter("test");
        when(chain.proceed(any()))
                .thenThrow(RequestNotPermitted.createRequestNotPermitted(rl));

        StreamerResponse result = interceptor.intercept(request(), chain);

        assertFallback(result);
    }

    @Test
    void returnsSafeDefaultOnRetriesExhausted() throws Exception {
        when(chain.proceed(any()))
                .thenThrow(new RetriesExhaustedException("http://svc/api"));

        StreamerResponse result = interceptor.intercept(request(), chain);

        assertFallback(result);
    }

    @Test
    void propagatesUnexpectedExceptions() throws Exception {
        when(chain.proceed(any())).thenThrow(new IllegalStateException("unexpected"));

        assertThatThrownBy(() -> interceptor.intercept(request(), chain))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void fallbackBodyContainsDrmInfo() throws Exception {
        CircuitBreaker cb = CircuitBreakerRegistry.ofDefaults().circuitBreaker("test2");
        when(chain.proceed(any()))
                .thenThrow(CallNotPermittedException.createCallNotPermittedException(cb));

        StreamerResponse result = interceptor.intercept(request(), chain);

        String body = new String(result.body());
        assertThat(body).contains("\"duration_hours\": 24");
        assertThat(body).contains("\"cached\": true");
    }

    private void assertFallback(StreamerResponse resp) {
        assertThat(resp.fromFallback()).isTrue();
        assertThat(resp.statusCode()).isEqualTo(200);
        assertThat(resp.headers()).containsEntry("X-Streamer-Fallback", "true");
    }
}
