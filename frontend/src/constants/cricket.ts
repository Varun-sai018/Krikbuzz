export const DEFAULT_MATCH_ID = "demo";

export const OVERS_PER_INNINGS = 20;
export const BALLS_PER_OVER = 6;
export const MAX_LEGAL_BALLS = OVERS_PER_INNINGS * BALLS_PER_OVER;
export const MAX_WICKETS = 10;

export const PREDICTION_BUCKETS = ["0-5", "6-10", "11+"] as const;
export type PredictionBucket = (typeof PREDICTION_BUCKETS)[number];
export const EXACT_PREDICTION_POINTS = 10;
export const ADJACENT_PREDICTION_POINTS = 3;

export const MAX_FEED_ROWS = 200;
export const CACHED_BALL_LIMIT = 30;
export const CHAT_MAX_LENGTH = 200;
export const ASK_MAX_LENGTH = 200;

export const WS_RECONNECT_BASE_MS = 1000;
export const WS_RECONNECT_MAX_MS = 15000;
export const WS_RECONNECT_JITTER_MS = 400;

export const DEFAULT_RATE_LIMIT_WAIT_SECONDS = 10;

export const AUTH_STORAGE_EVENT = "krikbuzz-auth";
export const AUTH_TOKEN_KEY = "token";
export const AUTH_USER_KEY = "user";
export const MATCH_CACHE_PREFIX = "krikbuzz_cache_";
export const THEME_STORAGE_KEY = "krikbuzz_theme";
