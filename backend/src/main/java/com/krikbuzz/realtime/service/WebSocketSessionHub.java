package com.krikbuzz.realtime.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.common.config.AppProperties.RealtimeProperties;
import com.krikbuzz.match.dto.BallDto;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.match.service.MatchStateService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

/** Thread-safe WebSocket session hub supporting gap-free replay, buffering, and non-blocking fan-out. */
@Component
public class WebSocketSessionHub {

    private static final Logger log = LoggerFactory.getLogger(WebSocketSessionHub.class);
    private static final int DEFAULT_REPLAY_PAGE_SIZE = 200;
    private static final int DEFAULT_SEND_TIME_LIMIT_MS = 2000;
    private static final int DEFAULT_SEND_BUFFER_LIMIT_BYTES = 256 * 1024;
    private static final int MAX_TAIL_CATCHUP_PASSES = 3;

    private final ConcurrentHashMap<String, Set<ClientSession>> sessionsByMatch = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ClientSession> sessionsById = new ConcurrentHashMap<>();
    private final ExecutorService replayExecutor = Executors.newVirtualThreadPerTaskExecutor();
    private final ObjectMapper objectMapper;
    private final BallRepository ballRepository;
    private final MatchStateService matchStateService;
    private final ObjectProvider<Broadcaster> broadcasterProvider;
    private final int replayPageSize;
    private final int sendTimeLimitMs;
    private final int sendBufferLimitBytes;

    public WebSocketSessionHub(
            ObjectMapper objectMapper,
            BallRepository ballRepository,
            MatchStateService matchStateService,
            RealtimeProperties realtimeProperties,
            ObjectProvider<Broadcaster> broadcasterProvider) {
        this.objectMapper = objectMapper;
        this.ballRepository = ballRepository;
        this.matchStateService = matchStateService;
        this.broadcasterProvider = broadcasterProvider;
        this.replayPageSize = realtimeProperties != null && realtimeProperties.replayPageSize() > 0
                ? realtimeProperties.replayPageSize()
                : DEFAULT_REPLAY_PAGE_SIZE;
        this.sendTimeLimitMs = realtimeProperties != null && realtimeProperties.sendTimeLimitMs() > 0
                ? realtimeProperties.sendTimeLimitMs()
                : DEFAULT_SEND_TIME_LIMIT_MS;
        this.sendBufferLimitBytes = realtimeProperties != null && realtimeProperties.sendBufferLimitBytes() > 0
                ? realtimeProperties.sendBufferLimitBytes()
                : DEFAULT_SEND_BUFFER_LIMIT_BYTES;
    }

