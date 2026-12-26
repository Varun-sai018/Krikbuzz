import { useRef, useState } from "react";
import { useParams } from "react-router-dom";
import { api, getErrorMessage } from "../../api/client";
import LoadingSkeleton from "../../components/LoadingSkeleton";
import StatusAlert from "../../components/StatusAlert";
import { useAuth } from "../../hooks/useAuth";
import { useMatchSocket } from "../../hooks/useMatchSocket";
import AskPanel from "../ask/AskPanel";
import ChatPanel from "../chat/ChatPanel";
import BallFeed from "../feed/BallFeed";
import LeaderboardPanel from "../leaderboard/LeaderboardPanel";
import PredictPanel from "../predictions/PredictPanel";
import Scoreboard from "../scoreboard/Scoreboard";
import { formatBallChip } from "../scoreboard/ballChip";
import SummaryBanner from "../summary/SummaryBanner";

type TabId = "live" | "predict" | "leaderboard" | "chat" | "ask";

const TABS: Array<{ id: TabId; label: string }> = [
  { id: "live", label: "Live" },
  { id: "predict", label: "Predict" },
  { id: "leaderboard", label: "Leaderboard" },
  { id: "chat", label: "Chat" },
  { id: "ask", label: "Ask" },
];

export default function MatchCentrePage() {
  const { id } = useParams<{ id: string }>();
  return <MatchCentreContent key={id ?? ""} matchId={id} />;
}

function MatchCentreContent({ matchId }: { matchId: string | undefined }) {
  const user = useAuth();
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
    incomingChats,
    summary,
    dismissSummary,
    lastUpdatedAt,
    status,
    loading,
    error,
    retry,
    refreshMatchMeta,
  } = useMatchSocket(matchId);

  const [activeTab, setActiveTab] = useState<TabId>("live");
  const [simulating, setSimulating] = useState(false);
  const [simError, setSimError] = useState("");
  const tabRefs = useRef<Array<HTMLButtonElement | null>>([]);

  async function handleSimulate(count: number) {
    if (!matchId) return;
    setSimError("");
    setSimulating(true);
    try {
      await api.post(`/matches/${encodeURIComponent(matchId)}/simulate`, { balls: count });
    } catch (err: unknown) {
      setSimError(getErrorMessage(err, "Failed to simulate balls"));
    } finally {
      setSimulating(false);
    }
  }

  function handleTabKeyDown(e: React.KeyboardEvent, idx: number) {
    let nextIdx: number;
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
        <LoadingSkeleton variant="scoreboard" count={2} label="Loading match" />
      </div>
    );
  }

  if (error || !match || !score) {
    return (
      <div className="page">
        <StatusAlert message={error || "Match not found"} onRetry={retry} />
      </div>
    );
  }

  const recentSnapshot = [...balls].slice(-5).reverse();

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

      {status === "Reconnecting" && (
        <div className="page-pad-x">
          <div className="conn-banner conn-reconnecting" role="status">
            Reconnecting to live stream… missed balls will replay automatically.
          </div>
        </div>
      )}

      {summary && <SummaryBanner summary={summary} onDismiss={dismissSummary} />}

      {simError && (
        <div className="page-pad-x">
          <StatusAlert message={simError} />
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
            <div role="tabpanel" id={`panel-${activeTab}`} aria-labelledby={`tab-${activeTab}`}>
              {activeTab === "live" && (
                <BallFeed balls={visibleBalls} hasOlder={hasOlder} onLoadOlder={loadOlder} />
              )}
              {activeTab === "predict" && (
                <PredictPanel
                  matchId={match.id}
                  nextOver={nextPredictableOver}
                  onRefreshMatch={refreshMatchMeta}
                />
              )}
              {activeTab === "leaderboard" && (
                <LeaderboardPanel matchId={match.id} liveLeaderboard={leaderboard} />
              )}
              {activeTab === "chat" && (
                <ChatPanel matchId={match.id} incomingMessages={incomingChats} />
              )}
              {activeTab === "ask" && <AskPanel matchId={match.id} />}
            </div>
          </div>

          <aside className="centre-sidebar" aria-label="Quick predictions and standings">
            {(activeTab === "predict" || activeTab === "leaderboard") && (
              <section className="card">
                <div className="sidebar-head">
                  <h2>Recent Balls</h2>
                  <button type="button" className="btn-link" onClick={() => setActiveTab("live")}>
                    Full feed →
                  </button>
                </div>
                {recentSnapshot.length === 0 ? (
                  <p className="muted">Waiting for deliveries…</p>
                ) : (
                  <ul className="snapshot-list">
                    {recentSnapshot.map((b) => {
                      const chip = formatBallChip(b);
                      return (
                        <li key={b.seq} className="snapshot-item">
                          <span className="ball-over-num">
                            {b.over - 1}.{b.ballInOver}
                          </span>
                          <span className={chip.className}>{chip.label}</span>
                          <span className="snapshot-text">
                            {b.bowler} to {b.batter} ({chip.tag})
                          </span>
                        </li>
                      );
                    })}
                  </ul>
                )}
              </section>
            )}
            {activeTab !== "predict" && (
              <PredictPanel
                matchId={match.id}
                nextOver={nextPredictableOver}
                onRefreshMatch={refreshMatchMeta}
              />
            )}
            {activeTab !== "leaderboard" && (
              <LeaderboardPanel matchId={match.id} liveLeaderboard={leaderboard} />
            )}
          </aside>
        </div>
      </div>
    </div>
  );
}
