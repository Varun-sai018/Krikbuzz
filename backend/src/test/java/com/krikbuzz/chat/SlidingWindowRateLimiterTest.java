package com.krikbuzz.chat;

import static org.assertj.core.api.Assertions.assertThat;
import com.krikbuzz.common.ratelimit.InMemorySlidingWindowRateLimiter;
import com.krikbuzz.common.ratelimit.RateLimiter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class SlidingWindowRateLimiterTest {

    @Test
    void allowsFiveMessagesThenRejectsSixthUntilWindowSlides() {
        AtomicLong nowMs = new AtomicLong(1_000_000L);
        Clock fakeClock = new Clock() {
            @Override
            public ZoneId getZone() { return ZoneId.of("UTC"); }
            @Override
            public Clock withZone(ZoneId zone) { return this; }
            @Override
            public Instant instant() { return Instant.ofEpochMilli(nowMs.get()); }
        };

        InMemorySlidingWindowRateLimiter limiter = new InMemorySlidingWindowRateLimiter(fakeClock);

        for (int i = 0; i < 5; i++) {
            assertThat(limiter.check("chat", 1L, 5, 10_000L).allowed()).isTrue();
            nowMs.addAndGet(500);
        }

        // 6th call at +2.5s should be blocked with waitSeconds > 0
        RateLimiter.RateLimitResult blocked = limiter.check("chat", 1L, 5, 10_000L);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.waitSeconds()).isBetween(7L, 8L);

        // Separate user is unaffected
        assertThat(limiter.check("chat", 2L, 5, 10_000L).allowed()).isTrue();

        // Advance past 10s from first call
        nowMs.set(1_010_001L);
        assertThat(limiter.check("chat", 1L, 5, 10_000L).allowed()).isTrue();
    }
}
