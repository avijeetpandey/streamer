# Streamer

A resilience library for outbound HTTP calls in Java microservices. Built around an ordered interceptor pipeline that handles circuit breaking, adaptive retries, rate limiting, graceful degradation, and Micrometer telemetry in a single composable stack.

Designed for streaming platforms where downstream failures should degrade gracefully rather than cascade.

---

## Pipeline

Every request flows through these layers in order:

```
MetricsInterceptor
  → FallbackInterceptor
    → RateLimiterInterceptor
      → CircuitBreakerInterceptor
        → RetryInterceptor
          → HttpExecutor  (Apache HC5 connection pool)
```

- **Metrics** wrap everything including fallbacks, so you always get latency data.
- **Fallback** catches resilience exceptions from inner layers and returns a safe-default response.
- **Rate Limiter** is outside the circuit breaker so it applies during HALF-OPEN recovery probes too.
- **Circuit Breaker** sees the final outcome after all retries — transient blips don't trip it.
- **Retry** only fires for idempotent operations and 5xx errors; POST without `idempotent=true` bypasses it.

---

## Requirements

- Java 21
- Spring Boot 4.x
- Gradle 9.x

---

## Getting started

### Build

```bash
./gradlew build
```

### Run

```bash
./gradlew bootRun
```

### Test

```bash
./gradlew test
```

---

## Usage

Inject `StreamerClient` and call one of the convenience methods:

```java
@Service
public class ManifestService {

    private final StreamerClient http;

    public ManifestService(StreamerClient http) {
        this.http = http;
    }

    public String fetchManifest(String streamId, String traceId) {
        StreamerResponse resp = http.get(
            "https://cdn.example.com/manifests/" + streamId,
            Map.of("X-Trace-Id", traceId)
        );

        if (resp.fromFallback()) {
            // downstream was unavailable — resp contains a cached/degraded payload
            log.warn("Serving degraded manifest for stream {}", streamId);
        }

        return new String(resp.body());
    }
}
```

For full control, build a `StreamerRequest` directly:

```java
StreamerRequest req = new StreamerRequest(
    "POST",
    "https://drm.example.com/licenses",
    Map.of("X-Trace-Id", traceId, "Content-Type", "application/json"),
    requestBody,
    false   // not idempotent — won't be retried on 5xx
);

StreamerResponse resp = http.execute(req);
```

---

## Configuration

All resilience parameters live in `application.properties` (or `application.yml`). The defaults below are production-oriented for a streaming backend:

```properties
# Circuit Breaker — trips at 50% errors over a 20-call sliding window
resilience4j.circuitbreaker.instances.streamer.sliding-window-size=20
resilience4j.circuitbreaker.instances.streamer.sliding-window-type=COUNT_BASED
resilience4j.circuitbreaker.instances.streamer.failure-rate-threshold=50
resilience4j.circuitbreaker.instances.streamer.wait-duration-in-open-state=30s
resilience4j.circuitbreaker.instances.streamer.permitted-number-of-calls-in-half-open-state=5
resilience4j.circuitbreaker.instances.streamer.automatic-transition-from-open-to-half-open-enabled=true

# Rate Limiter — 100 req/s; waits up to 25ms for a permit
resilience4j.ratelimiter.instances.streamer.limit-for-period=100
resilience4j.ratelimiter.instances.streamer.limit-refresh-period=1s
resilience4j.ratelimiter.instances.streamer.timeout-duration=25ms
```

Connection and timeout budgets are hardcoded in `ConnectionPoolConfig`:

| Setting | Value | Reason |
|---|---|---|
| Max total connections | 500 | Handles bursty fan-out |
| Max per route | 100 | Prevents single origin monopolising the pool |
| Connect timeout | 50ms | Fail fast on DNS / TCP issues |
| Response timeout | 500ms | Prevents slow-reader resource exhaustion |
| Pool request timeout | 100ms | Sheds load under saturation |
| Idle eviction | 2 min | Reclaims stale sockets |

