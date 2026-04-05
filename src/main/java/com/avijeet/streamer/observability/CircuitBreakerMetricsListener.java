package com.avijeet.streamer.observability;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class CircuitBreakerMetricsListener {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerMetricsListener.class);

    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final MeterRegistry meterRegistry;

    public CircuitBreakerMetricsListener(CircuitBreakerRegistry circuitBreakerRegistry,
                                         MeterRegistry meterRegistry) {
        this.circuitBreakerRegistry = circuitBreakerRegistry;
        this.meterRegistry = meterRegistry;
    }

    @PostConstruct
    public void registerAll() {
        circuitBreakerRegistry.getAllCircuitBreakers().forEach(this::attach);
        circuitBreakerRegistry.getEventPublisher()
                .onEntryAdded(event -> attach(event.getAddedEntry()));
    }

    private void attach(CircuitBreaker cb) {
        Gauge.builder("streamer.circuit.state", cb, this::stateOrdinal)
                .tag("name", cb.getName())
                .description("0=CLOSED 1=HALF_OPEN 2=OPEN 3=DISABLED")
                .register(meterRegistry);

        cb.getEventPublisher()
                .onStateTransition(event -> {
                    String from = event.getStateTransition().getFromState().name();
                    String to   = event.getStateTransition().getToState().name();

                    log.warn("CircuitBreaker '{}' transitioned {} → {}", cb.getName(), from, to);

                    meterRegistry.counter("streamer.circuit.state.transition",
                            "name", cb.getName(), "from", from, "to", to).increment();
                })
                .onSuccess(event ->
                        meterRegistry.counter("streamer.circuit.call.success",
                                "name", cb.getName()).increment())
                .onError(event ->
                        meterRegistry.counter("streamer.circuit.call.error",
                                "name", cb.getName()).increment())
                .onCallNotPermitted(event ->
                        meterRegistry.counter("streamer.circuit.call.rejected",
                                "name", cb.getName()).increment());
    }

    private double stateOrdinal(CircuitBreaker cb) {
        return switch (cb.getState()) {
            case CLOSED    -> 0.0;
            case HALF_OPEN -> 1.0;
            case OPEN      -> 2.0;
            default        -> 3.0;
        };
    }
}
