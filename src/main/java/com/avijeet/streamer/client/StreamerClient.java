package com.avijeet.streamer.client;

import com.avijeet.streamer.interceptor.StreamerPipeline;
import com.avijeet.streamer.util.TraceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class StreamerClient {

    private static final Logger log = LoggerFactory.getLogger(StreamerClient.class);

    private final StreamerPipeline pipeline;

    public StreamerClient(StreamerPipeline pipeline) {
        this.pipeline = pipeline;
    }

    public StreamerResponse execute(StreamerRequest request) {
        log.debug("Dispatching request. method={} url={} trace_id={}",
                request.method(), request.url(), TraceContext.traceId(request));
        try {
            return pipeline.execute(request);
        } catch (Exception e) {
            log.error("Pipeline execution failed. method={} url={} trace_id={} error={}",
                    request.method(), request.url(), TraceContext.traceId(request), e.getMessage(), e);
            throw new StreamerException("Streamer pipeline failed for " + request.url(), e);
        }
    }

    public StreamerResponse get(String url, Map<String, String> headers) {
        return execute(new StreamerRequest("GET", url, headers, null, true));
    }

    public StreamerResponse post(String url, byte[] body, Map<String, String> headers) {
        return execute(new StreamerRequest("POST", url, headers, body, false));
    }

    public StreamerResponse put(String url, byte[] body, Map<String, String> headers) {
        return execute(new StreamerRequest("PUT", url, headers, body, true));
    }

    public StreamerResponse delete(String url, Map<String, String> headers) {
        return execute(new StreamerRequest("DELETE", url, headers, null, true));
    }
}
