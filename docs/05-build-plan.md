# Build plan
| Phase | Work | Done when |
|---|---|---|
| 1 | Project skeleton, Postgres via docker compose, health, auth | contract tests for health and auth pass |
| 2 | Schema, ball service, simulator, match and balls APIs, admin simulate | demo runs; totals equal the sum of stored balls |
| 3 | WebSocket hub with replay, load script | 50 clients get every ball within 1 s; reconnect has no gaps |
| 4 | Frontend: auth, scoreboard, feed, reconnect | works at 360 px; survives turning network off and on |
| 5 | Predictions and leaderboard | late and duplicate give 409; points correct |
| 6 | Chat, rate limit, moderation | 6th message in 10 s gives 429; abuse gives 422 |
| 7 | Commentary and Ask | runs with no LLM key; unanswerable questions are refused |
| 8 | UX, accessibility, README, Dockerfiles & Compose stack, deploy | load test passes on the live URL |
| 9 | Redis scale-out, innings summary | two instances behind a proxy both get every ball |
| 10 | Bonus features | works on the live URL |

README must include: setup, env variables, architecture diagram, how to test, demo admin details (how to get them, not the password), and known limits.
