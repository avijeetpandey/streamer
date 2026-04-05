package com.avijeet.streamer.client;

import java.util.Map;

public record StreamerResponse(
        int statusCode,
        Map<String, String> headers,
        byte[] body,
        boolean fromFallback // true when served by FallbackInterceptor
) {}
