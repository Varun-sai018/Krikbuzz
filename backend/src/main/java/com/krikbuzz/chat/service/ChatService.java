package com.krikbuzz.chat.service;

import com.krikbuzz.auth.entity.User;
import com.krikbuzz.auth.repository.UserRepository;
import com.krikbuzz.chat.dto.ChatMessageDto;
import com.krikbuzz.chat.entity.ChatMessage;
import com.krikbuzz.chat.repository.ChatMessageRepository;
import com.krikbuzz.common.config.AppProperties.ChatProperties;
import com.krikbuzz.common.config.AppProperties.RateLimitProperties;
import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import com.krikbuzz.common.ratelimit.RateLimiter;
import com.krikbuzz.match.repository.MatchRepository;
import com.krikbuzz.realtime.service.Broadcaster;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates fan chat retrieval, validation, sliding-window limiting, moderation, and WS broadcast. */
@Service
public class ChatService {

    private static final String RATE_NAMESPACE = "chat";

    private final MatchRepository matchRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final RateLimiter rateLimiter;
    private final Moderator moderator;
    private final Broadcaster broadcaster;
    private final ChatProperties chatProperties;
    private final RateLimitProperties rateLimitProperties;

    public ChatService(
            MatchRepository matchRepository,
            ChatMessageRepository chatMessageRepository,
            UserRepository userRepository,
            RateLimiter rateLimiter,
            Moderator moderator,
            Broadcaster broadcaster,
            ChatProperties chatProperties,
            RateLimitProperties rateLimitProperties) {
        this.matchRepository = matchRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.userRepository = userRepository;
        this.rateLimiter = rateLimiter;
        this.moderator = moderator;
        this.broadcaster = broadcaster;
        this.chatProperties = chatProperties;
        this.rateLimitProperties = rateLimitProperties;
    }

    @Transactional(readOnly = true)
    public List<ChatMessageDto> listRecent(String matchId) {
        if (!matchRepository.existsById(matchId)) {
            throw new AppException(404, ErrorCode.NOT_FOUND, "Match not found");
        }
        int limit = chatProperties.historyLimit() > 0 ? chatProperties.historyLimit() : 50;
        List<ChatMessage> recent = new ArrayList<>(
                chatMessageRepository.findRecentByMatchId(matchId, PageRequest.of(0, limit)));
        Collections.reverse(recent);

        Set<Long> userIds = recent.stream().map(ChatMessage::getUserId).collect(Collectors.toSet());
        Map<Long, String> namesByUserId = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (User u : userRepository.findAllById(userIds)) {
                namesByUserId.put(u.getId(), u.getName());
            }
        }

        return recent.stream()
                .map(m -> new ChatMessageDto(
                        m.getId(),
                        m.getMatchId(),
                        m.getUserId(),
                        namesByUserId.getOrDefault(m.getUserId(), "Fan " + m.getUserId()),
                        m.getText(),
                        m.getCreatedAt().toString()))
                .toList();
    }

    public ChatMessageDto post(String matchId, Long userId, String rawText) {
        if (!matchRepository.existsById(matchId)) {
            throw new AppException(404, ErrorCode.NOT_FOUND, "Match not found");
        }

        int maxLength = chatProperties.maxLength() > 0 ? chatProperties.maxLength() : 200;
        String text = rawText == null ? "" : rawText.trim();
        if (text.isBlank() || text.length() > maxLength) {
            throw new AppException(
                    400, ErrorCode.INVALID_REQUEST, "Text must be 1-" + maxLength + " characters");
        }

        // Rate limit executes BEFORE moderation so blocked abuse attempts consume quota.
        int maxRequests = rateLimitProperties.chatMaxRequests() > 0 ? rateLimitProperties.chatMaxRequests() : 5;
        long windowMs = rateLimitProperties.chatWindowMs() > 0 ? rateLimitProperties.chatWindowMs() : 10_000L;
        RateLimiter.RateLimitResult rl = rateLimiter.check(RATE_NAMESPACE, userId, maxRequests, windowMs);
        if (!rl.allowed()) {
            throw new AppException(
                    429,
                    ErrorCode.RATE_LIMITED,
                    "Rate limited. Try again in " + rl.waitSeconds() + " seconds");
        }

        if (moderator.isBlocked(text)) {
            throw new AppException(422, ErrorCode.UNPROCESSABLE_ENTITY, "Message blocked by moderation");
        }

        ChatMessage msg = chatMessageRepository.save(new ChatMessage(matchId, userId, text));
        String senderName = userRepository.findById(userId)
                .map(User::getName)
                .orElse("Fan " + userId);

        ChatMessageDto dto = new ChatMessageDto(
                msg.getId(),
                msg.getMatchId(),
                msg.getUserId(),
                senderName,
                msg.getText(),
                msg.getCreatedAt().toString());

        broadcaster.broadcastEvent(matchId, Map.of("type", CricketConstants.BROADCAST_TYPE_CHAT, "message", dto));
        return dto;
    }
}
