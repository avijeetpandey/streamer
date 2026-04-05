package com.avijeet.streamer.config;

import com.avijeet.streamer.http.HttpExecutor;
import com.avijeet.streamer.interceptor.RequestInterceptor;
import com.avijeet.streamer.interceptor.StreamerPipeline;
import com.avijeet.streamer.observability.MetricsInterceptor;
import com.avijeet.streamer.resilience.CircuitBreakerInterceptor;
import com.avijeet.streamer.resilience.FallbackInterceptor;
import com.avijeet.streamer.resilience.RateLimiterInterceptor;
import com.avijeet.streamer.resilience.RetryInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

// Pipeline order: Metrics → Fallback → RateLimiter → CircuitBreaker → Retry → HTTP
@Configuration
public class StreamerConfiguration {

    @Bean
    public StreamerPipeline streamerPipeline(
            MetricsInterceptor        metricsInterceptor,
            FallbackInterceptor       fallbackInterceptor,
            RateLimiterInterceptor    rateLimiterInterceptor,
            CircuitBreakerInterceptor circuitBreakerInterceptor,
            RetryInterceptor          retryInterceptor,
            HttpExecutor              httpExecutor) {

        List<RequestInterceptor> interceptors = List.of(
                metricsInterceptor,
                fallbackInterceptor,
                rateLimiterInterceptor,
                circuitBreakerInterceptor,
                retryInterceptor,
                (req, chain) -> httpExecutor.execute(req)
        );

        return new StreamerPipeline(interceptors);
    }
}
