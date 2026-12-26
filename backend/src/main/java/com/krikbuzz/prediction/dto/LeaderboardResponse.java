package com.krikbuzz.prediction.dto;

import java.util.List;

public record LeaderboardResponse(List<LeaderboardEntryDto> leaderboard) {
}
