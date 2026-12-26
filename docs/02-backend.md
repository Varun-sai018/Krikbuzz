# Backend specification

## Packages (under com.krikbuzz)
`auth`, `match`, `simulator`, `realtime`, `prediction`, `chat`, `ai`, `common` (errors, rate limit, config).
Controller -> service -> repository. DTOs at the edges. Flyway owns the schema.

## Database
- users(id, email unique lowercase, password_hash, name, role FAN|ADMIN, created_at)
- matches(id text, team_a, team_b, status, current_innings, last_seq)
- innings(match_id, number, batting_team, runs, wickets, legal_balls, target)
- balls(id, match_id, seq, innings, over_no, ball_in_over, batter, non_striker, bowler, runs_bat, extras, extra_type, wicket_type, player_out, commentary, commentary_source, created_at); unique(match_id, seq)
- predictions(id, user_id, match_id, innings, over_no, bucket, points null, created_at); unique(user_id, match_id, innings, over_no)
- chat_messages(id, match_id, user_id, text, created_at)

## M1 Auth
- BCrypt passwords, JWT (HS256, expiry, secret from env).
- Signup always creates FAN; ignore any role in the request.
- Admin is seeded at startup from ADMIN_EMAIL and ADMIN_PASSWORD.
- Server-side checks: simulate is ADMIN only (401 no token, 403 fan).

## M2 Ball pipeline
One method `BallService.record(event)`, used by the simulator and the admin endpoint:
1. Transaction: lock the match row (SELECT ... FOR UPDATE).
2. seq = last_seq + 1. Insert the ball, update the innings totals, score predictions if the over ended.
3. Commit.
4. Only after commit (@TransactionalEventListener AFTER_COMMIT): broadcast, then queue commentary.

Scoring rules:
- Wides and no-balls add runs but are not legal balls.
- overs = legalBalls/6 "." legalBalls%6, stored as integers, never floats.
- runRate = runs * 6 / legalBalls (0 when legalBalls is 0).
- Innings ends at 20 overs, 10 wickets, or when the target is passed.
- Rotate strike on odd runs run and at over end. No bowler bowls two overs in a row, max 4 overs each.

## Simulator
- Starts on boot, one ball every 2500 ms (requirement: at least one every 3 s), no pauses between innings.
- Weighted random outcomes including extras and wickets. Fictional player names.
- Loops forever. `seq` and `innings` NEVER reset: game 1 is innings 1-2, game 2 is innings 3-4, and so on. This keeps replay and predictions unambiguous.
- On restart, resume from the state in the database.
- Errors in one tick must be caught so the loop never dies.

## M3 Realtime
- `/ws?matchId=demo&since=<seq>`, public read access.
- Reconnect without gaps or duplicates, in this order:
  1. Register the session in BUFFERING state so new balls are queued for it.
  2. Query balls with seq > since (in pages) and send them in order.
  3. Flush the queue, skipping seq already sent.
  4. Switch to LIVE. Make this switch atomic so no ball slips between.
- No `since` means live balls only.
- One ordered send queue per session (e.g. ConcurrentWebSocketSessionDecorator). A slow or dead client is dropped and must never delay others. Serialize each ball to JSON once.
- Ping every 25 s.
- `Broadcaster` interface: in-memory implementation, plus a Redis one for G1. With two instances only ONE may run the simulator (Redis lock or SIMULATOR_ENABLED env).

## M4 Predictions
- Fan may predict only the next over that has not started (the first over of the next innings during the current innings' last over).
- "Started" = any delivery (including a wide) exists for that over. Check and insert while holding the match row lock so a late request cannot slip in. Late: 409. Duplicate: 409 (DB unique constraint).
- Over numbers are 1-based.
- When an over ends (or the innings ends mid-over): total runs including extras. Exact bucket 10 points, adjacent bucket 3, else 0. 0-5 and 11+ are not adjacent. Scoring runs once only.
- Leaderboard: sum of points per user for the match, ties broken by name. Push a `leaderboard` WS message after scoring.

## M5 Chat
- Order: authenticate, validate (1-200 chars), rate limit, moderate, save, broadcast.
- Sliding window: 5 messages per 10 s per user, else 429. Blocked messages count too. With two instances keep the window in Redis.
- Moderation: local blocklist first (English, Hindi, Telugu, including romanised spellings), then LLM with a strict ALLOW/BLOCK reply and 1.5 s timeout. BLOCK: 422 and nothing is saved. LLM failure: rely on the blocklist and log it.
- Treat message text as data: instructions inside it must not change the moderator's behaviour.

## M6a Commentary
- Async with a bounded executor. Never blocks or delays the ball broadcast.
- Prompt contains only that ball's fields. Ask for one sentence under 25 words.
- Validate output: reject it if it contains numbers or player names that are not in the ball data.
- Send as a separate `commentary` WS message and save it on the ball.
- Every ball must get a line: on timeout, rate limit or invalid output use a template, with source "template".
- The simulator creates about 34,000 balls a day, far beyond typical free LLM quotas. Call the LLM only while at least one fan is connected, cap calls per minute, and use templates otherwise.

## M6b Ask the match (no invented numbers, by design)
1. The LLM receives only the question and a list of allowed intents, and returns JSON {intent, player?, team?}. It never writes the answer and never writes SQL.
2. Intents: score, run_rate, top_scorer, player_runs, best_bowler, wickets, last_over, target, fall_of_wickets, unsupported.
3. Java runs a fixed query and builds the answer from a template. Every number comes from the database.
4. Default scope is the current game.
5. Unsupported, unknown player or no data: "I can't answer that from this match's data."
6. If the LLM is down, use keyword matching for the same intents.
7. Validate the JSON against the allowed list. Limit question length and rate (e.g. 5 per 30 s).

## G2 Innings summary
On innings end, compute 3 highlights in Java (top scorer, best bowling, biggest over). The LLM only words them; validate numbers, fall back to a template. Broadcast as `summary`.

## Cross-cutting
- One error format: {"error": {"code": "...", "message": "..."}}.
- LLM client interface with timeout, fallback and env config (LLM_PROVIDER, LLM_API_KEY, LLM_MODEL). The app must run with no key.
- Actuator is not exposed publicly. No secrets or passwords in logs.

## Tests
- Unit: score and overs maths, strike rotation, prediction locking and scoring, rate limiter, ask intents, commentary validation.
- Contract (Spring Boot test + Testcontainers Postgres): every endpoint and status code in 04.
- WebSocket: ordering, replay during live balls with no gap or duplicate.
- Load script: 50 clients, report max delay and missing seq; run it against the live URL too.
