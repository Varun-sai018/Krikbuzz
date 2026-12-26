# Krikbuzz Live — System Architecture

## 1. Overview & Runtime Topology

Krikbuzz Live is a mobile-first real-time cricket match centre split cleanly into four containerized services orchestrated by `docker-compose.yml`:

```
Browser (React 18 + TypeScript SPA + PWA Service Worker)
   |
   +--> http://localhost:8081  [frontend: Nginx 1.27 Alpine]
           |-- / , /assets/* , /sw.js , SPA routes --> static bundle
           |-- /api/* --> proxy_pass http://backend:8080
           |-- /ws    --> proxy_pass http://backend:8080 (HTTP Upgrade + Connection)
                            |
                            v
                 [backend: Spring Boot 3.4 / Java 21 non-root]
                   |-- PostgreSQL 16 + Flyway (users, matches, innings, balls, predictions, chat_messages, push_subscriptions)
                   |-- Redis 7 (Pub/Sub fan-out, shared Lua sliding-window rate limiter, simulator leader lease)
                   +-- External LLM API (Gemini / Groq / OpenRouter / OpenAI via LlmClient)
```

- **Single public URL:** Nginx serves static frontend assets and proxies `/api/` and `/ws` to `backend:8080`, eliminating cross-origin setup issues.
- **Scale-out (`--profile scale`):** Starting `backend-2` sets `SIMULATOR_ENABLED=false` while sharing PostgreSQL and Redis Pub/Sub so WebSocket clients connected to either instance receive every event.

---

## 2. Backend Modular Monolith (`com.krikbuzz`)

Each feature lives in its own package with explicit `controller/`, `service/`, `repository/`, `entity/`, and `dto/` layers:

| Package | Responsibilities |
|---|---|
| `auth` | BCrypt signup/login (`AuthController`, `AuthService`), HS256 JWT (`JwtService`, `JwtAuthFilter` validating user existence), startup `AdminSeeder`, stateless security rules (`SecurityConfig`). |
| `match` | Match/innings/ball storage and endpoints (`MatchController`, `SimulateController`, `BallService`, `MatchStateService`, `MatchTicker`, `MatchSeeder`). |
| `simulator` | Background daemon (`Simulator`) ticking `demo` every 2500 ms with a single-leader Redis lease (`krikbuzz:simulator:leader`) when Redis broadcasting is active. |
| `realtime` | Plain Spring WebSocket handler (`MatchWebSocketHandler`), atomic session state machine (`WebSocketSessionHub`), `Broadcaster` abstraction (`InMemoryBroadcaster`, `RedisBroadcaster`), and `@TransactionalEventListener(AFTER_COMMIT)` listener (`RealtimeBroadcastListener`). |
| `prediction` | Over-run bucket predictions (`0-5`, `6-10`, `11+`), pessimistic match row lock checks (`PredictionService`), and leaderboard aggregation. |
| `chat` | Real-time match chat, sliding-window 5/10 s limiter, EN/HI/TE romanised blocklist + prompt-delimited LLM `Moderator` (`ChatService`). |
| `ai` | Non-blocking async commentary (`CommentaryService`), intent-only "Ask the match" (`AskService`), innings highlights (`InningsSummaryService`), and provider-agnostic `LlmClient` (`GeminiLlmClient`). |
| `push` | VAPID public key endpoint and ES256-signed browser push subscription management (`PushController`, `PushService`). |
| `common` | Typed configuration properties (`AppProperties`), contract constants (`CricketConstants`), `GlobalExceptionHandler` (`{"error":{"code","message"}}`), and `RateLimiter` implementations (`InMemorySlidingWindowRateLimiter`, `RedisSlidingWindowRateLimiter`). |

---

## 3. Core Pipelines & Guarantees

### Single Ball Write Path (`BallService.record`)
1. Opens a database transaction and locks the target match row (`SELECT ... FOR UPDATE` via `MatchRepository.lockById`).
2. Assigns strictly sequential `seq = match.getLastSeq() + 1`, inserts the `Ball`, and updates `Innings` totals (`runs`, `wickets`, `legalBalls`) using integer overs math (`legalBalls / 6` . `legalBalls % 6`).
3. If the delivery completes an over (or ends the innings), scores unscored predictions for that `(matchId, innings, overNo)` once (`10` exact, `3` adjacent, `0` otherwise).
4. Commits to PostgreSQL, then triggers `RealtimeBroadcastListener.onBallCommitted` strictly **`AFTER_COMMIT`** so clients never receive uncommitted state.

### Gap-Free WebSocket Replay (`/ws?matchId=demo&since=<seq>`)
1. New sessions connect under `WebSocketSessionHub` in **`BUFFERING`** state so any live arrivals queue per session.
2. Missed persisted balls (`seq > since`) are queried from PostgreSQL in ordered pages and written sequentially.
3. The session queue is flushed while deduplicating any `seq` already sent from the DB replay.
4. Under the session's lock, state switches atomically to **`LIVE`**. `ConcurrentWebSocketSessionDecorator` isolates send buffers and drops slow/dead sockets without blocking healthy fans.

### Grounded AI Design
- **Ask the match:** The LLM only classifies an allowlisted `Intent` JSON (`SCORE`, `RUN_RATE`, `TOP_SCORER`, `PLAYER_RUNS`, `BEST_BOWLER`, `WICKETS`, `LAST_OVER`, `TARGET`, `FALL_OF_WICKETS`, `UNSUPPORTED`). Java runs deterministic database queries and fills fixed templates. If the LLM fails or is unconfigured, `keywordClassify` resolves the same intents.
- **Live Commentary & Innings Summary:** Execute asynchronously on `@Async("commentaryExecutor")` after commit, capped per minute (`llm.commentary-max-per-minute`) and active only while subscribers are connected (`Broadcaster.hasSubscribers`). Outputs are validated against known numbers and ball players, falling back cleanly to templates on timeout, quota exhaustion, or invalid output.

---

## 4. Walkthrough Questions

1. **How does a reconnecting fan get missed balls?**  
   The frontend (`useMatchSocket`) tracks the highest monotonically increasing `seq` received and reconnects to `/ws?matchId=demo&since=<lastSeq>` with exponential backoff + jitter (and on `online` / visibility events). On the server, `WebSocketSessionHub` places the session into `BUFFERING` first, streams `seq > since` from PostgreSQL, flushes queued arrivals skipping duplicate `seq` values, and atomically flips to `LIVE`.
2. **How do you stop the AI from inventing stats?**  
   `AskService` forbids the LLM from generating SQL or prose answers—it only outputs `{intent, player}` while Java reads PostgreSQL directly. `CommentaryService` and `InningsSummaryService` validate LLM text with regex guards rejecting unknown digits, extra sentences, excessive length, or unrecognised player names, substituting a template if any check fails.
3. **What breaks first at 100,000 fans?**
   - **WebSocket fan-out & memory per replica:** Serializing once helps, but pushing every 2.5 s ball and chat frame across 100k open sockets on one JVM saturates file descriptors/outbound bandwidth. Scale behind Nginx/L7 WS proxies using `BROADCASTER_TYPE=redis` (or dedicated fan-out edge workers).
   - **Reconnect replay storms & match-row write lock:** Simultaneous `since=` reconnect queries and over-break prediction bursts contend on PostgreSQL. Mitigate with Redis caching of the recent ball tail (`N` balls), jittered client backoff, and read replicas / prediction write batching.
   - **Chat fan-out volume & LLM rate quotas:** Unthrottled chat scales as viewers x message rate and hits external LLM limits; mitigate with Redis-backed sharded rooms, local blocklist filtering first, and LLM rate caps.
