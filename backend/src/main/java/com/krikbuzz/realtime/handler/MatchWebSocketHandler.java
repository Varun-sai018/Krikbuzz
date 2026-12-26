package com.krikbuzz.realtime.handler;

import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.match.repository.MatchRepository;
import com.krikbuzz.realtime.service.WebSocketSessionHub;
import java.io.IOException;
import java.net.URI;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

/** Handles WebSocket lifecycle for live match streams and seq-based reconnection replay. */
@Component
public class MatchWebSocketHandler extends TextWebSocketHandler {

    private final WebSocketSessionHub hub;
    private final MatchRepository matchRepository;

    public MatchWebSocketHandler(WebSocketSessionHub hub, MatchRepository matchRepository) {
        this.hub = hub;
        this.matchRepository = matchRepository;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        URI uri = session.getUri();
        var params = uri != null ? UriComponentsBuilder.fromUri(uri).build().getQueryParams() : null;

        String matchId = params != null ? params.getFirst("matchId") : null;
        if (matchId == null || matchId.isBlank()) {
            matchId = CricketConstants.DEFAULT_MATCH_ID;
        }
        if (!matchRepository.existsById(matchId)) {
            session.close(CloseStatus.BAD_DATA.withReason("Unknown matchId"));
            return;
        }

        Integer since = null;
        String sinceParam = params != null ? params.getFirst("since") : null;
        if (sinceParam != null && !sinceParam.isBlank()) {
            try {
                since = Math.max(0, Integer.parseInt(sinceParam.trim()));
            } catch (NumberFormatException e) {
                session.close(CloseStatus.BAD_DATA.withReason("Invalid since parameter"));
                return;
            }
        }

        hub.register(session, matchId, since);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        hub.unregister(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        hub.unregister(session.getId());
    }
}
