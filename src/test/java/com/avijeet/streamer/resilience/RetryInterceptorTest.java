package com.avijeet.streamer.resilience;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import com.avijeet.streamer.interceptor.InterceptorChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RetryInterceptorTest {

    @Mock
    private InterceptorChain chain;

    private RetryInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new RetryInterceptor();
    }

    private StreamerRequest getRequest() {
        return new StreamerRequest("GET", "http://svc/api", Map.of(), null, true);
    }

    private StreamerRequest postRequest() {
        return new StreamerRequest("POST", "http://svc/api", Map.of(), new byte[0], false);
    }

    private StreamerResponse response(int status) {
        return new StreamerResponse(status, Map.of(), new byte[0], false);
    }

    @Test
    void returnsImmediatelyOn200() throws Exception {
        when(chain.proceed(any())).thenReturn(response(200));

        StreamerResponse resp = interceptor.intercept(getRequest(), chain);

        assertThat(resp.statusCode()).isEqualTo(200);
        verify(chain, times(1)).proceed(any());
    }

    @Test
    void retriesOn503AndEventuallySucceeds() throws Exception {
        when(chain.proceed(any()))
                .thenReturn(response(503))
                .thenReturn(response(200));

        StreamerResponse resp = interceptor.intercept(getRequest(), chain);

        assertThat(resp.statusCode()).isEqualTo(200);
        verify(chain, times(2)).proceed(any());
    }

    @Test
    void throwsRetriesExhaustedAfterMaxAttempts() throws Exception {
        when(chain.proceed(any())).thenReturn(response(502));

        assertThatThrownBy(() -> interceptor.intercept(getRequest(), chain))
                .isInstanceOf(RetriesExhaustedException.class);

        verify(chain, times(3)).proceed(any());
    }

    @Test
    void doesNotRetryNonIdempotentPost() throws Exception {
        when(chain.proceed(any())).thenReturn(response(503));

        StreamerResponse resp = interceptor.intercept(postRequest(), chain);

        // non-idempotent POST returns the error response directly, no retries
        assertThat(resp.statusCode()).isEqualTo(503);
        verify(chain, times(1)).proceed(any());
    }

    @Test
    void doesNotRetryOn4xx() throws Exception {
        when(chain.proceed(any())).thenReturn(response(404));

        StreamerResponse resp = interceptor.intercept(getRequest(), chain);

        assertThat(resp.statusCode()).isEqualTo(404);
        verify(chain, times(1)).proceed(any());
    }

    @Test
    void wrapsExceptionInRetriesExhaustedAfterAllAttemptsFail() throws Exception {
        RuntimeException cause = new RuntimeException("connection refused");
        when(chain.proceed(any())).thenThrow(cause);

        assertThatThrownBy(() -> interceptor.intercept(getRequest(), chain))
                .isInstanceOf(RetriesExhaustedException.class)
                .hasCause(cause);
    }

    @Test
    void idempotentFlagOverridesMethodCheck() throws Exception {
        // POST marked as idempotent should still be retried
        StreamerRequest idempotentPost = new StreamerRequest("POST", "http://svc/api", Map.of(), null, true);

        AtomicInteger calls = new AtomicInteger();
        when(chain.proceed(any())).thenAnswer(inv -> {
            if (calls.incrementAndGet() < 3) return response(503);
            return response(200);
        });

        StreamerResponse resp = interceptor.intercept(idempotentPost, chain);

        assertThat(resp.statusCode()).isEqualTo(200);
        assertThat(calls.get()).isEqualTo(3);
    }
}
