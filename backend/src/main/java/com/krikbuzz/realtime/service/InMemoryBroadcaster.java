package com.krikbuzz.realtime.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.match.dto.BallDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "broadcaster.type", havingValue = "memory", matchIfMissing = true)
public class InMemoryBroadcaster implements Broadcaster {

    private static final Logger log = LoggerFactory.getLogger(InMemoryBroadcaster.class);

    private final WebSocketSessionHub hub;
    private final ObjectMapper objectMapper;

    public InMemoryBroadcaster(WebSocketSessionHub hub, ObjectMapper objectMapper) {
        this.hub = hub;
        this.objectMapper = objectMapper;
    }

    @Override
    public void broadcastBall(String matchId, BallDto ball) {
        String json = serialize(ball);
        if (json != null) {
            hub.dispatchBallJson(matchId, ball.seq(), json);
        }
    }

    @Override
    public void broadcastEvent(String matchId, Object payload) {
        String json = serialize(payload);
        if (json != null) {
            hub.dispatchEventJson(matchId, json);
        }
    }

    @Override
    public boolean hasSubscribers(String matchId) {
        return hub.hasSubscribers(matchId);
    }

    private String serialize(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize WebSocket message: {}", e.getMessage());
            return null;
        }
    }
}
