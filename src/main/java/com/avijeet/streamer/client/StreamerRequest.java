package com.avijeet.streamer.client;

import java.util.Map;

public record StreamerRequest(
        String method,
        String url,
        Map<String, String> headers,
        byte[] body,
        boolean idempotent // false = POST-like, skip retry
) {}
