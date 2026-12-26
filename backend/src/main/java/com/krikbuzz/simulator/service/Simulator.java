package com.krikbuzz.simulator.service;

import com.krikbuzz.common.config.AppProperties.SimulatorProperties;
import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.match.service.MatchTicker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Runs the always-live demo match ball loop on a single configured backend instance. */
@Component
@Order(2)
public class Simulator implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(Simulator.class);

    private final MatchTicker matchTicker;
    private final SimulatorProperties properties;

    public Simulator(MatchTicker matchTicker, SimulatorProperties properties) {
        this.matchTicker = matchTicker;
        this.properties = properties;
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
        while (true) {
            try {
                Thread.sleep(intervalMs);
                matchTicker.tick(CricketConstants.DEFAULT_MATCH_ID);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Throwable t) {
                log.warn("Simulator tick failed: {}", t.getMessage(), t);
            }
        }
    }
}
