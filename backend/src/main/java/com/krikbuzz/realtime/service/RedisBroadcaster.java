package com.krikbuzz.realtime.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.common.config.AppProperties.RealtimeProperties;
import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.match.dto.BallDto;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Redis Pub/Sub broadcaster with cluster-aware active subscriber presence across replicas. */
@Component
@ConditionalOnProperty(name = "broadcaster.type", havingValue = "redis")
public class RedisBroadcaster implements Broadcaster, MessageListener {

    private static final Logger log = LoggerFactory.getLogger(RedisBroadcaster.class);
    public static final String CHANNEL_PREFIX = "krikbuzz:match:";
    private static final String SUBSCRIBER_KEY_PREFIX = "krikbuzz:subs:";
    private static final long DEFAULT_SUBSCRIBER_TTL_SECONDS = 45L;

    private final StringRedisTemplate redisTemplate;
    private final WebSocketSessionHub hub;
    private final ObjectMapper objectMapper;
    private final String instanceId = UUID.randomUUID().toString();
    private final long subscriberTtlSeconds;

    @Autowired
    public RedisBroadcaster(
            StringRedisTemplate redisTemplate,
            WebSocketSessionHub hub,
            ObjectMapper objectMapper,
            RealtimeProperties realtimeProperties) {
        this.redisTemplate = redisTemplate;
        this.hub = hub;
        this.objectMapper = objectMapper;
        this.subscriberTtlSeconds = realtimeProperties != null && realtimeProperties.subscriberTtlSeconds() > 0
                ? realtimeProperties.subscriberTtlSeconds()
                : DEFAULT_SUBSCRIBER_TTL_SECONDS;
    }

    public RedisBroadcaster(StringRedisTemplate redisTemplate, WebSocketSessionHub hub, ObjectMapper objectMapper) {
        this(redisTemplate, hub, objectMapper, null);
    }

    @Override
    public void broadcastBall(String matchId, BallDto ball) {
        publish(matchId, CricketConstants.BROADCAST_TYPE_BALL, ball.seq(), ball);
    }

    @Override
    public void broadcastEvent(String matchId, Object payload) {
        publish(matchId, "event", 0, payload);
    }

    @Override
    public boolean hasSubscribers(String matchId) {
        if (hub.hasSubscribers(matchId)) {
            return true;
        }
        try {
            ScanOptions opts = ScanOptions.scanOptions()
                    .match(SUBSCRIBER_KEY_PREFIX + matchId + ":*")
                    .count(10)
                    .build();
            try (Cursor<String> cursor = redisTemplate.scan(opts)) {
                return cursor.hasNext();
            }
        } catch (Exception e) {
            log.debug("Failed to scan Redis subscribers for match {}: {}", matchId, e.getMessage());
            return false;
        }
    }

    @Override
    public void syncMatchSubscribers(String matchId, boolean hasLocalSubscribers) {
        String key = SUBSCRIBER_KEY_PREFIX + matchId + ":" + instanceId;
        try {
            if (hasLocalSubscribers) {
                redisTemplate.opsForValue().set(key, "1", Duration.ofSeconds(subscriberTtlSeconds));
            } else {
                redisTemplate.delete(key);
            }
        } catch (Exception e) {
            log.debug("Failed to sync Redis subscriber presence for match {}: {}", matchId, e.getMessage());
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            String raw = new String(message.getBody(), StandardCharsets.UTF_8);
            Envelope env = objectMapper.readValue(raw, Envelope.class);
            if (CricketConstants.BROADCAST_TYPE_BALL.equals(env.kind())) {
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
