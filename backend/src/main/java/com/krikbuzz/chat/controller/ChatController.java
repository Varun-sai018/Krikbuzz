package com.krikbuzz.chat.controller;

import com.krikbuzz.auth.security.CurrentUser;
import com.krikbuzz.chat.dto.ChatListResponse;
import com.krikbuzz.chat.dto.ChatMessageDto;
import com.krikbuzz.chat.dto.ChatRequest;
import com.krikbuzz.chat.service.ChatService;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Thin REST controller for match fan chat retrieval and submission. */
@RestController
@RequestMapping("/api/matches")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/{id}/chat")
    public ResponseEntity<ChatListResponse> getChat(@PathVariable String id) {
        return ResponseEntity.ok(new ChatListResponse(chatService.listRecent(id)));
    }

    @PostMapping("/{id}/chat")
    public ResponseEntity<ChatMessageDto> postChat(
            @PathVariable String id,
            @RequestBody(required = false) ChatRequest request) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        String rawText = request != null ? request.text() : null;
        return ResponseEntity.ok(chatService.post(id, userId, rawText));
    }
}
