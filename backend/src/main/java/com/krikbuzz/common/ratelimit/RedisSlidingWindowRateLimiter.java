package com.krikbuzz.common.ratelimit;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/** Atomic Lua-backed Redis sliding-window rate limiter shared across instances. */
@Component
@ConditionalOnProperty(name = "broadcaster.type", havingValue = "redis")
public class RedisSlidingWindowRateLimiter implements RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RedisSlidingWindowRateLimiter.class);

    private static final DefaultRedisScript<List> SLIDING_WINDOW_SCRIPT = createScript();

    private final StringRedisTemplate redisTemplate;
    private final Clock clock;

    @Autowired
    public RedisSlidingWindowRateLimiter(StringRedisTemplate redisTemplate) {
        this(redisTemplate, Clock.systemUTC());
    }

    public RedisSlidingWindowRateLimiter(StringRedisTemplate redisTemplate, Clock clock) {
        this.redisTemplate = redisTemplate;
        this.clock = clock;
    }

    private static DefaultRedisScript<List> createScript() {
        DefaultRedisScript<List> script = new DefaultRedisScript<>();
        script.setResultType(List.class);
        script.setScriptText("""
                local key = KEYS[1]
                local now = tonumber(ARGV[1])
                local windowMs = tonumber(ARGV[2])
                local limit = tonumber(ARGV[3])
                local member = ARGV[4]
                local cutoff = now - windowMs
                redis.call('ZREMRANGEBYSCORE', key, '-inf', cutoff)
                local count = redis.call('ZCARD', key)
                if count >= limit then
                    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
                    local waitMs = windowMs
                    if oldest and #oldest >= 2 then
                        waitMs = math.max(1000, windowMs - (now - tonumber(oldest[2])))
                    end
                    return {0, waitMs}
                end
                redis.call('ZADD', key, now, member)
                redis.call('PEXPIRE', key, windowMs + 1000)
                return {1, 0}
                """);
        return script;
    }

    @Override
    public RateLimitResult check(String namespace, long userId, int maxRequests, long windowMs) {
        String key = "krikbuzz:ratelimit:" + namespace + ":" + userId;
        long now = clock.millis();
        String member = now + ":" + UUID.randomUUID();
        try {
            @SuppressWarnings("unchecked")
            List<Long> res = (List<Long>) redisTemplate.execute(
                    SLIDING_WINDOW_SCRIPT,
                    List.of(key),
                    String.valueOf(now),
                    String.valueOf(windowMs),
                    String.valueOf(maxRequests),
                    member);
            if (res == null || res.size() < 2) {
                return new RateLimitResult(true, 0L);
            }
            boolean allowed = res.get(0) == 1L;
            long waitMs = res.get(1);
            long waitSec = allowed ? 0L : Math.max(1L, (waitMs + 999) / 1000);
            return new RateLimitResult(allowed, waitSec);
        } catch (Exception e) {
            log.warn("Redis rate limiter error for {}:{} — failing open: {}", namespace, userId, e.getMessage());
            return new RateLimitResult(true, 0L);
        }
    }
}
