package com.krikbuzz.prediction;

import com.krikbuzz.auth.CurrentUser;
import com.krikbuzz.common.AppException;
import com.krikbuzz.common.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/matches/{id}")
public class PredictionController {

    private final PredictionService predictionService;

    public PredictionController(PredictionService predictionService) {
        this.predictionService = predictionService;
    }

    @PostMapping("/predictions")
    public ResponseEntity<PredictionService.PredictionDto> predict(@PathVariable String id,
                                                                   @Valid @RequestBody PredictionRequest request) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        return ResponseEntity.ok(predictionService.submit(
                id, userId, request.innings(), request.over(), request.bucket()));
    }

    @GetMapping("/predictions/me")
    public ResponseEntity<Map<String, Object>> myPredictions(@PathVariable String id) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        return ResponseEntity.ok(Map.of("predictions", predictionService.listForUser(id, userId)));
    }

    @GetMapping("/leaderboard")
    public ResponseEntity<Map<String, Object>> leaderboard(@PathVariable String id) {
        return ResponseEntity.ok(Map.of("leaderboard", predictionService.getLeaderboard(id)));
    }

    public record PredictionRequest(
            @NotNull Integer innings,
            @NotNull Integer over,
            @NotBlank String bucket
    ) {
    }
}
