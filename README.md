# Krikbuzz Live

Real-time, mobile-first cricket match centre built with **Java 21 + Spring Boot 3.4**, **PostgreSQL + Flyway**, **Redis**, **plain Spring WebSockets**, and **React + TypeScript + Vite** served behind **Nginx**.

---

## Architecture

```
Browser (React + PWA)
   |
   +-- / , /api/* , /ws (one public URL via Nginx frontend container)
          |
          +--> static SPA (Nginx)
          +--> Spring Boot API container (non-root JRE) --> PostgreSQL (Flyway)
                 |  Simulator (leader lock / single instance) -> BallService (FOR UPDATE) -> Commit
                 |-> AFTER_COMMIT -> Broadcaster (InMemory or Redis Pub/Sub) -> Fans
                 +-> Async Commentary / Summary -> LLM or Template Fallback
                 +-> Chat (Redis/memory 5/10s limit + EN/HI/TE blocklist + LLM)
                 +-> Ask  (LLM/keyword intent -> Fixed DB Query -> Template)
                 |
                 +<-- Redis Pub/Sub + Rate Limiter <--> Optional backend-2 (SIMULATOR_ENABLED=false)
```

### Key Design Decisions
- **Single ball write path (`BallService.record`):** Locks the match row (`SELECT ... FOR UPDATE`), assigns `seq = last_seq + 1`, updates innings totals, scores over-end predictions once, commits, and publishes `BallRecordedEvent` only after commit (`@TransactionalEventListener(AFTER_COMMIT)`).
- **Single-simulator guarantee:** Only one backend instance runs the ball simulator—enforced both via `SIMULATOR_ENABLED` (`backend-2` hardcodes `false`) and a Redis leader lease (`krikbuzz:simulator:leader`) when `BROADCASTER_TYPE=redis`.
- **Gap-free WebSocket replay (`/ws?matchId=&since=`):** Registers the session in `BUFFERING`, replays `seq > since` from PostgreSQL in pages, flushes buffered live balls deduplicated by `seq`, then atomically flips to `LIVE`. Uses `ConcurrentWebSocketSessionDecorator` to drop slow/dead clients without delaying healthy connections.
- **No invented AI numbers:** `AskService` lets the LLM classify only an allowlisted `Intent` JSON (falling back to keyword matching when `LLM_API_KEY` is unset); Java runs fixed DB queries and templates. `CommentaryService` validates outputs against the ball's numbers/player names and runs async only while fans are connected and within a per-minute cap.
- **Client never computes score:** The scoreboard always renders the `score` object delivered by the server on each ball and caches the last scorecard locally for offline PWA viewing.

---

## Setup

### Prerequisites
- **Docker** & **Docker Compose** (to build and run the full `frontend` + `backend` + `postgres` + `redis` stack)
- **Java 21** + **Maven 3.9+** and **Node.js 22+ / npm** (for local dev and unit/contract tests)

### 1. Environment Variables
Copy `.env.example` to `.env` and fill in your values (never commit `.env`):

```bash
cp .env.example .env
```

