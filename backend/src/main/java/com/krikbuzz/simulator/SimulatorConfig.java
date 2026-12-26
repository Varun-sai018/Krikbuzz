package com.krikbuzz.simulator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class SimulatorConfig {

    @Value("${simulator.enabled:true}")
    private boolean enabled;

    @Value("${simulator.interval-ms:2500}")
    private long intervalMs;

    public boolean isEnabled() {
        return enabled;
    }

    public long getIntervalMs() {
        return intervalMs;
    }
}