    public void register(WebSocketSession rawSession, String matchId, Integer since) {
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(
                rawSession,
                sendTimeLimitMs,
                sendBufferLimitBytes,
                ConcurrentWebSocketSessionDecorator.OverflowStrategy.TERMINATE);

        ClientSession client = new ClientSession(
                rawSession.getId(),
                matchId,
                safeSession,
                since == null ? State.LIVE : State.BUFFERING,
                since == null ? 0 : since);

        sessionsById.put(rawSession.getId(), client);
        sessionsByMatch.computeIfAbsent(matchId, k -> ConcurrentHashMap.newKeySet()).add(client);
        Optional.ofNullable(broadcasterProvider.getIfAvailable())
                .ifPresent(b -> b.syncMatchSubscribers(matchId, true));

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
            Optional.ofNullable(broadcasterProvider.getIfAvailable())
                    .ifPresent(b -> b.syncMatchSubscribers(removed.matchId, hasSubscribers(removed.matchId)));
        }
    }

    public void dispatchBallJson(String matchId, int seq, String json) {
        Set<ClientSession> clients = sessionsByMatch.get(matchId);
        if (clients == null || clients.isEmpty() || json == null) {
            return;
        }
        for (ClientSession client : clients) {
            boolean queuedForDrain = false;
            synchronized (client.stateLock) {
                if (client.closed) {
                    continue;
                }
                if (client.state == State.BUFFERING) {
                    client.buffer.add(new BufferedBall(seq, json));
                } else if (seq > client.lastSentSeq) {
                    client.lastSentSeq = seq;
                    client.outboundQueue.add(json);
                    queuedForDrain = true;
                }
            }
            if (queuedForDrain) {
                drainOutbound(client);
            }
        }
    }

    public void dispatchEventJson(String matchId, String json) {
        Set<ClientSession> clients = sessionsByMatch.get(matchId);
        if (clients == null || clients.isEmpty() || json == null) {
            return;
        }
        for (ClientSession client : clients) {
            boolean queuedForDrain = false;
            synchronized (client.stateLock) {
                if (!client.closed && client.state == State.LIVE) {
                    client.outboundQueue.add(json);
                    queuedForDrain = true;
                }
            }
            if (queuedForDrain) {
                drainOutbound(client);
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

    @Scheduled(fixedRateString = "${realtime.ping-interval-ms:25000}")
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
        Broadcaster broadcaster = broadcasterProvider.getIfAvailable();
        if (broadcaster != null) {
            for (String matchId : sessionsByMatch.keySet()) {
                broadcaster.syncMatchSubscribers(matchId, hasSubscribers(matchId));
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
                        client.matchId, cursor, PageRequest.of(0, replayPageSize));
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
                if (page.size() < replayPageSize) {
                    break;
                }
            }

            for (int pass = 0; pass < MAX_TAIL_CATCHUP_PASSES; pass++) {
                Integer gapLimit = null;
                synchronized (client.stateLock) {
                    if (client.closed) {
                        return;
                    }
                    client.buffer.sort(Comparator.comparingInt(BufferedBall::seq));
                    if (!client.buffer.isEmpty()) {
                        int firstBufferedSeq = client.buffer.get(0).seq();
                        if (firstBufferedSeq > cursor + 1) {
                            gapLimit = firstBufferedSeq;
                        }
                    }
                    if (gapLimit == null) {
                        int maxSeq = cursor;
                        for (BufferedBall buffered : client.buffer) {
                            if (buffered.seq() > maxSeq) {
                                client.outboundQueue.add(buffered.json());
                                maxSeq = buffered.seq();
                            }
                        }
                        client.buffer.clear();
                        client.lastSentSeq = maxSeq;
                        client.state = State.LIVE;
                        break;
                    }
                }

                // Fetch any gap outside stateLock before retrying atomic transition.
                List<Ball> tail = ballRepository.findAfterSeq(client.matchId, cursor);
                List<BallDto> tailDtos = matchStateService.toBallDtosWithScore(client.matchId, tail);
                for (BallDto dto : tailDtos) {
                    if (dto.seq() < gapLimit && dto.seq() > cursor) {
                        if (!sendOrDrop(client, objectMapper.writeValueAsString(dto))) {
                            return;
                        }
                        cursor = dto.seq();
                    }
                }
            }

            synchronized (client.stateLock) {
                if (!client.closed && client.state == State.BUFFERING) {
                    client.buffer.sort(Comparator.comparingInt(BufferedBall::seq));
                    int maxSeq = cursor;
                    for (BufferedBall buffered : client.buffer) {
                        if (buffered.seq() > maxSeq) {
                            client.outboundQueue.add(buffered.json());
                            maxSeq = buffered.seq();
                        }
                    }
                    client.buffer.clear();
                    client.lastSentSeq = maxSeq;
                    client.state = State.LIVE;
                }
            }

            drainOutbound(client);
        } catch (Exception e) {
            log.warn("WebSocket replay failed for session {}: {}", client.sessionId, e.getMessage());
            dropClient(client);
        }
    }

    private void drainOutbound(ClientSession client) {
        if (!client.draining.compareAndSet(false, true)) {
            return;
        }
        try {
            while (!client.closed) {
                String json = client.outboundQueue.poll();
                if (json == null) {
                    break;
                }
                if (!sendOrDrop(client, json)) {
                    return;
                }
            }
        } finally {
            client.draining.set(false);
            if (!client.closed && !client.outboundQueue.isEmpty()) {
                drainOutbound(client);
            }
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
        synchronized (client.stateLock) {
            if (client.closed) {
                return;
            }
            client.closed = true;
            client.buffer.clear();
            client.outboundQueue.clear();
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
        final Object stateLock = new Object();
        final List<BufferedBall> buffer = new ArrayList<>();
        final Queue<String> outboundQueue = new ConcurrentLinkedQueue<>();
        final AtomicBoolean draining = new AtomicBoolean(false);
        State state;
        int lastSentSeq;
        volatile boolean closed;

        ClientSession(String sessionId, String matchId, WebSocketSession session, State state, int lastSentSeq) {
            this.sessionId = sessionId;
            this.matchId = matchId;
            this.session = session;
            this.state = state;
            this.lastSentSeq = lastSentSeq;
        }
    }
}
