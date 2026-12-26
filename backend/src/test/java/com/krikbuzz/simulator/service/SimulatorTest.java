package com.krikbuzz.simulator.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.krikbuzz.common.config.AppProperties.BroadcasterProperties;
import com.krikbuzz.common.config.AppProperties.SimulatorProperties;
import com.krikbuzz.match.service.MatchTicker;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

class SimulatorTest {

    @Test
    void memoryModeRunsWithoutRedisLease() {
        Simulator sim = new Simulator(mock(MatchTicker.class), new SimulatorProperties(true, 2500));
        assertTrue(sim.tryAcquireLease(7500));
    }

    @Test
    void redisModeRespectsLeaderLeaseAndReleasesOnShutdown() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(
                        ArgumentMatchers.<RedisScript<Long>>any(),
                        eq(List.of(Simulator.LEADER_KEY)),
                        any(),
                        eq("7500")))
                .thenReturn(1L, 0L);

        Simulator sim = new Simulator(
                mock(MatchTicker.class),
                new SimulatorProperties(true, 2500),
                new BroadcasterProperties("redis"),
                redis);

        assertTrue(sim.tryAcquireLease(7500));
        assertFalse(sim.tryAcquireLease(7500));

        sim.releaseLease();
        verify(redis).execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), any());
    }
}
