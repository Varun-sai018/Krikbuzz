package com.krikbuzz.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.match.Ball;
import com.krikbuzz.match.BallDto;
import com.krikbuzz.match.BallRepository;
import com.krikbuzz.match.MatchStateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
public class WebSocketSessionHub {

    private static final Logger log = LoggerFactory.getLogger(WebSocketSessionHub.class);
    private static final int REPLAY_PAGE_SIZE = 200;
    private static final int SEND_TIME_LIMIT_MS = 2000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 256 * 1024;

    private final ConcurrentHashMap<String, Set<ClientSession>> sessionsByMatch = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ClientSession> sessionsById = new ConcurrentHashMap<>();
    private final ExecutorService replayExecutor = Executors.newVirtualThreadPerTaskExecutor();
    private final ObjectMapper objectMapper;
    private final BallRepository ballRepository;
    private final MatchStateService matchStateService;

    public WebSocketSessionHub(ObjectMapper objectMapper,
                               BallRepository ballRepository,
                               MatchStateService matchStateService) {
        this.objectMapper = objectMapper;
        this.ballRepository = ballRepository;
        this.matchStateService = matchStateService;
    }

    public void register(WebSocketSession rawSession, String matchId, Integer since) {
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(
                rawSession,
                SEND_TIME_LIMIT_MS,
                SEND_BUFFER_LIMIT_BYTES,
                ConcurrentWebSocketSessionDecorator.OverflowStrategy.TERMINATE
        );

        ClientSession client = new ClientSession(
                rawSession.getId(),
                matchId,
                safeSession,
                since == null ? State.LIVE : State.BUFFERING,
                since == null ? 0 : since
        );

        sessionsById.put(rawSession.getId(), client);
        sessionsByMatch.computeIfAbsent(matchId, k -> ConcurrentHashMap.newKeySet()).add(client);

        if (since != null) {
            replayExecutor.submit(() -> replayAndGoLive(client, since));
        }
    }

    public void unregister(String sessionId) {
        ClientSession removed = sessionsById.remove(sessionId);
        if (removed != null) {
            Set<ClientSession> matchSet = sessionsByMatch.get(removed.matchId);
            if (matchSet != null) {
                matchSet.remove(removed);
            }
        }
    }

    public void dispatchBallJson(String matchId, int seq, String json) {
        Set<ClientSession> clients = sessionsByMatch.get(matchId);
        if (clients == null || clients.isEmpty() || json == null) {
            return;
        }
        for (ClientSession client : clients) {
            boolean sendNow = false;
            synchronized (client.lock) {
                if (client.closed) {
                    continue;
                }
                if (client.state == State.BUFFERING) {
                    client.buffer.add(new BufferedBall(seq, json));
                } else if (seq > client.lastSentSeq) {
                    client.lastSentSeq = seq;
                    sendNow = true;
                }
            }
            if (sendNow) {
                sendOrDrop(client, json);
            }
        }
    }

    public void dispatchEventJson(String matchId, String json) {
        Set<ClientSession> clients = sessionsByMatch.get(matchId);
        if (clients == null || clients.isEmpty() || json == null) {
            return;
        }
        for (ClientSession client : clients) {
            boolean sendNow;
            synchronized (client.lock) {
                sendNow = !client.closed && client.state == State.LIVE;
            }
            if (sendNow) {
                sendOrDrop(client, json);
            }
        }
    }

    public boolean hasSubscribers(String matchId) {
        Set<ClientSession> clients = sessionsByMatch.get(matchId);
        if (clients == null || clients.isEmpty()) {
            return false;
        }
        for (ClientSession c : clients) {
            if (!c.closed && c.session.isOpen()) {
                return true;
            }
        }
        return false;
    }

