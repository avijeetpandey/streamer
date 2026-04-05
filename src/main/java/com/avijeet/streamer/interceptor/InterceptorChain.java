package com.avijeet.streamer.interceptor;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;

import java.util.List;

// Safe to call multiple times (RetryInterceptor calls it per attempt).
public final class InterceptorChain {

    private final List<RequestInterceptor> interceptors;
    private final int index;

    public InterceptorChain(List<RequestInterceptor> interceptors) {
        this(interceptors, 0);
    }

    private InterceptorChain(List<RequestInterceptor> interceptors, int index) {
        this.interceptors = interceptors;
        this.index = index;
    }

    public StreamerResponse proceed(StreamerRequest request) throws Exception {
        if (index >= interceptors.size()) {
            throw new IllegalStateException("No terminal handler registered in the pipeline.");
        }
        RequestInterceptor current = interceptors.get(index);
        InterceptorChain next = new InterceptorChain(interceptors, index + 1);
        return current.intercept(request, next);
    }
}
