# API contract
Paths and fields marked (required) come from the problem statement. Response shapes beyond those are our own choice.
Auth: `Authorization: Bearer <token>`.

| Method and path | Auth | Request | Success |
|---|---|---|---|
| GET /api/health (required) | no | | {"status":"ok"} |
| POST /api/auth/signup (required) | no | {email,password,name} | {token,user:{id,email,name,role}} |
| POST /api/auth/login (required) | no | {email,password} | same |
| GET /api/matches | no | | {"matches":[Match]} |
| GET /api/matches/:id | no | | Match with score, lastSeq, nextPredictableOver |
| GET /api/matches/:id/balls?since=seq | no | | {"balls":[Ball]} all with seq > since, ascending |
| POST /api/matches/:id/predictions | fan | {innings,over,bucket:"0-5"\|"6-10"\|"11+"} | saved prediction |
| GET /api/matches/:id/predictions/me | yes | | {"predictions":[...]} |
| GET /api/matches/:id/leaderboard | no | | {"leaderboard":[{rank,userId,name,points}]} |
| GET /api/matches/:id/chat | no | | {"messages":[...]} last 50 |
| POST /api/matches/:id/chat | yes | {text} | saved message |
| POST /api/matches/:id/ask | yes | {question} | {"answer":"..."} |
| POST /api/matches/:id/simulate | admin | {"balls":1} optional, max 36 | {"balls":[Ball]} |

Errors: 400 invalid, 401 no/bad token, 403 wrong role, 404 unknown, 409 duplicate email / duplicate or locked prediction, 422 chat blocked, 429 rate limited.

## Ball
```json
{"type":"ball","seq":42,"matchId":"demo","innings":1,"over":7,"ballInOver":3,
 "batter":"A","nonStriker":"B","bowler":"C","runsBat":4,"extras":0,"extraType":null,
 "wicket":null,"commentary":null,
 "score":{"runs":61,"wickets":2,"legalBalls":39,"overs":"6.3","runRate":9.38,"target":null}}
```
`over` is 1-based. `ballInOver` is the legal ball number; a wide or no-ball has the number of the ball still to be bowled.

## WebSocket /ws?matchId=demo&since=seq
Server to client types: `ball`, `commentary` {seq,text,source}, `chat` {message}, `leaderboard` {leaderboard}, `summary` {innings,highlights}.
Only `ball` messages are replayed with `since`. Balls in a replay include saved commentary.
