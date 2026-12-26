package com.krikbuzz.simulator;

import com.krikbuzz.match.MatchTicker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(2)
public class Simulator implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(Simulator.class);
    private static final String MATCH_ID = "demo";

    private final MatchTicker matchTicker;
    private final SimulatorConfig config;

    public Simulator(MatchTicker matchTicker, SimulatorConfig config) {
        this.matchTicker = matchTicker;
        this.config = config;
    }

    @Override
    public void run(String... args) {
        if (!config.isEnabled()) {
            return;
        }
        Thread sim = new Thread(this::runLoop, "krikbuzz-simulator");
        sim.setDaemon(true);
        sim.start();
    }

    private void runLoop() {
        while (true) {
            try {
                Thread.sleep(config.getIntervalMs());
                matchTicker.tick(MATCH_ID);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Throwable t) {
                log.warn("Simulator tick failed: {}", t.getMessage(), t);
            }
        }
    }
}
