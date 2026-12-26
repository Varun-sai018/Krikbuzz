import { useRef, useState } from "react";
import { useParams } from "react-router-dom";
import { api } from "../api/client";
import { getUser } from "../api/auth";
import BallFeed from "../features/feed/BallFeed";
import LeaderboardPanel from "../features/leaderboard/LeaderboardPanel";
import PredictPanel from "../features/predictions/PredictPanel";
import Scoreboard from "../features/scoreboard/Scoreboard";
import { useMatchSocket } from "../realtime/useMatchSocket";
import ChatPanel from "../features/chat/ChatPanel";
import AskPanel from "../features/ask/AskPanel";

type TabId = "live" | "predict" | "leaderboard" | "chat" | "ask";

const TABS: Array<{ id: TabId; label: string }> = [
  { id: "live", label: "Live" },
  { id: "predict", label: "Predict" },
  { id: "leaderboard", label: "Leaderboard" },
  { id: "chat", label: "Chat" },
  { id: "ask", label: "Ask" },
];

export default function MatchCentre() {
  const { id } = useParams<{ id: string }>();
  const user = getUser();
  const isAdmin = user?.role === "ADMIN";

  const {
    match,
    balls,
    visibleBalls,
    hasOlder,
    loadOlder,
    score,
    nextPredictableOver,
    leaderboard,
    incomingChat,
    summary,
    lastUpdatedAt,
    status,
    loading,
    error,
    retry,
    refreshMatchMeta,
  } = useMatchSocket(id);

  const [activeTab, setActiveTab] = useState<TabId>("live");
  const [simulating, setSimulating] = useState(false);
  const [simError, setSimError] = useState("");
  const tabRefs = useRef<Array<HTMLButtonElement | null>>([]);

  async function handleSimulate(count: number) {
    if (!id) return;
    setSimError("");
    setSimulating(true);
    try {
      await api.post(`/matches/${encodeURIComponent(id)}/simulate`, { balls: count });
    } catch (err: any) {
      setSimError(err?.message || "Failed to simulate balls");
    } finally {
      setSimulating(false);
    }
  }

  function handleTabKeyDown(e: React.KeyboardEvent, idx: number) {
    let nextIdx = idx;
    if (e.key === "ArrowRight") nextIdx = (idx + 1) % TABS.length;
    else if (e.key === "ArrowLeft") nextIdx = (idx - 1 + TABS.length) % TABS.length;
    else if (e.key === "Home") nextIdx = 0;
    else if (e.key === "End") nextIdx = TABS.length - 1;
    else return;

    e.preventDefault();
    setActiveTab(TABS[nextIdx].id);
    tabRefs.current[nextIdx]?.focus();
  }

  if (loading) {
    return (
      <div className="page">
        <div className="skeleton-scoreboard" aria-label="Loading match" />
        <div className="skeleton-box" />
        <div className="skeleton-box" />
      </div>
    );
  }

  if (error || !match || !score) {
    return (
      <div className="page">
        <div className="alert alert-error">
          <span>{error || "Match not found"}</span>
          <button type="button" className="btn-secondary" onClick={retry}>
            Retry
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="match-centre">
      <Scoreboard
        match={match}
        score={score}
        balls={balls}
        status={status}
        lastUpdatedAt={lastUpdatedAt}
        isAdmin={isAdmin}
        simulating={simulating}
        onSimulate={handleSimulate}
      />

      {summary && (
        <div className="page-pad-x">
          <section className="card summary-banner" aria-label={`Innings ${summary.innings} summary`}>
            <h2>Innings {summary.innings} Highlights</h2>
            <ul>
              {summary.highlights.map((h, i) => (
                <li key={i}>{h}</li>
              ))}
            </ul>
          </section>
        </div>
      )}

      {simError && (
        <div className="page-pad-x">
          <p className="alert alert-error" role="alert">
            {simError}
          </p>
        </div>
      )}

      <div className="centre-body">
        <div className="tabs-bar" role="tablist" aria-label="Match sections">
          {TABS.map((t, idx) => {
            const selected = activeTab === t.id;
            return (
              <button
                key={t.id}
                ref={(el) => {
                  tabRefs.current[idx] = el;
                }}
                type="button"
                role="tab"
                id={`tab-${t.id}`}
                aria-selected={selected}
                aria-controls={`panel-${t.id}`}
                tabIndex={selected ? 0 : -1}
                className={`tab-btn${selected ? " tab-active" : ""}`}
                onClick={() => setActiveTab(t.id)}
                onKeyDown={(e) => handleTabKeyDown(e, idx)}
              >
                {t.label}
              </button>
            );
          })}
        </div>

        <div className="centre-grid">
          <div className="centre-main">
            <div
              role="tabpanel"
              id={`panel-${activeTab}`}
              aria-labelledby={`tab-${activeTab}`}
            >
              {activeTab === "live" && (
                <BallFeed
                  balls={visibleBalls}
                  hasOlder={hasOlder}
                  onLoadOlder={loadOlder}
                />
              )}
              {activeTab === "predict" && (
                <PredictPanel
                  matchId={match.id}
                  nextOver={nextPredictableOver}
                  onRefreshMatch={refreshMatchMeta}
                />
              )}
              {activeTab === "leaderboard" && (
                <LeaderboardPanel
                  matchId={match.id}
                  liveLeaderboard={leaderboard}
                />
              )}
              {activeTab === "chat" && match && (
                <ChatPanel matchId={match.id} incomingMessage={incomingChat} />
              )}
              {activeTab === "ask" && match && (
                <AskPanel matchId={match.id} />
              )}
            </div>
          </div>

          <aside className="centre-sidebar" aria-label="Quick predictions and standings">
            <PredictPanel
              matchId={match.id}
              nextOver={nextPredictableOver}
              onRefreshMatch={refreshMatchMeta}
            />
            <LeaderboardPanel
              matchId={match.id}
              liveLeaderboard={leaderboard}
            />
          </aside>
        </div>
      </div>
    </div>
  );
}
