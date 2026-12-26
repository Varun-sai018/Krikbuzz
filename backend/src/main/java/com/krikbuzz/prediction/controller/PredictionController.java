package com.krikbuzz.prediction.controller;

import com.krikbuzz.auth.security.CurrentUser;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import com.krikbuzz.prediction.dto.LeaderboardResponse;
import com.krikbuzz.prediction.dto.PredictionDto;
import com.krikbuzz.prediction.dto.PredictionListResponse;
import com.krikbuzz.prediction.dto.PredictionRequest;
import com.krikbuzz.prediction.service.PredictionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST controller for fan over-run predictions and match leaderboard views. */
@RestController
@RequestMapping("/api/matches/{id}")
public class PredictionController {

    private final PredictionService predictionService;

    public PredictionController(PredictionService predictionService) {
        this.predictionService = predictionService;
    }

    @PostMapping("/predictions")
    public ResponseEntity<PredictionDto> predict(
            @PathVariable String id,
            @Valid @RequestBody PredictionRequest request) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        return ResponseEntity.ok(
                predictionService.submit(id, userId, request.innings(), request.over(), request.bucket()));
    }

    @GetMapping("/predictions/me")
    public ResponseEntity<PredictionListResponse> myPredictions(@PathVariable String id) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        return ResponseEntity.ok(new PredictionListResponse(predictionService.listForUser(id, userId)));
    }

    @GetMapping("/leaderboard")
    public ResponseEntity<LeaderboardResponse> leaderboard(@PathVariable String id) {
        return ResponseEntity.ok(new LeaderboardResponse(predictionService.getLeaderboard(id)));
    }
}
