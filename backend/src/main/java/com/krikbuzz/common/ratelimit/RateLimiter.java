package com.krikbuzz.common.ratelimit;

/** Per-user sliding-window rate limiter shared across rate-limited features. */
public interface RateLimiter {

    RateLimitResult check(String namespace, long userId, int maxRequests, long windowMs);

    record RateLimitResult(boolean allowed, long waitSeconds) {
    }
}
