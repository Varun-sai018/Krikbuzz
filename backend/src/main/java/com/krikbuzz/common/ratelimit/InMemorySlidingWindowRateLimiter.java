package com.krikbuzz.common.ratelimit;

import java.time.Clock;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Single-instance in-memory sliding-window rate limiter used when Redis is not configured. */
@Component
@ConditionalOnProperty(name = "broadcaster.type", havingValue = "memory", matchIfMissing = true)
public class InMemorySlidingWindowRateLimiter implements RateLimiter {

    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    @Autowired
    public InMemorySlidingWindowRateLimiter() {
        this(Clock.systemUTC());
    }

    public InMemorySlidingWindowRateLimiter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public RateLimitResult check(String namespace, long userId, int maxRequests, long windowMs) {
        long now = clock.millis();
        String key = namespace + ":" + userId;
        Deque<Long> window = windows.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());

        synchronized (window) {
            while (!window.isEmpty() && now - window.peekFirst() >= windowMs) {
                window.pollFirst();
            }

            if (window.size() >= maxRequests) {
                long oldest = window.peekFirst();
                long waitMs = Math.max(1000L, windowMs - (now - oldest));
                long waitSec = Math.max(1L, (waitMs + 999) / 1000);
                return new RateLimitResult(false, waitSec);
            }

            window.addLast(now);
            return new RateLimitResult(true, 0L);
        }
    }
}
