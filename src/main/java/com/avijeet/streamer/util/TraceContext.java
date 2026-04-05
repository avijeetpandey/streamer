package com.avijeet.streamer.util;

import com.avijeet.streamer.client.StreamerRequest;

public final class TraceContext {

    private TraceContext() {}

    public static String traceId(StreamerRequest request) {
        if (request.headers() == null) return "unknown";
        // prefer W3C traceparent, fall back to X-Trace-Id
        String id = request.headers().get("traceparent");
        if (id != null) return id;
        id = request.headers().get("X-Trace-Id");
        return id != null ? id : "unknown";
    }
}
