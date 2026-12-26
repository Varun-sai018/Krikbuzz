import { useCallback, useEffect, useState } from "react";
import { api } from "../../api/client";
import { getUser } from "../../api/auth";
import type { LeaderboardEntry } from "../../api/types";

interface LeaderboardPanelProps {
  matchId: string;
  liveLeaderboard: LeaderboardEntry[] | null;
}

export default function LeaderboardPanel({
  matchId,
  liveLeaderboard,
}: LeaderboardPanelProps) {
  const me = getUser();
  const [entries, setEntries] = useState<LeaderboardEntry[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const res = await api.get<{ leaderboard: LeaderboardEntry[] }>(
        `/matches/${encodeURIComponent(matchId)}/leaderboard`
      );
      setEntries(res.leaderboard ?? []);
    } catch (err: any) {
      setError(err?.message || "Failed to load leaderboard");
    } finally {
      setLoading(false);
    }
  }, [matchId]);

  useEffect(() => {
    load();
  }, [load]);

  const rows = liveLeaderboard ?? entries;

  if (loading && !liveLeaderboard) {
    return <div className="skeleton-box" aria-label="Loading leaderboard" />;
  }

  if (error && !liveLeaderboard) {
    return (
      <div className="alert alert-error">
        <span>{error}</span>
        <button type="button" className="btn-secondary" onClick={load}>
          Retry
        </button>
      </div>
    );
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
            <th>Rank</th>
            <th>Fan</th>
            <th className="num">Points</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r) => {
            const isMe = me && me.id === r.userId;
            return (
              <tr key={r.userId} className={isMe ? "row-me" : undefined}>
                <td className="num">#{r.rank}</td>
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
