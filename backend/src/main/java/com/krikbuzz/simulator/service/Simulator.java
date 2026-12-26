package com.krikbuzz.simulator.service;

import com.krikbuzz.common.config.AppProperties.BroadcasterProperties;
import com.krikbuzz.common.config.AppProperties.SimulatorProperties;
import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.match.service.MatchTicker;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/** Runs the always-live demo match ball loop on a single configured backend instance. */
@Component
@Order(2)
public class Simulator implements CommandLineRunner {

    static final String LEADER_KEY = "krikbuzz:simulator:leader";
    private static final long MIN_LEASE_MS = 5000L;

    private static final DefaultRedisScript<Long> ACQUIRE_OR_RENEW_SCRIPT = new DefaultRedisScript<>(
            """
            local key = KEYS[1]
            local owner = ARGV[1]
            local ttlMs = tonumber(ARGV[2])
            local current = redis.call('GET', key)
            if not current or current == owner then
                redis.call('PSETEX', key, ttlMs, owner)
                return 1
            end
            return 0
            """,
            Long.class);

    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            """
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """,
            Long.class);

    private static final Logger log = LoggerFactory.getLogger(Simulator.class);

    private final MatchTicker matchTicker;
    private final SimulatorProperties properties;
    private final BroadcasterProperties broadcasterProperties;
    private final StringRedisTemplate redisTemplate;
    private final String instanceId = UUID.randomUUID().toString();

    @Autowired
    public Simulator(
            MatchTicker matchTicker,
            SimulatorProperties properties,
            BroadcasterProperties broadcasterProperties,
            ObjectProvider<StringRedisTemplate> redisProvider) {
        this(
                matchTicker,
                properties,
                broadcasterProperties,
                redisProvider != null ? redisProvider.getIfAvailable() : null);
    }

    public Simulator(MatchTicker matchTicker, SimulatorProperties properties) {
        this(matchTicker, properties, new BroadcasterProperties("memory"), (StringRedisTemplate) null);
    }

    Simulator(
            MatchTicker matchTicker,
            SimulatorProperties properties,
            BroadcasterProperties broadcasterProperties,
            StringRedisTemplate redisTemplate) {
        this.matchTicker = matchTicker;
        this.properties = properties;
        this.broadcasterProperties = broadcasterProperties;
        this.redisTemplate = redisTemplate;
    }

    @Override
    public void run(String... args) {
        if (!properties.enabled()) {
            log.info("Match simulator disabled on this instance");
            return;
        }
        Thread sim = new Thread(this::runLoop, "krikbuzz-simulator");
        sim.setDaemon(true);
        sim.start();
        log.info("Started match simulator loop ({} ms interval)", properties.intervalMs());
    }

    private void runLoop() {
        long intervalMs = Math.max(250L, properties.intervalMs());
        long leaseMs = Math.max(MIN_LEASE_MS, intervalMs * 3);
        while (true) {
            try {
                Thread.sleep(intervalMs);
                if (tryAcquireLease(leaseMs)) {
                    matchTicker.tick(CricketConstants.DEFAULT_MATCH_ID);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Throwable t) {
                log.warn("Simulator tick failed: {}", t.getMessage(), t);
            }
        }
    }

    boolean tryAcquireLease(long leaseMs) {
        if (!isRedisMode() || redisTemplate == null) {
            return true;
        }
        try {
            Long acquired = redisTemplate.execute(
                    ACQUIRE_OR_RENEW_SCRIPT, List.of(LEADER_KEY), instanceId, String.valueOf(leaseMs));
            return Long.valueOf(1L).equals(acquired);
        } catch (Exception e) {
            log.warn("Simulator leader lease check failed, skipping tick: {}", e.getMessage());
            return false;
        }
    }

    @PreDestroy
    public void releaseLease() {
        if (!isRedisMode() || redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.execute(RELEASE_SCRIPT, List.of(LEADER_KEY), instanceId);
        } catch (Exception e) {
            log.debug("Failed to release simulator leader lease: {}", e.getMessage());
        }
    }

    private boolean isRedisMode() {
        return broadcasterProperties != null && "redis".equalsIgnoreCase(broadcasterProperties.type());
    }
}
