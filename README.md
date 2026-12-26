# Krikbuzz Live

Real-time, mobile-first cricket match centre built with **Java 21 + Spring Boot 3.4**, **PostgreSQL + Flyway**, **plain Spring WebSockets**, and **React + TypeScript + Vite**.

---

## Architecture

```
Browser (React + PWA) --REST--> Spring Boot API --> PostgreSQL (Flyway)
         ^                        |  MatchTicker -> BallService (FOR UPDATE) -> Commit
         +-------WebSocket--------+                   |-> AFTER_COMMIT -> Broadcaster -> Fans
         |        (/ws)           |                   +-> Async Commentary / Summary -> LLM or Template
         |                        +-> Chat (5/10s limit + EN/HI/TE blocklist + LLM)
         |                        +-> Ask  (LLM/keyword intent -> Fixed DB Query -> Template)
         +------------------------+
                     (Optional G1) Broadcaster <-> Redis Pub/Sub <-> Instance 2
```

### Key Design Decisions
- **Single ball write path (`BallService.record`):** Locks the match row (`SELECT ... FOR UPDATE`), assigns `seq = last_seq + 1`, updates innings totals, scores over-end predictions once, commits, and publishes `BallRecordedEvent` only after commit (`@TransactionalEventListener(AFTER_COMMIT)`).
- **Gap-free WebSocket replay (`/ws?matchId=&since=`):** Registers the session in `BUFFERING`, replays `seq > since` from PostgreSQL in pages, flushes buffered live balls deduplicated by `seq`, then atomically flips to `LIVE`. Uses `ConcurrentWebSocketSessionDecorator` to drop slow/dead clients without delaying healthy connections.
- **No invented AI numbers:** `AskService` lets the LLM classify only an allowlisted `Intent` JSON (falling back to keyword matching when `LLM_API_KEY` is unset); Java runs fixed DB queries and templates. `CommentaryService` validates outputs against the ball's numbers/player names and runs async only while fans are connected and within a per-minute cap.
- **Client never computes score:** The scoreboard always renders the `score` object delivered by the server on each ball and caches the last scorecard locally for offline PWA viewing.

---

## Setup

### Prerequisites
- **Java 21** and **Maven 3.9+**
- **Node.js 20+ / LTS** and **npm**
- **Docker** (for `docker-compose` PostgreSQL/Redis and Testcontainers)

### 1. Environment Variables
Copy `.env.example` to `.env` and fill in your values (never commit `.env`):

```bash
cp .env.example .env
```

| Variable | Description | Default / Example |
|---|---|---|
| `DB_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/krikbuzz` |
| `DB_USER` | PostgreSQL username | `postgres` |
| `DB_PASSWORD` | PostgreSQL password | `postgres` |
| `DB_NAME` | Database name (used by `docker-compose`) | `krikbuzz` |
| `PORT` | Backend HTTP port | `8080` |
| `JWT_SECRET` | HS256 signing secret (>= 32 chars) | *(set your own random string)* |
| `JWT_EXPIRY_MS` | JWT lifetime in milliseconds | `86400000` |
| `ADMIN_EMAIL` | Startup seeded admin email | `admin@krikbuzz.local` |
| `ADMIN_PASSWORD` | Startup seeded admin password | *(set in `.env`; never commit)* |
| `SIMULATOR_ENABLED` | Enable 2.5s ball simulator (set `false` on secondary instances) | `true` |
| `BROADCASTER_TYPE` | WebSocket fan-out backend (`memory` or `redis`) | `memory` |
| `REDIS_URL` | Redis URL when `BROADCASTER_TYPE=redis` | `redis://localhost:6379` |
| `LLM_PROVIDER` | LLM provider (`gemini`) | `gemini` |
| `LLM_API_KEY` | Optional Gemini API key (templates/keywords used if blank) | *(empty)* |
| `LLM_MODEL` | Gemini model ID | `gemini-1.5-flash` |
| `VAPID_PUBLIC_KEY` | Optional Web Push VAPID public key | *(empty)* |
| `VAPID_PRIVATE_KEY` | Optional Web Push VAPID private key | *(empty)* |
| `VITE_API_BASE` | Frontend API base path | `/api` |

### 2. Start PostgreSQL & App Locally
```bash
# Optional: start Postgres via Docker Compose
docker compose up -d

# Backend (reads ../.env automatically)
cd backend
mvn spring-boot:run

# Frontend (in another terminal; proxies /api and /ws)
cd frontend
npm install
npm run dev
```

### 3. Docker Images & Docker Compose

- **Single-container full app (default, with Postgres + Redis):**
  ```bash
  docker compose up -d --build
  # App serves React UI, /api, and /ws on http://localhost:8081 (configurable via APP_PORT)
  ```

- **Build all images individually (all-in-one, backend, frontend):**
  ```bash
  docker build -t krikbuzz-live:latest .
  docker build -t krikbuzz-backend:latest ./backend
  docker build -t krikbuzz-frontend:latest ./frontend
  ```

- **Optional split-container mode (Nginx frontend + Spring Boot backend):**
  ```bash
  docker compose --profile split up -d --build
  ```

---

## Demo Admin Access
An `ADMIN` account is seeded automatically at startup by `AdminSeeder` from your `ADMIN_EMAIL` and `ADMIN_PASSWORD` environment variables.
- Look up your configured `ADMIN_EMAIL` in your local `.env` (or deployment environment settings) and log in at `/login` with the `ADMIN_PASSWORD` you configured there.
- Admin accounts see **Simulate +1 Ball** and **Simulate Over (+6)** buttons in `/matches/:id` and can call `POST /api/matches/demo/simulate`.

---

## How to Test
```bash
# Backend unit, Testcontainers Postgres contract, and WebSocket replay tests
cd backend && mvn test

# Frontend unit & component tests (Vitest + Testing Library) and production build
cd frontend && npx vitest run && npm run build

# 50-client WebSocket load & reconnect replay check against a running backend
node scripts/ws-load-test.mjs --url ws://localhost:8080 --api http://localhost:8080 --admin-email "$ADMIN_EMAIL" --admin-password "$ADMIN_PASSWORD" --clients 50 --balls 6
```

---

## Known Limits
- **In-memory rate limiting & push subscriptions by default:** `SlidingWindowRateLimiter`, `AskService` rate windows, and Web Push subscriptions are held in memory unless backed by Redis/Postgres across multiple replicas.
- **Redis scale-out (`G1`):** When running two instances with `BROADCASTER_TYPE=redis`, set `SIMULATOR_ENABLED=false` on the second instance so only one simulator writes to PostgreSQL.
- **LLM commentary verification:** Rejects unknown numbers, extra sentences, excessive length, and unknown capitalized player names, but cannot guarantee every descriptive adjective is cricket-accurate.
- **Docker Testcontainers on Docker Engine 29+:** `backend/src/test/resources/docker-java.properties` sets `api.version=1.44` for compatibility with Docker Engine minimum API version requirements.