| Variable | Description | Default / Example |
|---|---|---|
| `APP_PORT` | Public Nginx HTTP port serving UI, `/api`, and `/ws` | `8081` |
| `DB_URL` | PostgreSQL JDBC URL (Compose overrides for `postgres` container) | `jdbc:postgresql://localhost:5432/krikbuzz` |
| `DB_USER` | PostgreSQL username | `postgres` |
| `DB_PASSWORD` | PostgreSQL password | `postgres` |
| `DB_NAME` | Database name | `krikbuzz` |
| `DB_HOST_PORT` | Host port mapped to Postgres container | `5434` |
| `REDIS_HOST_PORT` | Host port mapped to Redis container | `6379` |
| `BACKEND_2_PORT` | Optional host port for `backend-2` under `--profile scale` | `8083` |
| `PORT` | Backend internal HTTP port | `8080` |
| `JWT_SECRET` | HS256 signing secret (>= 32 chars) | *(set your own random string)* |
| `JWT_EXPIRY_MS` | JWT lifetime in milliseconds | `86400000` |
| `ADMIN_EMAIL` | Startup seeded admin email | `admin@krikbuzz.local` |
| `ADMIN_PASSWORD` | Startup seeded admin password | *(set in `.env`; never commit)* |
| `CORS_ALLOWED_ORIGINS` | Allowed HTTP CORS origin patterns | `http://localhost,http://localhost:*,http://127.0.0.1,http://127.0.0.1:*` |
| `WS_ALLOWED_ORIGINS` | Allowed WebSocket origin patterns | `http://localhost,http://localhost:*,http://127.0.0.1,http://127.0.0.1:*` |
| `SIMULATOR_ENABLED` | Enable ball simulator (`false` on secondary replicas) | `true` |
| `SIMULATOR_INTERVAL_MS` | Milliseconds between simulated deliveries | `2500` |
| `BROADCASTER_TYPE` | Fan-out backend (`memory` local default, `redis` in Compose) | `memory` / `redis` |
| `REDIS_URL` | Redis connection URL | `redis://localhost:6379` |
| `LLM_PROVIDER` | LLM provider (`gemini`, `groq`, `openrouter`, `openai`) | `gemini` |
| `LLM_API_KEY` | Optional provider API key (templates/keywords used if blank) | *(empty)* |
| `LLM_MODEL` | Model identifier for the chosen provider | `gemini-3.5-flash-lite` |
| `VAPID_PUBLIC_KEY` | Optional Web Push VAPID public key | *(empty)* |
| `VAPID_PRIVATE_KEY` | Optional Web Push VAPID private key | *(empty)* |
| `VITE_API_BASE` | Frontend API base path | `/api` |

### 2. Run the Full Docker Stack (Recommended)
One Compose file starts **Postgres**, **Redis**, **Backend** (Maven multi-stage build, non-root JRE runtime), and **Frontend** (Node build -> Nginx serving static files and proxying `/api` and `/ws`):

```bash
docker compose up -d --build
```

- Single public URL: `http://localhost:8081` (or your configured `APP_PORT`)
- Nginx serves the React app and proxies `/api/*` and WebSocket upgrades on `/ws` to the internal `backend:8080` service.
- Check health status: `docker compose ps`

#### Scale-Out Mode (Two Backend Instances + Redis Pub/Sub)
To start a second backend replica (`backend-2`) sharing Postgres and Redis with `SIMULATOR_ENABLED=false`:

```bash
docker compose --profile scale up -d --build
```

#### Build Individual Images
```bash
docker build -t krikbuzz-backend:latest ./backend
docker build -t krikbuzz-frontend:latest ./frontend
```

### 3. Local Development (Outside Containers)
```bash
# Start Postgres & Redis only
docker compose up -d postgres redis

# Backend (reads ../.env automatically; override DB_URL to host port if using container Postgres)
cd backend
mvn spring-boot:run

# Frontend (in another terminal; Vite proxies /api and /ws)
cd frontend
npm install
npm run dev
```

---

## Demo Admin Access
An `ADMIN` account is seeded automatically at startup by `AdminSeeder` from your `ADMIN_EMAIL` and `ADMIN_PASSWORD` environment variables.
- Look up your configured `ADMIN_EMAIL` in your local `.env` (or deployment environment settings) and log in at `/login` with the `ADMIN_PASSWORD` you configured there.
- Admin accounts see **Simulate +1 Ball** and **Simulate Over (+6)** buttons in `/matches/:id` and can call `POST /api/matches/demo/simulate`.

---

## How to Test
```bash
# Backend unit, Spotless style check, Testcontainers Postgres contract, and WebSocket replay tests
cd backend && mvn test

# Frontend typecheck, ESLint, Prettier check, Vitest unit/component tests, and production build
cd frontend && npm run check && npx vitest run && npm run build

# 50-client WebSocket load & reconnect replay check against the Nginx stack
node scripts/ws-load-test.mjs --url ws://localhost:8081 --api http://localhost:8081 --admin-email "$ADMIN_EMAIL" --admin-password "$ADMIN_PASSWORD" --clients 50 --balls 6
```

---

## Known Limits
- **In-memory Web Push subscriptions:** Push subscriptions (`PushService`) are stored in memory per backend instance; when scaling horizontally with Redis, push subscriptions would need a Postgres or Redis store to trigger across instances.
- **LLM commentary verification:** Rejects unknown numbers, extra sentences, excessive length, and unknown capitalized player names, but cannot guarantee every descriptive adjective is cricket-accurate.
- **Docker Testcontainers on Docker Engine 29+:** `backend/src/test/resources/docker-java.properties` sets `api.version=1.44` for compatibility with Docker Engine minimum API version requirements.
