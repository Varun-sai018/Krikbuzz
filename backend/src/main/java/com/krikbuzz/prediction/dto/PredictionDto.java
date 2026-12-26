package com.krikbuzz.prediction.dto;

import com.krikbuzz.prediction.entity.Prediction;
import java.time.Instant;

public record PredictionDto(
        Long id, String matchId, int innings, int over, String bucket, Integer points, Instant createdAt) {

    public static PredictionDto from(Prediction p) {
        return new PredictionDto(
                p.getId(), p.getMatchId(), p.getInnings(), p.getOverNo(), p.getBucket(), p.getPoints(), p.getCreatedAt());
    }
}