---

## Fallback / Graceful Degradation

When the circuit breaker is OPEN, the rate limit is exceeded, or retries are exhausted, `FallbackInterceptor` intercepts the exception and returns a synthetic 200 response:

```json
{
  "status": "degraded",
  "source": "streamer-fallback",
  "manifest": { "cached": true, "url": null },
  "drm": { "type": "restricted", "duration_hours": 24, "offline": true }
}
```

The response carries `X-Streamer-Fallback: true` so callers can adjust their behaviour. Check `StreamerResponse.fromFallback()` to distinguish real from synthetic responses.

---

## Observability

### Metrics (Micrometer → Prometheus / Graphite / …)

| Metric | Type | Tags | Description |
|---|---|---|---|
| `streamer.request.latency` | Timer | `method`, `status`, `outcome` | p50/p95/p99 per method and status |
| `streamer.request.total` | Counter | `method`, `status` | Total calls |
| `streamer.fallback.total` | Counter | `method` | Degraded responses served |
| `streamer.circuit.state` | Gauge | `name` | 0=CLOSED 1=HALF_OPEN 2=OPEN |
| `streamer.circuit.state.transition` | Counter | `name`, `from`, `to` | Breaker transitions |
| `streamer.circuit.call.success` | Counter | `name` | Successful calls through breaker |
| `streamer.circuit.call.error` | Counter | `name` | Failed calls through breaker |
| `streamer.circuit.call.rejected` | Counter | `name` | Calls rejected (breaker OPEN) |

Metrics are scraped via Spring Boot Actuator at `/actuator/metrics`. To expose them to Prometheus, add `io.micrometer:micrometer-registry-prometheus` to your dependencies.

### Tracing

Every warning and error log includes `trace_id`, resolved from:
1. `traceparent` header (W3C format)
2. `X-Trace-Id` header (custom / legacy)

Pass the active trace ID in the request headers and all pipeline failures will correlate across your log aggregator.

### Actuator endpoints

```
GET /actuator/health          — includes circuit breaker health
GET /actuator/circuitbreakers — state of all registered breakers
GET /actuator/metrics         — all Micrometer metrics
```

---

## Retry policy

| Condition | Retried? |
|---|---|
| Idempotent flag = true | Yes |
| GET / HEAD / PUT / DELETE | Yes |
| POST without idempotent flag | No |
| 5xx response | Yes (up to 3 attempts) |
| 4xx response | No |
| Transport exception | Yes (if eligible) |

Delays use **full jitter** exponential backoff: `sleep = random(0, min(2000ms, 100ms × 2ⁿ))`. This distributes retries across the entire backoff window instead of creating synchronised retry spikes.

---

## Project structure

```
src/main/java/com/avijeet/streamer/
├── client/
│   ├── StreamerClient.java       # public entry point
│   ├── StreamerRequest.java      # request value object
│   ├── StreamerResponse.java     # response value object
│   └── StreamerException.java    # unchecked pipeline failure
├── config/
│   └── StreamerConfiguration.java # assembles the pipeline
├── http/
│   ├── ConnectionPoolConfig.java  # Apache HC5 pool + timeouts
│   └── HttpExecutor.java          # terminal HTTP handler
├── interceptor/
│   ├── RequestInterceptor.java   # pipeline unit interface
│   ├── InterceptorChain.java     # chain runner
│   └── StreamerPipeline.java     # ordered list of interceptors
├── observability/
│   ├── MetricsInterceptor.java             # latency + counters
│   └── CircuitBreakerMetricsListener.java  # CB gauges + transitions
├── resilience/
│   ├── CircuitBreakerInterceptor.java
│   ├── FallbackInterceptor.java
│   ├── RateLimiterInterceptor.java
│   ├── RetryInterceptor.java
│   └── RetriesExhaustedException.java
└── util/
    └── TraceContext.java  # resolves trace ID from request headers
```
