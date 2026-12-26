import { useCallback, useEffect, useState } from "react";
import { api, getErrorMessage } from "../../api/client";
import type { LeaderboardEntry } from "../../api/types";
import LoadingSkeleton from "../../components/LoadingSkeleton";
import StatusAlert from "../../components/StatusAlert";
import { useAuth } from "../../hooks/useAuth";
import { useOnlineRetry } from "../../hooks/useOnlineRetry";

interface LeaderboardPanelProps {
  matchId: string;
  liveLeaderboard: LeaderboardEntry[] | null;
}

export default function LeaderboardPanel({ matchId, liveLeaderboard }: LeaderboardPanelProps) {
  const me = useAuth();
  const [entries, setEntries] = useState<LeaderboardEntry[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadCount, setReloadCount] = useState(0);

  const retry = useCallback(() => {
    setLoading(true);
    setError("");
    setReloadCount((n) => n + 1);
  }, []);

  useOnlineRetry(Boolean(error), retry);

  useEffect(() => {
    let active = true;
    api
      .get<{ leaderboard: LeaderboardEntry[] }>(
        `/matches/${encodeURIComponent(matchId)}/leaderboard`
      )
      .then((res) => {
        if (!active) return;
        setEntries(res.leaderboard ?? []);
        setError("");
      })
      .catch((err: unknown) => {
        if (!active) return;
        setError(getErrorMessage(err, "Failed to load leaderboard"));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [matchId, reloadCount]);

  const rows = liveLeaderboard ?? entries;

  if (loading && !liveLeaderboard) {
    return <LoadingSkeleton count={1} label="Loading leaderboard" />;
  }

  if (error && !liveLeaderboard) {
    return <StatusAlert message={error} onRetry={retry} />;
  }

  if (rows.length === 0) {
    return (
      <div className="empty-state">
        <p>No predictions yet. Submit a prediction to appear on the leaderboard.</p>
      </div>
    );
  }

  return (
    <div className="card">
      <h2>Leaderboard</h2>
      <table className="leaderboard-table">
        <thead>
          <tr>
            <th className="rank-col">Rank</th>
            <th>Fan</th>
            <th className="num">Points</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r) => {
            const isMe = me && me.id === r.userId;
            return (
              <tr key={r.userId} className={isMe ? "row-me" : undefined}>
                <td className="rank-col">#{r.rank}</td>
                <td>
                  {r.name}
                  {isMe ? " (You)" : ""}
                </td>
                <td className="num">{r.points}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
