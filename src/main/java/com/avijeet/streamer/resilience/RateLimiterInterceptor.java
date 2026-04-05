package com.avijeet.streamer.resilience;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import com.avijeet.streamer.interceptor.InterceptorChain;
import com.avijeet.streamer.interceptor.RequestInterceptor;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class RateLimiterInterceptor implements RequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterInterceptor.class);
    private static final String RL_NAME = "streamer";

    private final RateLimiter rateLimiter;

    public RateLimiterInterceptor(RateLimiterRegistry registry) {
        this.rateLimiter = registry.rateLimiter(RL_NAME);
    }

    @Override
    public StreamerResponse intercept(StreamerRequest request, InterceptorChain chain) throws Exception {
        if (!rateLimiter.acquirePermission()) {
            log.warn("Rate limit exceeded for url={}", request.url());
            throw RequestNotPermitted.createRequestNotPermitted(rateLimiter);
        }
        return chain.proceed(request);
    }
}
