package com.avijeet.streamer.client;

/**
 * Wraps any unrecoverable failure that escapes the interceptor pipeline
 * so callers receive a single, typed exception rather than raw checked exceptions.
 */
public class StreamerException extends RuntimeException {

    public StreamerException(String message, Throwable cause) {
        super(message, cause);
    }
}
