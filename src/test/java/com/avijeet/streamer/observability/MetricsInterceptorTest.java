package com.avijeet.streamer.observability;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import com.avijeet.streamer.interceptor.InterceptorChain;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MetricsInterceptorTest {

    @Mock
    InterceptorChain chain;

    MeterRegistry registry;
    MetricsInterceptor interceptor;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        interceptor = new MetricsInterceptor(registry);
    }

    private StreamerRequest request(String method) {
        return new StreamerRequest(method, "http://svc/api/123",
                Map.of("X-Trace-Id", "t-1"), null, true);
    }

    private StreamerResponse response(int status, boolean fallback) {
        return new StreamerResponse(status, Map.of(), new byte[0], fallback);
    }

    @Test
    void recordsLatencyTimerOnSuccess() throws Exception {
        when(chain.proceed(any())).thenReturn(response(200, false));

        interceptor.intercept(request("GET"), chain);

        Timer timer = registry.find("streamer.request.latency")
                .tag("method", "GET").tag("status", "200").tag("outcome", "success")
                .timer();

        assertThat(timer).isNotNull();
        assertThat(timer.count()).isEqualTo(1);
    }

    @Test
    void recordsTotalCounterOnSuccess() throws Exception {
        when(chain.proceed(any())).thenReturn(response(201, false));

        interceptor.intercept(request("POST"), chain);

        Counter counter = registry.find("streamer.request.total")
                .tag("method", "POST").tag("status", "201")
                .counter();

        assertThat(counter).isNotNull();
        assertThat(counter.count()).isEqualTo(1.0);
    }

    @Test
    void incrementsFallbackCounterWhenFallbackServed() throws Exception {
        when(chain.proceed(any())).thenReturn(response(200, true));

        interceptor.intercept(request("GET"), chain);

        Counter counter = registry.find("streamer.fallback.total")
                .tag("method", "GET")
                .counter();

        assertThat(counter).isNotNull();
        assertThat(counter.count()).isEqualTo(1.0);
    }

    @Test
    void doesNotIncrementFallbackCounterForNormalResponse() throws Exception {
        when(chain.proceed(any())).thenReturn(response(200, false));

        interceptor.intercept(request("GET"), chain);

        Counter counter = registry.find("streamer.fallback.total")
                .tag("method", "GET")
                .counter();

        // counter should be absent or zero
        assertThat(counter == null || counter.count() == 0.0).isTrue();
    }

    @Test
    void recordsErrorMetricsWhenExceptionThrown() throws Exception {
        when(chain.proceed(any())).thenThrow(new RuntimeException("boom"));

        assertThatThrownBy(() -> interceptor.intercept(request("GET"), chain))
                .isInstanceOf(RuntimeException.class);

        Timer timer = registry.find("streamer.request.latency")
                .tag("outcome", "failure")
                .timer();

        assertThat(timer).isNotNull();
        assertThat(timer.count()).isEqualTo(1);
    }

    @Test
    void sanitizesUrlInLogs() throws Exception {
        // Smoke test: UUID in URL shouldn't cause exceptions or high-cardinality issues.
        StreamerRequest uuidRequest = new StreamerRequest(
                "GET",
                "http://svc/manifests/550e8400-e29b-41d4-a716-446655440000",
                Map.of(), null, true);

        when(chain.proceed(any())).thenReturn(response(200, false));

        // should not throw
        interceptor.intercept(uuidRequest, chain);
    }
}
