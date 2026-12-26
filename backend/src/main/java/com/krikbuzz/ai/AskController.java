package com.krikbuzz.ai;

import com.krikbuzz.auth.CurrentUser;
import com.krikbuzz.common.AppException;
import com.krikbuzz.common.ErrorCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/matches")
public class AskController {

    private final AskService askService;

    public AskController(AskService askService) {
        this.askService = askService;
    }

    @PostMapping("/{id}/ask")
    public ResponseEntity<Map<String, String>> ask(@PathVariable String id,
                                                   @RequestBody(required = false) AskRequest request) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }

        String question = request == null || request.question() == null ? "" : request.question().trim();
        if (question.isBlank() || question.length() > 200) {
            throw new AppException(400, ErrorCode.INVALID_REQUEST, "Question must be 1-200 characters");
        }

        String answer = askService.ask(id, userId, question);
        return ResponseEntity.ok(Map.of("answer", answer));
    }

    record AskRequest(String question) {
    }
}
