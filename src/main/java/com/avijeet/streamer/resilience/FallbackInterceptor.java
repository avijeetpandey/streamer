package com.avijeet.streamer.resilience;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import com.avijeet.streamer.interceptor.InterceptorChain;
import com.avijeet.streamer.interceptor.RequestInterceptor;
import com.avijeet.streamer.util.TraceContext;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

// Returns a safe-default response instead of propagating resilience exceptions.
// Keeps the user experience intact when downstream is unavailable.
@Component
public class FallbackInterceptor implements RequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(FallbackInterceptor.class);

    @Override
    public StreamerResponse intercept(StreamerRequest request, InterceptorChain chain) throws Exception {
        try {
            return chain.proceed(request);
        } catch (CallNotPermittedException e) {
            log.error("Circuit breaker OPEN — serving safe default. url={} trace_id={}",
                    request.url(), TraceContext.traceId(request));
            return buildSafeDefault();
        } catch (RequestNotPermitted e) {
            log.error("Rate limit exceeded — serving safe default. url={} trace_id={}",
                    request.url(), TraceContext.traceId(request));
            return buildSafeDefault();
        } catch (RetriesExhaustedException e) {
            log.error("Retries exhausted — serving safe default. url={} trace_id={} cause={}",
                    request.url(), TraceContext.traceId(request), e.getMessage());
            return buildSafeDefault();
        }
    }

    private StreamerResponse buildSafeDefault() {
        byte[] payload = """
                {
                  "status": "degraded",
                  "source": "streamer-fallback",
                  "manifest": { "cached": true, "url": null },
                  "drm": { "type": "restricted", "duration_hours": 24, "offline": true }
                }
                """.stripIndent().getBytes();

        return new StreamerResponse(
                200,
                Map.of(
                        "Content-Type",        "application/json",
                        "X-Streamer-Fallback",  "true",
                        "Cache-Control",        "no-store"
                ),
                payload,
                true
        );
    }
}
