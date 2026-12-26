package com.krikbuzz.realtime.config;

import com.krikbuzz.common.config.AppProperties.RealtimeProperties;
import com.krikbuzz.realtime.handler.MatchWebSocketHandler;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final MatchWebSocketHandler handler;
    private final RealtimeProperties realtimeProperties;

    public WebSocketConfig(MatchWebSocketHandler handler, RealtimeProperties realtimeProperties) {
        this.handler = handler;
        this.realtimeProperties = realtimeProperties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        List<String> origins = realtimeProperties.allowedOrigins();
        String[] patterns = origins != null && !origins.isEmpty()
                ? origins.toArray(String[]::new)
                : new String[]{"http://localhost", "http://localhost:*", "http://127.0.0.1", "http://127.0.0.1:*"};
        registry.addHandler(handler, "/ws").setAllowedOriginPatterns(patterns);
    }
}
