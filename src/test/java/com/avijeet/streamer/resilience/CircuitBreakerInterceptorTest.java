package com.avijeet.streamer.resilience;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import com.avijeet.streamer.interceptor.InterceptorChain;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CircuitBreakerInterceptorTest {

    @Mock
    private InterceptorChain chain;

    private CircuitBreakerInterceptor interceptor;
    private CircuitBreaker circuitBreaker;

    @BeforeEach
    void setUp() {
        // Low threshold so tests can trip the breaker quickly.
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(4)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build();

        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(config);
        circuitBreaker = registry.circuitBreaker("streamer");
        interceptor = new CircuitBreakerInterceptor(registry);
    }

    private StreamerRequest request() {
        return new StreamerRequest("GET", "http://svc/api", Map.of(), null, true);
    }

    private StreamerResponse response(int status) {
        return new StreamerResponse(status, Map.of(), new byte[0], false);
    }

    @Test
    void recordsSuccessFor2xx() throws Exception {
        when(chain.proceed(any())).thenReturn(response(200));

        interceptor.intercept(request(), chain);

        assertThat(circuitBreaker.getMetrics().getNumberOfSuccessfulCalls()).isEqualTo(1);
    }

    @Test
    void records5xxAsError() throws Exception {
        when(chain.proceed(any())).thenReturn(response(503));

        interceptor.intercept(request(), chain);

        assertThat(circuitBreaker.getMetrics().getNumberOfFailedCalls()).isEqualTo(1);
    }

    @Test
    void recordsExceptionAsError() throws Exception {
        when(chain.proceed(any())).thenThrow(new RuntimeException("timeout"));

        assertThatThrownBy(() -> interceptor.intercept(request(), chain))
                .isInstanceOf(RuntimeException.class);

        assertThat(circuitBreaker.getMetrics().getNumberOfFailedCalls()).isEqualTo(1);
    }

    @Test
    void failsFastWhenBreakerIsOpen() throws Exception {
        // Force the breaker open by recording failures above the threshold.
        circuitBreaker.transitionToOpenState();

        assertThatThrownBy(() -> interceptor.intercept(request(), chain))
                .isInstanceOf(CallNotPermittedException.class);

        // chain.proceed should never be called when the breaker is open.
        verify(chain, never()).proceed(any());
    }

    @Test
    void tripsAfterConsecutiveFailures() throws Exception {
        when(chain.proceed(any())).thenReturn(response(500));

        // 4 calls: 100% failure rate on a window of 4 → breaker trips.
        for (int i = 0; i < 4; i++) {
            interceptor.intercept(request(), chain);
        }

        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
    }
}
