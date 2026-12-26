package com.krikbuzz.match.dto;

public record BallEvent(
        String matchId,
        int innings,
        int overNo,
        int ballInOver,
        String batter,
        String nonStriker,
        String bowler,
        int runsBat,
        int extras,
        String extraType,
        String wicketType,
        String playerOut) {
}
