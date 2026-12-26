package com.krikbuzz.chat;

import com.krikbuzz.auth.CurrentUser;
import com.krikbuzz.auth.User;
import com.krikbuzz.auth.UserRepository;
import com.krikbuzz.common.AppException;
import com.krikbuzz.common.ErrorCode;
import com.krikbuzz.match.ChatMessage;
import com.krikbuzz.match.ChatMessageRepository;
import com.krikbuzz.match.MatchRepository;
import com.krikbuzz.realtime.Broadcaster;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/matches")
public class ChatController {

    private final MatchRepository matchRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final RateLimiter rateLimiter;
    private final Moderator moderator;
    private final Broadcaster broadcaster;

    public ChatController(MatchRepository matchRepository,
                          ChatMessageRepository chatMessageRepository,
                          UserRepository userRepository,
                          RateLimiter rateLimiter,
                          Moderator moderator,
                          Broadcaster broadcaster) {
        this.matchRepository = matchRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.userRepository = userRepository;
        this.rateLimiter = rateLimiter;
        this.moderator = moderator;
        this.broadcaster = broadcaster;
    }

    @GetMapping("/{id}/chat")
    public ResponseEntity<Map<String, Object>> getChat(@PathVariable String id) {
        if (!matchRepository.existsById(id)) {
            throw new AppException(404, ErrorCode.NOT_FOUND, "Match not found");
        }
        List<ChatMessage> recent = chatMessageRepository.findByMatchIdOrderByCreatedAtDesc(id)
                .stream()
                .limit(50)
                .collect(Collectors.toCollection(ArrayList::new));
        Collections.reverse(recent);

        Set<Long> userIds = recent.stream().map(ChatMessage::getUserId).collect(Collectors.toSet());
        Map<Long, String> namesByUserId = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (User u : userRepository.findAllById(userIds)) {
                namesByUserId.put(u.getId(), u.getName());
            }
        }

        List<ChatMessageDto> dtos = recent.stream()
                .map(m -> new ChatMessageDto(
                        m.getId(),
                        m.getMatchId(),
                        m.getUserId(),
                        namesByUserId.getOrDefault(m.getUserId(), "Fan " + m.getUserId()),
                        m.getText(),
                        m.getCreatedAt().toString()
                ))
                .toList();
        return ResponseEntity.ok(Map.of("messages", dtos));
    }

    @PostMapping("/{id}/chat")
    public ResponseEntity<ChatMessageDto> postChat(@PathVariable String id,
                                                   @RequestBody(required = false) ChatRequest request) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        if (!matchRepository.existsById(id)) {
            throw new AppException(404, ErrorCode.NOT_FOUND, "Match not found");
        }

        String text = request == null || request.text() == null ? "" : request.text().trim();
        if (text.isBlank() || text.length() > 200) {
            throw new AppException(400, ErrorCode.INVALID_REQUEST, "Text must be 1-200 characters");
        }

        // Rate limit runs BEFORE moderation; blocked messages still count against the window.
        RateLimiter.RateLimitResult rl = rateLimiter.check(userId);
        if (!rl.allowed()) {
            throw new AppException(429, ErrorCode.RATE_LIMITED,
                    "Rate limited. Try again in " + rl.waitSeconds() + " seconds");
        }

        if (moderator.isBlocked(text)) {
            throw new AppException(422, ErrorCode.UNPROCESSABLE_ENTITY, "Message blocked by moderation");
        }

        ChatMessage msg = chatMessageRepository.save(new ChatMessage(id, userId, text));
        String senderName = userRepository.findById(userId)
                .map(User::getName)
                .orElse("Fan " + userId);

        ChatMessageDto dto = new ChatMessageDto(
                msg.getId(),
                msg.getMatchId(),
                msg.getUserId(),
                senderName,
                msg.getText(),
                msg.getCreatedAt().toString()
        );

        broadcaster.broadcastEvent(id, Map.of("type", "chat", "message", dto));
        return ResponseEntity.ok(dto);
    }

    public record ChatMessageDto(Long id, String matchId, Long userId, String name, String text, String createdAt) {
    }

    record ChatRequest(String text) {
    }
}
