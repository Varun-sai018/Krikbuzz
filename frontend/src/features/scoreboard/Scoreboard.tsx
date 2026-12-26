import { useEffect, useRef, useState } from "react";
import { api } from "../../api/client";
import type { BallData, ConnectionStatus, MatchData, Score } from "../../api/types";
import { announcementForBall, formatBallChip } from "./ballChip";

interface ScoreboardProps {
  match: MatchData;
  score: Score;
  balls: BallData[];
  status: ConnectionStatus;
  lastUpdatedAt?: string | null;
  isAdmin: boolean;
  simulating: boolean;
  onSimulate: (count: number) => void;
}

function urlBase64ToUint8Array(base64String: string): Uint8Array {
  const padding = "=".repeat((4 - (base64String.length % 4)) % 4);
  const base64 = (base64String + padding).replace(/-/g, "+").replace(/_/g, "/");
  const raw = window.atob(base64);
  const output = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; ++i) {
    output[i] = raw.charCodeAt(i);
  }
  return output;
}

export default function Scoreboard({
  match,
  score,
  balls,
  status,
  lastUpdatedAt,
  isAdmin,
  simulating,
  onSimulate,
}: ScoreboardProps) {
  const latestBall = balls[balls.length - 1];
  const currentInnings = latestBall?.innings ?? match.currentInnings;
  const battingTeam = currentInnings % 2 === 1 ? match.teamA : match.teamB;

  const thisOverBalls = latestBall
    ? balls.filter((b) => b.innings === latestBall.innings && b.over === latestBall.over)
    : [];

  const liveAnnouncement = announcementForBall(latestBall);
  const [notifyWickets, setNotifyWickets] = useState(false);
  const lastNotifiedSeqRef = useRef(0);

  useEffect(() => {
    if (
      notifyWickets &&
      latestBall?.wicket &&
      latestBall.seq > lastNotifiedSeqRef.current &&
      typeof Notification !== "undefined" &&
      Notification.permission === "granted"
    ) {
      lastNotifiedSeqRef.current = latestBall.seq;
      new Notification("Wicket!", {
        body: `${latestBall.wicket.playerOut} (${latestBall.wicket.type}) — ${score.runs}/${score.wickets}`,
      });
    }
  }, [latestBall, notifyWickets, score.runs, score.wickets]);

  async function toggleWicketAlerts() {
    if (typeof Notification === "undefined") return;
    if (notifyWickets) {
      setNotifyWickets(false);
      return;
    }
    const perm =
      Notification.permission === "granted" ? "granted" : await Notification.requestPermission();
    if (perm !== "granted") return;

    setNotifyWickets(true);
    try {
      const vapid = await api.get<{ enabled: boolean; publicKey: string | null }>(
        "/push/vapid-public-key"
      );
      if (vapid.enabled && vapid.publicKey && "serviceWorker" in navigator) {
        const reg = await navigator.serviceWorker.ready;
        const sub = await reg.pushManager.subscribe({
          userVisibleOnly: true,
          applicationServerKey: urlBase64ToUint8Array(vapid.publicKey) as unknown as BufferSource,
        });
        await api.post("/push/subscribe", {
          matchId: match.id,
          endpoint: sub.endpoint,
          keys: sub.toJSON().keys ?? {},
        });
      }
    } catch {
      // Fall back to live WebSocket Notification when VAPID or auth is absent
    }
  }

  const statusClass =
    status === "Live"
      ? "status-badge status-live"
      : status === "Reconnecting"
        ? "status-badge status-reconnecting"
        : "status-badge status-offline";

  const formattedUpdated = lastUpdatedAt
    ? new Date(lastUpdatedAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })
    : "";

  return (
    <section className="scoreboard" aria-label="Live scoreboard">
      <div className="sr-only" aria-live="polite" aria-atomic="true">
        {liveAnnouncement}
      </div>

      <div className="scoreboard-top">
        <div className="match-title-row">
          <h1 className="match-teams">
            {match.teamA} <span className="vs">vs</span> {match.teamB}
          </h1>
          <span className={statusClass} role="status">
            <span className="status-dot" aria-hidden="true" />
            {status === "Offline" && formattedUpdated
              ? `Offline, last updated at ${formattedUpdated}`
              : status}
          </span>
        </div>

        <div className="score-main">
          <div>
            <div className="batting-label">
              {battingTeam} · Innings {currentInnings}
            </div>
            <div className="score-figure">
              {score.runs}/{score.wickets}
              <span className="overs-figure"> ({score.overs} ov)</span>
            </div>
          </div>
          <div className="score-meta">
            <div className="meta-item">
              <span className="meta-label">CRR</span>
              <span className="meta-val">{score.runRate.toFixed(2)}</span>
            </div>
            {score.target !== null && (
              <div className="meta-item">
                <span className="meta-label">Target</span>
                <span className="meta-val">{score.target}</span>
              </div>
            )}
          </div>
        </div>

        {latestBall && (
          <div className="players-row">
            <span>
              Batters: <strong>{latestBall.batter}*</strong>, {latestBall.nonStriker}
            </span>
            <span>
              Bowler: <strong>{latestBall.bowler}</strong>
            </span>
          </div>
        )}

        <div className="scoreboard-footer">
          <div className="this-over-row">
            <span className="this-over-label">
              {latestBall ? `Over ${latestBall.over}:` : "Waiting for first ball"}
            </span>
            <div className="chips-list">
              {thisOverBalls.map((b, idx) => {
                const chip = formatBallChip(b);
                const isLatest = idx === thisOverBalls.length - 1;
                return (
                  <span
                    key={b.seq}
                    className={`${chip.className}${isLatest ? " chip-land" : ""}`}
                    title={chip.description}
                    aria-label={chip.description}
                  >
                    {chip.label}
                  </span>
                );
              })}
            </div>
          </div>

          <div className="admin-controls">
            {typeof Notification !== "undefined" && (
              <button
                type="button"
                className="btn-sim"
                onClick={toggleWicketAlerts}
                aria-pressed={notifyWickets}
              >
                {notifyWickets ? "Wicket Alerts: On" : "Notify Wickets"}
              </button>
            )}
            {isAdmin && (
              <>
                <button
                  type="button"
                  className="btn-sim"
                  disabled={simulating}
                  onClick={() => onSimulate(1)}
                >
                  {simulating ? "Simulating..." : "Simulate +1 Ball"}
                </button>
                <button
                  type="button"
                  className="btn-sim"
                  disabled={simulating}
                  onClick={() => onSimulate(6)}
                >
                  Simulate Over (+6)
                </button>
              </>
            )}
          </div>
        </div>
      </div>
    </section>
  );
}
