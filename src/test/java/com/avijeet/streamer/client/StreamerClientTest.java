package com.avijeet.streamer.client;

import com.avijeet.streamer.interceptor.StreamerPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StreamerClientTest {

    @Mock
    StreamerPipeline pipeline;

    StreamerClient client;

    @BeforeEach
    void setUp() {
        client = new StreamerClient(pipeline);
    }

    private StreamerResponse ok() {
        return new StreamerResponse(200, Map.of(), new byte[0], false);
    }

    @Test
    void getBuildsCorrectRequest() throws Exception {
        when(pipeline.execute(any())).thenReturn(ok());
        ArgumentCaptor<StreamerRequest> captor = ArgumentCaptor.forClass(StreamerRequest.class);

        client.get("http://example.com/stream", Map.of("X-Trace-Id", "t1"));

        verify(pipeline).execute(captor.capture());
        StreamerRequest req = captor.getValue();
        assertThat(req.method()).isEqualTo("GET");
        assertThat(req.url()).isEqualTo("http://example.com/stream");
        assertThat(req.idempotent()).isTrue();
        assertThat(req.body()).isNull();
    }

    @Test
    void postBuildsCorrectRequest() throws Exception {
        when(pipeline.execute(any())).thenReturn(ok());
        ArgumentCaptor<StreamerRequest> captor = ArgumentCaptor.forClass(StreamerRequest.class);

        byte[] body = "{\"key\":\"value\"}".getBytes();
        client.post("http://example.com/events", body, Map.of());

        verify(pipeline).execute(captor.capture());
        StreamerRequest req = captor.getValue();
        assertThat(req.method()).isEqualTo("POST");
        assertThat(req.idempotent()).isFalse();
        assertThat(req.body()).isEqualTo(body);
    }

    @Test
    void deleteBuildsIdempotentRequest() throws Exception {
        when(pipeline.execute(any())).thenReturn(ok());
        ArgumentCaptor<StreamerRequest> captor = ArgumentCaptor.forClass(StreamerRequest.class);

        client.delete("http://example.com/resource/42", Map.of());

        verify(pipeline).execute(captor.capture());
        assertThat(captor.getValue().method()).isEqualTo("DELETE");
        assertThat(captor.getValue().idempotent()).isTrue();
    }

    @Test
    void wrapsExceptionFromPipelineAsStreamerException() throws Exception {
        when(pipeline.execute(any())).thenThrow(new RuntimeException("network error"));

        assertThatThrownBy(() -> client.get("http://example.com/stream", Map.of()))
                .isInstanceOf(StreamerException.class)
                .hasMessageContaining("http://example.com/stream");
    }

    @Test
    void returnsResponseAsIs() throws Exception {
        StreamerResponse fallback = new StreamerResponse(200, Map.of("X-Streamer-Fallback", "true"),
                "{}".getBytes(), true);
        when(pipeline.execute(any())).thenReturn(fallback);

        StreamerResponse result = client.get("http://example.com", Map.of());

        assertThat(result.fromFallback()).isTrue();
        assertThat(result.headers()).containsEntry("X-Streamer-Fallback", "true");
    }
}
