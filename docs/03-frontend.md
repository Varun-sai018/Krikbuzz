# Frontend specification

## Screens
- `/login`, `/signup`
- `/` match list
- `/matches/:id` match centre: scoreboard stays pinned on top; tabs for Live, Predict, Leaderboard, Chat, Ask
- Admin users also see a "Simulate" button in the match centre

Guests can watch live. Predict, chat and ask need login.

## Structure
`src/api` (typed client, token, errors), `src/realtime` (useMatchSocket), `src/features/{auth,scoreboard,feed,predictions,leaderboard,chat,ask,summary}`, `src/components`, `src/styles`.
Same-origin URLs; Vite proxies `/api` and `/ws` in development. Use wss on HTTPS.

## useMatchSocket (the most important part)
1. Load GET /api/matches/:id (scoreboard + lastSeq) and the recent balls.
2. Connect with since=lastSeq.
3. Keep the highest seq seen; ignore duplicates.
4. On close, reconnect with exponential backoff and jitter (1 s up to 15 s), passing the last seq.
5. Also reconnect on `online` and when the tab becomes visible.
6. If a seq gap appears, reconnect from the last good seq.
7. Show status: Live, Reconnecting, Offline.

The scoreboard comes from the `score` object inside each ball message. The client never adds up runs itself.

## Features
- Scoreboard: teams, runs/wickets, overs, run rate, target, batters, bowler, this over as ball chips.
- Feed: newest first, grouped by over; commentary appears later and fills its line without moving the layout. Render at most about 200 rows, with "Load older".
- Predict: three large bucket buttons for the next over; show locked, submitted and result states. Handle 409.
- Leaderboard: rank, name, points; highlight me.
- Chat: auto-scroll only if already at the bottom; clear messages for 422 (blocked) and 429 (show wait time). Keep the typed text on failure. Render as text, never HTML.
- Ask: input, suggested questions, loading state, answer.

## Design
- Design for 360 px width first, then a two-column layout on desktop.
- Feel of a stadium scoreboard: deep green-blue header, light readable body, one strong colour reserved for wickets; fours and sixes get their own chip styles (with text, not colour alone). Light and dark mode. Tabular figures for scores.
- One motion moment: the ball chip landing. Respect reduced motion.

## Quality (M7)
- Every data view has loading (skeleton), empty and error (with Retry) states.
- Semantic HTML, labelled inputs, visible focus, keyboard-operable tabs.
- aria-live="polite" announces wickets, fours, sixes and over ends, not every ball.
- Touch targets at least 44 px.

## Bonus (only after M1-M7 pass)
1. PWA: cache the app shell and last scorecard; show "Offline, last updated at ...".
2. Voice Ask: browser SpeechRecognition, hidden when unsupported.
3. Wicket push notifications: Web Push with VAPID keys, opt-in button (needs backend subscription endpoint).

## Tests
Vitest + Testing Library: socket merge and dedupe logic, scoreboard, prediction states, chat errors.
