package com.krikbuzz.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.match.BallDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;

@Component
@ConditionalOnProperty(name = "broadcaster.type", havingValue = "redis")
public class RedisBroadcaster implements Broadcaster, MessageListener {

    private static final Logger log = LoggerFactory.getLogger(RedisBroadcaster.class);
    static final String CHANNEL_PREFIX = "krikbuzz:match:";

    private final StringRedisTemplate redisTemplate;
    private final WebSocketSessionHub hub;
    private final ObjectMapper objectMapper;

    public RedisBroadcaster(StringRedisTemplate redisTemplate,
                            WebSocketSessionHub hub,
                            ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.hub = hub;
        this.objectMapper = objectMapper;
    }

    @Override
    public void broadcastBall(String matchId, BallDto ball) {
        publish(matchId, "ball", ball.seq(), ball);
    }

    @Override
    public void broadcastEvent(String matchId, Object payload) {
        publish(matchId, "event", 0, payload);
    }

    @Override
    public boolean hasSubscribers(String matchId) {
        return hub.hasSubscribers(matchId);
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            String raw = new String(message.getBody(), StandardCharsets.UTF_8);
            Envelope env = objectMapper.readValue(raw, Envelope.class);
            if ("ball".equals(env.kind())) {
                hub.dispatchBallJson(env.matchId(), env.seq(), env.payloadJson());
            } else {
                hub.dispatchEventJson(env.matchId(), env.payloadJson());
            }
        } catch (Exception e) {
            log.warn("Failed to process Redis broadcast message: {}", e.getMessage());
        }
    }

    private void publish(String matchId, String kind, int seq, Object payload) {
        try {
            String payloadJson = objectMapper.writeValueAsString(payload);
            String envelope = objectMapper.writeValueAsString(new Envelope(kind, matchId, seq, payloadJson));
            redisTemplate.convertAndSend(CHANNEL_PREFIX + matchId, envelope);
        } catch (Exception e) {
            log.error("Failed to publish Redis broadcast: {}", e.getMessage());
        }
    }

    public record Envelope(String kind, String matchId, int seq, String payloadJson) {
    }
}
