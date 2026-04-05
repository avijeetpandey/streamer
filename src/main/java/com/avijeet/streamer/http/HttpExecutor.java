package com.avijeet.streamer.http;

import com.avijeet.streamer.client.StreamerRequest;
import com.avijeet.streamer.client.StreamerResponse;
import org.apache.hc.client5.http.classic.methods.HttpDelete;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpHead;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpPut;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class HttpExecutor {

    private final CloseableHttpClient httpClient;

    public HttpExecutor(CloseableHttpClient httpClient) {
        this.httpClient = httpClient;
    }

    public StreamerResponse execute(StreamerRequest request) throws Exception {
        ClassicHttpRequest httpRequest = buildRequest(request);

        if (request.headers() != null) {
            request.headers().forEach(httpRequest::addHeader);
        }

        return httpClient.execute(httpRequest, response -> {
            byte[] body = response.getEntity() != null
                    ? EntityUtils.toByteArray(response.getEntity())
                    : new byte[0];

            Map<String, String> headers = new HashMap<>();
            for (var header : response.getHeaders()) {
                headers.put(header.getName(), header.getValue());
            }

            return new StreamerResponse(response.getCode(), headers, body, false);
        });
    }

    private ClassicHttpRequest buildRequest(StreamerRequest request) {
        return switch (request.method().toUpperCase()) {
            case "GET"    -> new HttpGet(request.url());
            case "HEAD"   -> new HttpHead(request.url());
            case "DELETE" -> new HttpDelete(request.url());
            case "POST"   -> {
                HttpPost post = new HttpPost(request.url());
                if (request.body() != null) {
                    post.setEntity(new ByteArrayEntity(request.body(), ContentType.APPLICATION_JSON));
                }
                yield post;
            }
            case "PUT"    -> {
                HttpPut put = new HttpPut(request.url());
                if (request.body() != null) {
                    put.setEntity(new ByteArrayEntity(request.body(), ContentType.APPLICATION_JSON));
                }
                yield put;
            }
            default -> throw new IllegalArgumentException("Unsupported HTTP method: " + request.method());
        };
    }
}
