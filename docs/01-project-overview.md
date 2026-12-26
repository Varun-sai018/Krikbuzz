# Krikbuzz Live: overview

A real-time, mobile-first cricket match centre with AI. A built-in simulator runs a demo match (id `demo`) forever.

## Stack
- Backend: Java 21, Spring Boot 3.4, PostgreSQL, Flyway, Redis, Spring Security + JWT, plain Spring WebSocket (not STOMP)
- Frontend: React + TypeScript + Vite, React Router, plain CSS with design tokens, served via Nginx
- Optional scale-out: Redis Pub/Sub & Redis sliding-window rate limiter (`BROADCASTER_TYPE=redis`)
- LLM: Gemini, Groq, OpenRouter, or OpenAI behind one `LlmClient` interface, chosen by env variable

## Architecture: modular monolith
One Spring Boot app with clear feature packages (`auth`, `match`, `simulator`, `realtime`, `prediction`, `chat`, `ai`, `push`, `common`). Modules talk through interfaces, so the WebSocket hub or AI module can scale or split cleanly.

```
Browser (React + PWA) -> Nginx (/ , /api , /ws) -> Spring Boot -> PostgreSQL
                                                       |  simulator -> ball service -> DB commit
                                                       +-> AFTER_COMMIT -> broadcaster -> fans
                                                       +-> async AI (commentary, moderation, ask) -> LLM
                                                       (optional) broadcaster <-> Redis <-> backend-2
```

## Deployment
Multi-container Docker Compose stack:
- `frontend`: Node build + Nginx serving the React SPA and proxying `/api` and `/ws` (with WebSocket upgrade headers) so `/`, `/api`, and `/ws` share one public URL.
- `backend`: Maven build + non-root slim Eclipse Temurin Java 21 JRE Alpine image. Only one backend instance runs the simulator (`SIMULATOR_ENABLED` plus Redis leader lease).
- `postgres` & `redis`: stateful services with Docker health checks.

## Evaluation points
Auth 10, live feed 12, realtime 20, predictions 15, chat 10, AI 18, engineering 15, bonus +30.
