import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../api/client";
import type { MatchData } from "../api/types";

export default function MatchList() {
  const [matches, setMatches] = useState<MatchData[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const res = await api.get<{ matches: MatchData[] }>("/matches");
      setMatches(res.matches ?? []);
    } catch (err: any) {
      setError(err?.message || "Failed to load matches");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  return (
    <div className="page">
      <div className="page-head">
        <h1>Live Matches</h1>
      </div>

      {loading && (
        <div className="stack">
          <div className="skeleton-box" aria-label="Loading matches" />
          <div className="skeleton-box" />
        </div>
      )}

      {!loading && error && (
        <div className="alert alert-error">
          <span>{error}</span>
          <button type="button" className="btn-secondary" onClick={load}>
            Retry
          </button>
        </div>
      )}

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
