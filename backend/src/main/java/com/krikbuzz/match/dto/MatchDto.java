package com.krikbuzz.match.dto;

public record MatchDto(
        String id,
        String teamA,
        String teamB,
        String status,
        int currentInnings,
        int lastSeq,
        Score score,
        OverTarget nextPredictableOver) {

    public record OverTarget(int innings, int over) {
    }
}