    @Scheduled(fixedRate = 25000)
    public void pingClients() {
        PingMessage ping = new PingMessage();
        for (ClientSession client : sessionsById.values()) {
            try {
                if (client.session.isOpen()) {
                    client.session.sendMessage(ping);
                } else {
                    dropClient(client);
                }
            } catch (Exception e) {
                dropClient(client);
            }
        }
    }

    private void replayAndGoLive(ClientSession client, int since) {
        try {
            int cursor = since;
            while (true) {
                if (client.closed || !client.session.isOpen()) {
                    return;
                }
                List<Ball> page = ballRepository.findAfterSeqPaged(
                        client.matchId, cursor, PageRequest.of(0, REPLAY_PAGE_SIZE));
                if (page.isEmpty()) {
                    break;
                }
                List<BallDto> dtos = matchStateService.toBallDtosWithScore(client.matchId, page);
                for (BallDto dto : dtos) {
                    String json = objectMapper.writeValueAsString(dto);
                    if (!sendOrDrop(client, json)) {
                        return;
                    }
                    cursor = dto.seq();
                }
                if (page.size() < REPLAY_PAGE_SIZE) {
                    break;
                }
            }

            List<String> toFlush = new ArrayList<>();
            synchronized (client.lock) {
                if (client.closed) {
                    return;
                }
                client.buffer.sort(Comparator.comparingInt(BufferedBall::seq));
                int maxSeq = cursor;

                if (!client.buffer.isEmpty()) {
                    int firstBufferedSeq = client.buffer.get(0).seq();
                    if (firstBufferedSeq > maxSeq + 1) {
                        List<Ball> tail = ballRepository.findAfterSeq(client.matchId, maxSeq);
                        List<BallDto> tailDtos = matchStateService.toBallDtosWithScore(client.matchId, tail);
                        for (BallDto dto : tailDtos) {
                            if (dto.seq() < firstBufferedSeq && dto.seq() > maxSeq) {
                                toFlush.add(objectMapper.writeValueAsString(dto));
                                maxSeq = dto.seq();
                            }
                        }
                    }
                }

                for (BufferedBall buffered : client.buffer) {
                    if (buffered.seq() > maxSeq) {
                        toFlush.add(buffered.json());
                        maxSeq = buffered.seq();
                    }
                }
                client.buffer.clear();
                client.lastSentSeq = maxSeq;
                client.state = State.LIVE;
            }

            for (String json : toFlush) {
                if (!sendOrDrop(client, json)) {
                    return;
                }
            }
        } catch (Exception e) {
            log.warn("WebSocket replay failed for session {}: {}", client.sessionId, e.getMessage());
            dropClient(client);
        }
    }

    private boolean sendOrDrop(ClientSession client, String json) {
        try {
            if (!client.session.isOpen()) {
                dropClient(client);
                return false;
            }
            client.session.sendMessage(new TextMessage(json));
            return true;
        } catch (Exception e) {
            dropClient(client);
            return false;
        }
    }

    private void dropClient(ClientSession client) {
        synchronized (client.lock) {
            if (client.closed) {
                return;
            }
            client.closed = true;
            client.buffer.clear();
        }
        unregister(client.sessionId);
        try {
            if (client.session.isOpen()) {
                client.session.close(CloseStatus.SESSION_NOT_RELIABLE);
            }
        } catch (IOException ignored) {
        }
    }

    private enum State {
        BUFFERING,
        LIVE
    }

    private record BufferedBall(int seq, String json) {
    }

    private static final class ClientSession {
        final String sessionId;
        final String matchId;
        final WebSocketSession session;
        final Object lock = new Object();
        final List<BufferedBall> buffer = new ArrayList<>();
        State state;
        int lastSentSeq;
        boolean closed;

        ClientSession(String sessionId, String matchId, WebSocketSession session, State state, int lastSentSeq) {
            this.sessionId = sessionId;
            this.matchId = matchId;
            this.session = session;
            this.state = state;
            this.lastSentSeq = lastSentSeq;
        }
    }
}
