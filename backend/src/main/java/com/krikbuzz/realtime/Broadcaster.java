package com.krikbuzz.realtime;

import com.krikbuzz.match.BallDto;

public interface Broadcaster {
    void broadcastBall(String matchId, BallDto ball);
    void broadcastEvent(String matchId, Object payload);
    boolean hasSubscribers(String matchId);
}
