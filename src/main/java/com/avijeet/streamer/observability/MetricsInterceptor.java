package com.avijeet.streamer.observability;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import com.avijeet.streamer.interceptor.InterceptorChain;
import com.avijeet.streamer.interceptor.RequestInterceptor;
import com.avijeet.streamer.util.TraceContext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
public class MetricsInterceptor implements RequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(MetricsInterceptor.class);

    private static final String METRIC_LATENCY  = "streamer.request.latency";
    private static final String METRIC_TOTAL    = "streamer.request.total";
    private static final String METRIC_FALLBACK = "streamer.fallback.total";

    private final MeterRegistry meterRegistry;

    public MetricsInterceptor(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    public StreamerResponse intercept(StreamerRequest request, InterceptorChain chain) throws Exception {
        String traceId = TraceContext.traceId(request);
        long startNanos = System.nanoTime();

        try {
            StreamerResponse response = chain.proceed(request);
            long durationNanos = System.nanoTime() - startNanos;

            recordLatency(request, String.valueOf(response.statusCode()), "success", durationNanos);
            recordTotal(request, String.valueOf(response.statusCode()));

            if (response.fromFallback()) {
                fallbackCounter(request).increment();
                log.warn("Fallback served. method={} url={} trace_id={}",
                        request.method(), sanitize(request.url()), traceId);
            }

            return response;
        } catch (Exception e) {
            long durationNanos = System.nanoTime() - startNanos;
            recordLatency(request, "error", "failure", durationNanos);
            recordTotal(request, "error");

            log.error("Request failed. method={} url={} error={} trace_id={}",
                    request.method(), sanitize(request.url()),
                    e.getClass().getSimpleName(), traceId, e);
            throw e;
        }
    }

    // ── Metric helpers ────────────────────────────────────────────────────────

    private void recordLatency(StreamerRequest req, String status, String outcome, long nanos) {
        Timer.builder(METRIC_LATENCY)
                .tag("method", req.method())
                .tag("status", status)
                .tag("outcome", outcome)
                .publishPercentiles(0.5, 0.95, 0.99)
                .publishPercentileHistogram()
                .register(meterRegistry)
                .record(nanos, TimeUnit.NANOSECONDS);
    }

    private void recordTotal(StreamerRequest req, String status) {
        Counter.builder(METRIC_TOTAL)
                .tag("method", req.method())
                .tag("status", status)
                .register(meterRegistry)
                .increment();
    }

    private Counter fallbackCounter(StreamerRequest req) {
        return Counter.builder(METRIC_FALLBACK)
                .tag("method", req.method())
                .register(meterRegistry);
    }

    // Strips UUIDs and numeric IDs to avoid high-cardinality metric tags.
    private String sanitize(String url) {
        return url
                .replaceAll("/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}", "/{uuid}")
                .replaceAll("/\\d+", "/{id}")
                .replaceAll("\\?.*$", "");
    }
}
