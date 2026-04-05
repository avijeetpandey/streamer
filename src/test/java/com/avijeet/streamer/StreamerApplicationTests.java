package com.avijeet.streamer;

import com.avijeet.streamer.client.StreamerClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class StreamerApplicationTests {

    @Autowired
    StreamerClient streamerClient;

    @Test
    void contextLoads() {
        assertThat(streamerClient).isNotNull();
    }
}
