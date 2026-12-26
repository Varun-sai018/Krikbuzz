package com.krikbuzz.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Typed application configuration properties bound from application.yml and environment variables. */
public final class AppProperties {

    private AppProperties() {
    }

    @ConfigurationProperties(prefix = "jwt")
    public record JwtProperties(String secret, long expiryMs) {
    }

    @ConfigurationProperties(prefix = "auth")
    public record AuthProperties(int bcryptStrength) {
    }

    @ConfigurationProperties(prefix = "admin")
    public record AdminProperties(String email, String password) {
    }

    @ConfigurationProperties(prefix = "cors")
    public record CorsProperties(List<String> allowedOrigins) {
    }

    @ConfigurationProperties(prefix = "llm")
    public record LlmProperties(
            String provider,
            String apiKey,
            String model,
            String baseUrl,
            int moderationTimeoutMs,
            int askTimeoutMs,
            int commentaryTimeoutMs,
            int summaryTimeoutMs,
            int commentaryMaxPerMinute,
            ExecutorProperties executor) {
        public record ExecutorProperties(
                int corePoolSize, int maxPoolSize, int queueCapacity, int awaitTerminationSeconds) {
        }
    }

    @ConfigurationProperties(prefix = "rate-limit")
    public record RateLimitProperties(
            int chatMaxRequests, long chatWindowMs, int askMaxRequests, long askWindowMs) {
    }

    @ConfigurationProperties(prefix = "chat")
    public record ChatProperties(int historyLimit, int maxLength) {
    }

    @ConfigurationProperties(prefix = "ask")
    public record AskProperties(int maxLength) {
    }

    @ConfigurationProperties(prefix = "simulator")
    public record SimulatorProperties(boolean enabled, long intervalMs) {
    }

    @ConfigurationProperties(prefix = "broadcaster")
    public record BroadcasterProperties(String type) {
    }

    @ConfigurationProperties(prefix = "realtime")
    public record RealtimeProperties(
            List<String> allowedOrigins,
            long pingIntervalMs,
            int replayPageSize,
            int sendTimeLimitMs,
            int sendBufferLimitBytes,
            long subscriberTtlSeconds) {
    }

    @ConfigurationProperties(prefix = "push.vapid")
    public record PushProperties(String publicKey, String privateKey, String subject) {
    }
}
