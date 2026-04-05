package com.avijeet.streamer.interceptor;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;

@FunctionalInterface
public interface RequestInterceptor {

    StreamerResponse intercept(StreamerRequest request, InterceptorChain chain) throws Exception;
}
