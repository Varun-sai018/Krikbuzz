package com.krikbuzz.prediction.dto;

import java.util.List;

public record PredictionListResponse(List<PredictionDto> predictions) {
}
