package com.krikbuzz.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.match.dto.BallDto;
import com.krikbuzz.match.dto.Score;
import com.krikbuzz.realtime.service.RedisBroadcaster;
import com.krikbuzz.realtime.service.WebSocketSessionHub;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.data.redis.core.StringRedisTemplate;

class RedisBroadcasterTest {

    @Test
    void publishesBallToRedisAndDispatchesIncomingPubSubMessageToLocalHub() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        WebSocketSessionHub hub = mock(WebSocketSessionHub.class);
        ObjectMapper mapper = new ObjectMapper();
        RedisBroadcaster broadcaster = new RedisBroadcaster(redis, hub, mapper);

        BallDto ball = new BallDto(
                "ball", 42, "demo", 1, 7, 3, "Aarav", "Bhavik", "Zahir",
                4, 0, null, null, null, null,
                Score.of(61, 2, 39, null)
        );

        broadcaster.broadcastBall("demo", ball);

        ArgumentCaptor<String> envelopeCaptor = ArgumentCaptor.forClass(String.class);
        verify(redis).convertAndSend(eq("krikbuzz:match:demo"), envelopeCaptor.capture());

        String envelope = envelopeCaptor.getValue();
        assertThat(envelope).contains("\"kind\":\"ball\"").contains("\"seq\":42");

        // Simulate second instance receiving the Redis message
        broadcaster.onMessage(
                new DefaultMessage("krikbuzz:match:demo".getBytes(StandardCharsets.UTF_8),
                        envelope.getBytes(StandardCharsets.UTF_8)),
                null);

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(hub).dispatchBallJson(eq("demo"), eq(42), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue()).contains("\"seq\":42");
    }
}
