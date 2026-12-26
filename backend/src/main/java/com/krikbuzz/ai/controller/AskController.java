package com.krikbuzz.ai.controller;

import com.krikbuzz.ai.dto.AskRequest;
import com.krikbuzz.ai.dto.AskResponse;
import com.krikbuzz.ai.service.AskService;
import com.krikbuzz.auth.security.CurrentUser;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Thin REST controller for grounded natural-language "Ask the match" queries. */
@RestController
@RequestMapping("/api/matches")
public class AskController {

    private final AskService askService;

    public AskController(AskService askService) {
        this.askService = askService;
    }

    @PostMapping("/{id}/ask")
    public ResponseEntity<AskResponse> ask(
            @PathVariable String id,
            @RequestBody(required = false) AskRequest request) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        String question = request != null ? request.question() : null;
        return ResponseEntity.ok(new AskResponse(askService.ask(id, userId, question)));
    }
}
