# Problem statement: Krikbuzz Live (Full Stack Developer, Build)

India watches cricket on its phone. Millions of fans open the same screen at once: the score must update in under a second for everyone, a fan who loses network must catch up without missing a ball, and the app should feel alive with commentary, predictions and chat. Build a real-time match centre a fan would keep open through a match.

## Architecture expected
- Web client (mobile-first): live scoreboard, ball-by-ball feed, predictions, leaderboard, fan chat, "Ask the match".
- API (auth, matches, predictions, chat, ask) and a WebSocket hub that fans out every ball to every connected fan.
- A ball simulator (you build it) that drives an always-live demo match with id `demo`, at least one ball every 3 seconds, looping forever.
- Persistent storage for users, balls, predictions and chat. An LLM for commentary, Q&A and moderation (Gemini, Groq, OpenRouter, Bedrock...).

Tech stack: any. Suggested: Next.js or React; Node, Python or Java (Spring Boot); Postgres or MongoDB; WebSockets; Redis for pub/sub if you scale out.

## Required contract (tests use it)
- GET /api/health -> {"status":"ok"}
- POST /api/auth/signup {email,password,name} and POST /api/auth/login {email,password} -> {"token":"...","user":{...}}. Bearer token auth.
- GET /api/matches; GET /api/matches/:id/balls?since=<seq> -> {"balls":[...]} every ball after seq.
- WebSocket at /ws?matchId=<id>&since=<seq>; every ball is a JSON message with "type":"ball" and an increasing integer "seq".
- POST /api/matches/:id/predictions {innings, over, bucket} with bucket 0-5, 6-10 or 11+.
- GET /api/matches/:id/leaderboard; POST /api/matches/:id/chat {text}; POST /api/matches/:id/ask {question} -> {"answer":"..."}.
- POST /api/matches/:id/simulate is admin only.

## Mandatory
- M1 Auth and roles: sign up and log in; roles fan and admin enforced on the server.
- M2 Live feed: every delivery stored with a sequence number; runs, wickets, overs (legal balls only) and run rate, correct to the ball.
- M3 Realtime: fan-out to every fan of a match within 1 second; a reconnecting client sends its last seq and gets every missed ball, in order, before live ones.
- M4 Predictions: before each over, fans predict the runs bucket for the next over. Locked when the over starts, one per fan per over, scored after the over (10 for the right bucket, 3 for the next one), live leaderboard.
- M5 Fan chat: realtime per match, rate limit (5 messages per 10 seconds), AI moderation that blocks abuse (HTTP 422).
- M6 AI: (a) one line of AI commentary for every ball, from the ball data only, never blocking the live feed; (b) "Ask the match" answers questions like "who is the top scorer?" from stored data, never inventing a number, refusing what the data can't answer.
- M7 Product quality: responsive mobile UI, loading, empty and error states, keyboard and screen-reader basics.

## Good to have
- G1 Scale the WebSocket hub across 2 instances with Redis pub/sub.
- G2 AI innings summary with 3 highlights when an innings ends.

## Bonus (+30, working live)
Push notifications for wickets. PWA that works offline for the scorecard. Voice "Ask the match".

## Evaluation
Auth and roles 10; live feed and data model 12; realtime 20 (50 clients on the live link, every ball to every client within 1 s, reconnect replay); predictions and leaderboard 15; fan chat 10; AI features 18; engineering 15 (contract tests, unit tests, docs, commits, UX).

Walkthrough questions: how a reconnecting fan gets missed balls, how you stop the AI from inventing stats, and what breaks first at 100,000 fans.
