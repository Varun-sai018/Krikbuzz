import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api, getErrorMessage } from "../../api/client";
import type { MatchData } from "../../api/types";
import LoadingSkeleton from "../../components/LoadingSkeleton";
import StatusAlert from "../../components/StatusAlert";
import { MATCH_CACHE_PREFIX } from "../../constants/cricket";

interface CachedMatchList {
  matches: MatchData[];
  updatedAt: string;
}

const MATCH_LIST_CACHE_KEY = `${MATCH_CACHE_PREFIX}list`;

function readCachedMatches(): CachedMatchList | null {
  try {
    const raw = localStorage.getItem(MATCH_LIST_CACHE_KEY);
    return raw ? (JSON.parse(raw) as CachedMatchList) : null;
  } catch {
    return null;
  }
}

function writeCachedMatches(matches: MatchData[]) {
  try {
    const payload: CachedMatchList = { matches, updatedAt: new Date().toISOString() };
    localStorage.setItem(MATCH_LIST_CACHE_KEY, JSON.stringify(payload));
  } catch {
    // ignore storage quota errors
  }
}

export default function MatchListPage() {
  const [matches, setMatches] = useState<MatchData[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [offlineUpdatedAt, setOfflineUpdatedAt] = useState<string | null>(null);
  const [reloadCount, setReloadCount] = useState(0);

  const retry = useCallback(() => {
    setLoading(true);
    setError("");
    setOfflineUpdatedAt(null);
    setReloadCount((n) => n + 1);
  }, []);

  useEffect(() => {
    let active = true;
    api
      .get<{ matches: MatchData[] }>("/matches")
      .then((res) => {
        if (!active) return;
        const list = res.matches ?? [];
        setMatches(list);
        writeCachedMatches(list);
        setOfflineUpdatedAt(null);
        setError("");
      })
      .catch((err: unknown) => {
        if (!active) return;
        const cached = readCachedMatches();
        if (cached && cached.matches.length > 0) {
          setMatches(cached.matches);
          setOfflineUpdatedAt(cached.updatedAt);
          setError("");
          return;
        }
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
        <div>
          <p className="page-eyebrow">Stadium Centre</p>
          <h1>Live Matches</h1>
        </div>
      </div>

      {offlineUpdatedAt && (
        <StatusAlert
          message={`Offline, last updated at ${new Date(offlineUpdatedAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}`}
          onRetry={retry}
        />
      )}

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
                {m.teamA} <span className="vs">vs</span> {m.teamB}
              </h2>
              {m.score && (
                <p className="match-card-score">
                  <span className="match-card-runs">
                    {m.score.runs}/{m.score.wickets}
                  </span>{" "}
                  <span className="muted">
                    ({m.score.overs} ov) · CRR {m.score.runRate.toFixed(2)}
                  </span>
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
