# Walkthrough preparation

**How does a reconnecting fan get missed balls?**
Every ball has a per-match increasing seq stored in Postgres. The client remembers the last seq and reconnects with since=seq. The server first starts buffering live balls for that session, sends the missed ones from the database, then flushes the buffer without duplicates.

**How do you stop the AI from inventing stats?**
For Ask, the LLM only chooses which question type it is. Java queries the database and writes the answer. For commentary, the LLM sees one ball, and its output is checked for unknown numbers and names; a template replaces bad output. Limit: a check like this cannot prove every descriptive word is true.

**What breaks first at 100,000 fans?** (estimates to verify by load testing)
1. WebSocket fan-out on one instance: each ball means 100,000 sends, plus memory and network. Fix: several instances with Redis pub/sub and a load balancer.
2. Reconnect storms: many replay queries at once. Fix: cache recent balls, add backoff with jitter.
3. Chat: messages times viewers grows very fast. Fix: batch, sample or shard chat rooms.
4. Database pool under predictions at over breaks, especially with the match row lock. Fix: lock state in Redis, queued writes.
5. LLM quota for moderation and Ask. Fix: cache, limits, local filter first.

Before the walkthrough, read the code for the ball pipeline, the replay logic and the Ask module yourself.
