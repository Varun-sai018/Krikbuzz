package com.krikbuzz.realtime.service;

import com.krikbuzz.match.dto.BallDto;

/** Fan-out abstraction supporting both single-node in-memory and multi-node Redis delivery. */
public interface Broadcaster {

    void broadcastBall(String matchId, BallDto ball);

    void broadcastEvent(String matchId, Object payload);

    boolean hasSubscribers(String matchId);

    default void syncMatchSubscribers(String matchId, boolean hasLocalSubscribers) {
        // Optional hook for cluster-wide subscriber tracking.
    }
}
