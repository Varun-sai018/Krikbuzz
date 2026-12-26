package com.krikbuzz.chat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "broadcaster.type", havingValue = "redis")
public class RedisSlidingWindowRateLimiter implements RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RedisSlidingWindowRateLimiter.class);
    private static final int MAX_MESSAGES = 5;
    private static final long WINDOW_MS = 10_000L;

    private final StringRedisTemplate redisTemplate;

    public RedisSlidingWindowRateLimiter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public RateLimitResult check(long userId) {
        String key = "krikbuzz:ratelimit:chat:" + userId;
        long now = System.currentTimeMillis();
        long cutoff = now - WINDOW_MS;
        ZSetOperations<String, String> zset = redisTemplate.opsForZSet();

        try {
            zset.removeRangeByScore(key, 0, cutoff);
            Long count = zset.zCard(key);
            if (count != null && count >= MAX_MESSAGES) {
                Set<ZSetOperations.TypedTuple<String>> oldest = zset.rangeWithScores(key, 0, 0);
                long waitMs = WINDOW_MS;
                if (oldest != null && !oldest.isEmpty()) {
                    Double score = oldest.iterator().next().getScore();
                    if (score != null) {
                        waitMs = Math.max(1000L, WINDOW_MS - (now - score.longValue()));
                    }
                }
                long waitSec = Math.max(1, (waitMs + 999) / 1000);
                return new RateLimitResult(false, waitSec);
            }
            zset.add(key, now + ":" + UUID.randomUUID(), now);
            redisTemplate.expire(key, Duration.ofMillis(WINDOW_MS + 1000L));
            return new RateLimitResult(true, 0);
        } catch (Exception e) {
            log.warn("Redis rate limiter error for user {}: {}", userId, e.getMessage());
            return new RateLimitResult(true, 0);
        }
    }
}
