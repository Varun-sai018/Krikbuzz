CREATE TABLE IF NOT EXISTS users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'FAN',
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS matches (
    id TEXT PRIMARY KEY,
    team_a TEXT NOT NULL,
    team_b TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'live',
    current_innings INT NOT NULL DEFAULT 1,
    last_seq INT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS innings (
    match_id TEXT NOT NULL,
    number INT NOT NULL,
    batting_team TEXT NOT NULL,
    runs INT NOT NULL DEFAULT 0,
    wickets INT NOT NULL DEFAULT 0,
    legal_balls INT NOT NULL DEFAULT 0,
    target INT,
    PRIMARY KEY (match_id, number),
    CONSTRAINT fk_innings_match FOREIGN KEY (match_id) REFERENCES matches(id)
);

CREATE TABLE IF NOT EXISTS balls (
    id BIGSERIAL PRIMARY KEY,
    match_id TEXT NOT NULL,
    seq INT NOT NULL,
    innings INT NOT NULL,
    over_no INT NOT NULL,
    ball_in_over INT NOT NULL,
    batter TEXT NOT NULL,
    non_striker TEXT NOT NULL,
    bowler TEXT NOT NULL,
    runs_bat INT NOT NULL DEFAULT 0,
    extras INT NOT NULL DEFAULT 0,
    extra_type TEXT,
    wicket_type TEXT,
    player_out TEXT,
    commentary TEXT,
    commentary_source TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_balls_match FOREIGN KEY (match_id) REFERENCES matches(id),
    CONSTRAINT uq_balls_match_seq UNIQUE (match_id, seq)
);

CREATE TABLE IF NOT EXISTS predictions (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    match_id TEXT NOT NULL,
    innings INT NOT NULL,
    over_no INT NOT NULL,
    bucket TEXT NOT NULL,
    points INT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_predictions_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_predictions_match FOREIGN KEY (match_id) REFERENCES matches(id),
    CONSTRAINT uq_predictions_user_match_innings_over UNIQUE (user_id, match_id, innings, over_no)
);

CREATE TABLE IF NOT EXISTS chat_messages (
    id BIGSERIAL PRIMARY KEY,
    match_id TEXT NOT NULL,
    user_id BIGINT NOT NULL,
    text TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_chat_match FOREIGN KEY (match_id) REFERENCES matches(id),
    CONSTRAINT fk_chat_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE INDEX IF NOT EXISTS idx_balls_match_seq ON balls(match_id, seq);
