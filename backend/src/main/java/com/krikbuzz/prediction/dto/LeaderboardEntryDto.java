package com.krikbuzz.prediction.dto;

public record LeaderboardEntryDto(int rank, Long userId, String name, long points) {
}
