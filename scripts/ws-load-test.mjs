// Load script: 50 WebSocket clients + reconnect replay verification (Phase 3)
// Usage: node scripts/ws-load-test.mjs --url ws://localhost:8081 --api http://localhost:8081 --admin-email admin@krikbuzz.local --admin-password ... --balls 6 --clients 50

const args = new Map();
for (let i = 2; i < process.argv.length; i += 2) {
  args.set(process.argv[i], process.argv[i + 1]);
}

const wsBase = (args.get("--url") || "ws://localhost:8081").replace(/\/$/, "");
const apiBase = (args.get("--api") || "http://localhost:8081").replace(/\/$/, "");
const matchId = args.get("--match") || "demo";
const clientCount = Number(args.get("--clients") || 50);
const simBalls = Number(args.get("--balls") || 6);
const adminEmail = args.get("--admin-email") || process.env.ADMIN_EMAIL || "";
const adminPassword = args.get("--admin-password") || process.env.ADMIN_PASSWORD || "";

async function jsonReq(url, opts = {}) {
  const res = await fetch(url, opts);
  const body = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(`${url} -> ${res.status}: ${JSON.stringify(body)}`);
  }
  return body;
}

function connectClient(since, targetSeqs, receivedAtBySeq) {
  return new Promise((resolve, reject) => {
    const qs = since != null ? `matchId=${encodeURIComponent(matchId)}&since=${since}` : `matchId=${encodeURIComponent(matchId)}`;
    const ws = new WebSocket(`${wsBase}/ws?${qs}`);
    const received = new Set();
    const duplicates = [];

    const timer = setTimeout(() => {
      reject(new Error(`WebSocket connect timeout`));
    }, 10000);

    ws.addEventListener("open", () => {
      clearTimeout(timer);
      resolve({ ws, received, duplicates });
    });

    ws.addEventListener("error", (err) => {
      clearTimeout(timer);
      reject(new Error(`WebSocket error: ${err?.message || "connection failed"}`));
    });

    ws.addEventListener("message", (ev) => {
      const msg = JSON.parse(ev.data);
      if (msg.type === "ball") {
        if (received.has(msg.seq)) {
          duplicates.push(msg.seq);
        } else {
          received.add(msg.seq);
          receivedAtBySeq(msg.seq, Date.now());
        }
      }
    });
  });
}

async function main() {
  const match = await jsonReq(`${apiBase}/api/matches/${matchId}`);
  const startSeq = match.lastSeq ?? 0;

  let token = null;
  if (adminEmail && adminPassword) {
    const auth = await jsonReq(`${apiBase}/api/auth/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email: adminEmail, password: adminPassword }),
    });
    token = auth.token;
  }

  const clientData = [];
  const arrivalDelays = [];
  const simSentAt = new Map();

  // Connect 50 clients (40 live from startSeq, 10 reconnecting from max(0, startSeq - 3))
  const replayStart = Math.max(0, startSeq - 3);
  const connects = [];
  for (let i = 0; i < clientCount; i++) {
    const since = i < 10 ? replayStart : startSeq;
    const entry = { id: i, since, arrivals: new Map() };
    clientData.push(entry);
    connects.push(
      connectClient(since, null, (seq, ts) => {
        entry.arrivals.set(seq, ts);
      }).then((c) => {
        entry.conn = c;
      })
    );
  }

  await Promise.all(connects);
  console.log(`Connected ${clientCount} clients to ${wsBase}/ws (startSeq=${startSeq}, 10 reconnecting from since=${replayStart})`);

  // Give replay clients a brief moment to settle before triggering balls
  await new Promise((r) => setTimeout(r, 300));

  let expectedNewSeqs = [];
  if (token) {
    const t0 = Date.now();
    const res = await jsonReq(`${apiBase}/api/matches/${matchId}/simulate`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify({ balls: simBalls }),
    });
    const tDone = Date.now();
    for (const b of res.balls) {
      expectedNewSeqs.push(b.seq);
      // Record conservative baseline send timestamp
      simSentAt.set(b.seq, t0);
    }
    console.log(`Simulated ${res.balls.length} balls (seq ${expectedNewSeqs[0]}..${expectedNewSeqs[expectedNewSeqs.length - 1]}) in ${tDone - t0}ms`);
  } else {
    console.log("No admin credentials provided; waiting 8s for simulator balls...");
    await new Promise((r) => setTimeout(r, 8000));
    const latest = await jsonReq(`${apiBase}/api/matches/${matchId}`);
    for (let s = startSeq + 1; s <= latest.lastSeq; s++) {
      expectedNewSeqs.push(s);
    }
  }

  // Wait up to 3s for all clients to receive expectedNewSeqs
  const deadline = Date.now() + 3000;
  while (Date.now() < deadline) {
    const allDone = clientData.every((c) =>
      expectedNewSeqs.every((s) => c.conn.received.has(s))
    );
    if (allDone) break;
    await new Promise((r) => setTimeout(r, 50));
  }

  let missingCount = 0;
  let duplicateCount = 0;
  const delays = [];

  for (const c of clientData) {
    duplicateCount += c.conn.duplicates.length;
    const expectedForClient = [];
    for (let s = c.since + 1; s <= (expectedNewSeqs[expectedNewSeqs.length - 1] ?? startSeq); s++) {
      expectedForClient.push(s);
    }
    for (const s of expectedForClient) {
      if (!c.conn.received.has(s)) {
        missingCount++;
      } else if (simSentAt.has(s)) {
        const delay = Math.max(0, c.arrivals.get(s) - simSentAt.get(s));
        delays.push(delay);
      }
    }
    c.conn.ws.close();
  }

  delays.sort((a, b) => a - b);
  const p95DelayMs = delays.length ? delays[Math.min(delays.length - 1, Math.floor(delays.length * 0.95))] : 0;
  const maxDelayMs = delays.length ? delays[delays.length - 1] : 0;

  console.log(JSON.stringify({
    clients: clientCount,
    simulatedBalls: expectedNewSeqs.length,
    missingSeq: missingCount,
    duplicateSeq: duplicateCount,
    p95DelayMs,
    maxDelayMs,
  }, null, 2));

  if (missingCount > 0 || duplicateCount > 0 || expectedNewSeqs.length === 0) {
    process.exit(1);
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
