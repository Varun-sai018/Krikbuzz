package com.krikbuzz.chat;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

@Component
@ConditionalOnProperty(name = "broadcaster.type", havingValue = "memory", matchIfMissing = true)
public class SlidingWindowRateLimiter implements RateLimiter {

    private static final int MAX_MESSAGES = 5;
    private static final long WINDOW_MS = 10_000L;

    private final Clock clock;
    private final ConcurrentHashMap<Long, Deque<Long>> windows = new ConcurrentHashMap<>();

    @Autowired
    public SlidingWindowRateLimiter() {
        this(Clock.systemUTC());
    }

    SlidingWindowRateLimiter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public RateLimitResult check(long userId) {
        long now = clock.millis();
        Deque<Long> window = windows.computeIfAbsent(userId, k -> new ConcurrentLinkedDeque<>());

        synchronized (window) {
            while (!window.isEmpty() && now - window.peekFirst() >= WINDOW_MS) {
                window.pollFirst();
            }

            if (window.size() >= MAX_MESSAGES) {
                long oldest = window.peekFirst();
                long waitMs = WINDOW_MS - (now - oldest);
                long waitSec = Math.max(1, (waitMs + 999) / 1000);
                return new RateLimitResult(false, waitSec);
            }

            window.addLast(now);
            return new RateLimitResult(true, 0);
        }
    }
}
