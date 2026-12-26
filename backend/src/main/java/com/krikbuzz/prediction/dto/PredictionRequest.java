package com.krikbuzz.prediction.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record PredictionRequest(
        @NotNull Integer innings,
        @NotNull Integer over,
        @NotBlank String bucket) {
}
