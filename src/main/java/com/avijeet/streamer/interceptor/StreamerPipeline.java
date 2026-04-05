package com.avijeet.streamer.interceptor;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;

import java.util.List;

public class StreamerPipeline {

    private final List<RequestInterceptor> interceptors;

    public StreamerPipeline(List<RequestInterceptor> interceptors) {
        this.interceptors = List.copyOf(interceptors);
    }

    public StreamerResponse execute(StreamerRequest request) throws Exception {
        return new InterceptorChain(interceptors).proceed(request);
    }
}
