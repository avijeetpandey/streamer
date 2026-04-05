package com.avijeet.streamer.interceptor;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InterceptorChainTest {

    private static StreamerRequest request() {
        return new StreamerRequest("GET", "http://example.com", Map.of(), null, true);
    }

    private static StreamerResponse ok() {
        return new StreamerResponse(200, Map.of(), new byte[0], false);
    }

    @Test
    void proceedsThoughAllInterceptors() throws Exception {
        List<String> visited = new ArrayList<>();

        RequestInterceptor a = (req, chain) -> { visited.add("a"); return chain.proceed(req); };
        RequestInterceptor b = (req, chain) -> { visited.add("b"); return chain.proceed(req); };
        RequestInterceptor terminal = (req, chain) -> { visited.add("terminal"); return ok(); };

        new InterceptorChain(List.of(a, b, terminal)).proceed(request());

        assertThat(visited).containsExactly("a", "b", "terminal");
    }

    @Test
    void shortCircuitSkipsRemainingInterceptors() throws Exception {
        List<String> visited = new ArrayList<>();

        RequestInterceptor shortCircuit = (req, chain) -> { visited.add("short"); return ok(); };
        RequestInterceptor shouldNotRun = (req, chain) -> { visited.add("skipped"); return ok(); };

        new InterceptorChain(List.of(shortCircuit, shouldNotRun)).proceed(request());

        assertThat(visited).containsExactly("short");
    }

    @Test
    void emptyChainThrowsIllegalState() {
        InterceptorChain chain = new InterceptorChain(List.of());
        assertThatThrownBy(() -> chain.proceed(request()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void chainPassesModifiedRequestToNext() throws Exception {
        StreamerRequest[] received = new StreamerRequest[1];

        RequestInterceptor rewire = (req, chain) -> {
            StreamerRequest modified = new StreamerRequest("POST", req.url(), req.headers(), null, false);
            return chain.proceed(modified);
        };
        RequestInterceptor terminal = (req, chain) -> { received[0] = req; return ok(); };

        new InterceptorChain(List.of(rewire, terminal)).proceed(request());

        assertThat(received[0].method()).isEqualTo("POST");
    }
}
