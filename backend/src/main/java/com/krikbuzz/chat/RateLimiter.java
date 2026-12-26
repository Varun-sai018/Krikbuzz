package com.krikbuzz.chat;

public interface RateLimiter {

    RateLimitResult check(long userId);

    record RateLimitResult(boolean allowed, long waitSeconds) {
    }
}
