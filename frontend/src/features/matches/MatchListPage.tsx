import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api, getErrorMessage } from "../../api/client";
import type { MatchData } from "../../api/types";
import LoadingSkeleton from "../../components/LoadingSkeleton";
import StatusAlert from "../../components/StatusAlert";

export default function MatchListPage() {
  const [matches, setMatches] = useState<MatchData[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadCount, setReloadCount] = useState(0);

  const retry = useCallback(() => {
    setLoading(true);
    setError("");
    setReloadCount((n) => n + 1);
  }, []);

  useEffect(() => {
    let active = true;
    api
      .get<{ matches: MatchData[] }>("/matches")
      .then((res) => {
        if (!active) return;
        setMatches(res.matches ?? []);
        setError("");
      })
      .catch((err: unknown) => {
        if (!active) return;
        setError(getErrorMessage(err, "Failed to load matches"));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [reloadCount]);

  return (
    <div className="page">
      <div className="page-head">
        <h1>Live Matches</h1>
      </div>

      {loading && <LoadingSkeleton count={2} label="Loading matches" />}

      {!loading && error && <StatusAlert message={error} onRetry={retry} />}

      {!loading && !error && matches.length === 0 && (
        <div className="empty-state">
          <p>No matches available right now.</p>
        </div>
      )}

      {!loading && !error && matches.length > 0 && (
        <div className="match-grid">
          {matches.map((m) => (
            <Link key={m.id} to={`/matches/${m.id}`} className="match-card">
              <div className="match-card-top">
                <span className="status-badge status-live">
                  <span className="status-dot" aria-hidden="true" />
                  {m.status.toUpperCase()}
                </span>
                <span className="muted">Innings {m.currentInnings}</span>
              </div>
              <h2 className="match-card-title">
                {m.teamA} vs {m.teamB}
              </h2>
              {m.score && (
                <p className="match-card-score">
                  {m.score.runs}/{m.score.wickets} ({m.score.overs} ov) · CRR{" "}
                  {m.score.runRate.toFixed(2)}
                </p>
              )}
              <span className="match-card-cta">Open match centre →</span>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
