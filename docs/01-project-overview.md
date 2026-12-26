# Krikbuzz Live: overview

A real-time, mobile-first cricket match centre with AI. A built-in simulator runs a demo match (id `demo`) forever.

## Stack
- Backend: Java 21, Spring Boot (latest stable), PostgreSQL, Flyway, Spring Security + JWT, plain Spring WebSocket (not STOMP)
- Frontend: React + TypeScript + Vite, React Router, TanStack Query, plain CSS with variables
- Optional: Redis pub/sub (G1)
- LLM: Groq, Gemini or OpenRouter behind one interface, chosen by env variable

## Architecture: modular monolith
One Spring Boot app with clear packages. It is simpler to deploy and debug than microservices, and meets every requirement. Modules talk through interfaces, so the WebSocket hub or AI module can be split out later.

```
Browser (React) --REST--> Spring Boot --> PostgreSQL
       ^                    |  simulator -> ball service -> DB commit
       +------WebSocket-----+                              -> broadcaster -> all fans
                            +-> async AI (commentary, moderation, ask) -> LLM
                            (optional) broadcaster <-> Redis <-> second instance
```

## Deployment
One Docker image: the React build is served by Spring Boot, so `/`, `/api` and `/ws` share one HTTPS URL (no CORS problems). Use a host that does not sleep when idle and supports WebSockets. Keep app and database in the same region. Check current free-tier limits before choosing.

## Evaluation points
Auth 10, live feed 12, realtime 20, predictions 15, chat 10, AI 18, engineering 15, bonus +30.
