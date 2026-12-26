package com.krikbuzz.common.constant;

import java.util.Set;

/** Fixed domain and API contract constants shared across backend modules. */
public final class CricketConstants {

    private CricketConstants() {
    }

    public static final String DEFAULT_MATCH_ID = "demo";
    public static final String DEFAULT_TEAM_A = "Mumbai Mavericks";
    public static final String DEFAULT_TEAM_B = "Chennai Chargers";
    public static final String MATCH_STATUS_LIVE = "live";

    public static final int OVERS_PER_INNINGS = 20;
    public static final int BALLS_PER_OVER = 6;
    public static final int MAX_LEGAL_BALLS_PER_INNINGS = OVERS_PER_INNINGS * BALLS_PER_OVER;
    public static final int MAX_WICKETS = 10;
    public static final int MAX_BOWLER_LEGAL_BALLS = 24;
    public static final int MAX_SIMULATE_BALLS = 36;

    public static final String EXTRA_WIDE = "wide";
    public static final String EXTRA_NO_BALL = "no-ball";

    public static final String BUCKET_LOW = "0-5";
    public static final String BUCKET_MID = "6-10";
    public static final String BUCKET_HIGH = "11+";
    public static final Set<String> VALID_BUCKETS = Set.of(BUCKET_LOW, BUCKET_MID, BUCKET_HIGH);
    public static final int BUCKET_LOW_MAX = 5;
    public static final int BUCKET_MID_MAX = 10;

    public static final int POINTS_EXACT = 10;
    public static final int POINTS_ADJACENT = 3;
    public static final int POINTS_MISS = 0;

    public static final int COMMENTARY_MAX_WORDS = 25;
    public static final int SUMMARY_HIGHLIGHT_COUNT = 3;
    public static final String UNSUPPORTED_ASK_ANSWER = "I can't answer that from this match's data.";

    public static final String BROADCAST_TYPE_BALL = "ball";
    public static final String BROADCAST_TYPE_COMMENTARY = "commentary";
    public static final String BROADCAST_TYPE_CHAT = "chat";
    public static final String BROADCAST_TYPE_LEADERBOARD = "leaderboard";
    public static final String BROADCAST_TYPE_SUMMARY = "summary";
}
