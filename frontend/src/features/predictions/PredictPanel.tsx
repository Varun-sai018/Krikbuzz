import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api/client";
import { getUser } from "../../api/auth";
import type { OverTarget, PredictionData } from "../../api/types";

const BUCKETS: Array<"0-5" | "6-10" | "11+"> = ["0-5", "6-10", "11+"];

interface PredictPanelProps {
  matchId: string;
  nextOver: OverTarget | null;
  onRefreshMatch: () => Promise<unknown>;
}

export default function PredictPanel({
  matchId,
  nextOver,
  onRefreshMatch,
}: PredictPanelProps) {
  const user = getUser();
  const [predictions, setPredictions] = useState<PredictionData[]>([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [submitError, setSubmitError] = useState("");
  const [submittingBucket, setSubmittingBucket] = useState<string | null>(null);

  const loadMine = useCallback(async () => {
    if (!getUser()) return;
    setLoading(true);
    setLoadError("");
    try {
      const res = await api.get<{ predictions: PredictionData[] }>(
        `/matches/${encodeURIComponent(matchId)}/predictions/me`
      );
      setPredictions(res.predictions ?? []);
    } catch (err: any) {
      setLoadError(err?.message || "Failed to load predictions");
    } finally {
      setLoading(false);
    }
  }, [matchId]);

  useEffect(() => {
    loadMine();
  }, [loadMine, nextOver?.innings, nextOver?.over]);

  if (!user) {
    return (
      <div className="empty-state">
        <p>Log in to predict runs for the next over and climb the leaderboard.</p>
        <Link to="/login" className="btn-primary">
          Log in to predict
        </Link>
      </div>
    );
  }

  const currentPrediction = nextOver
    ? predictions.find(
        (p) => p.innings === nextOver.innings && p.over === nextOver.over
      )
    : undefined;

  async function handlePredict(bucket: "0-5" | "6-10" | "11+") {
    if (!nextOver) return;
    setSubmitError("");
    setSubmittingBucket(bucket);
    try {
      const saved = await api.post<PredictionData>(
        `/matches/${encodeURIComponent(matchId)}/predictions`,
        {
          innings: nextOver.innings,
          over: nextOver.over,
          bucket,
        }
      );
      setPredictions((prev) => [saved, ...prev]);
    } catch (err: any) {
      setSubmitError(err?.message || "Could not submit prediction");
      if (err?.status === 409) {
        await Promise.all([onRefreshMatch(), loadMine()]);
      }
    } finally {
      setSubmittingBucket(null);
    }
  }

  return (
    <div className="panel-stack">
      <section className="card">
        <h2>Predict next over</h2>
        {nextOver ? (
          <p className="muted">
            Open for <strong>Innings {nextOver.innings} · Over {nextOver.over}</strong>. Exact match = 10 pts, adjacent bucket = 3 pts.
          </p>
        ) : (
          <p className="muted">Determining next over...</p>
        )}

        {submitError && (
          <p className="alert alert-error" role="alert">
            {submitError}
          </p>
        )}

        {currentPrediction ? (
          <div className="alert alert-success">
            Submitted <strong>{currentPrediction.bucket}</strong> for Innings{" "}
            {currentPrediction.innings}, Over {currentPrediction.over} (locked until scored).
          </div>
        ) : (
          <div className="bucket-grid">
            {BUCKETS.map((b) => (
              <button
                key={b}
                type="button"
                className="bucket-btn"
                disabled={!nextOver || submittingBucket !== null}
                onClick={() => handlePredict(b)}
              >
                {submittingBucket === b ? "Saving..." : `${b} runs`}
              </button>
            ))}
          </div>
        )}
      </section>

      <section className="card">
        <h3>My predictions</h3>
        {loading && <div className="skeleton-box" aria-label="Loading predictions" />}
        {loadError && (
          <div className="alert alert-error">
            <span>{loadError}</span>
            <button type="button" className="btn-secondary" onClick={loadMine}>
              Retry
            </button>
          </div>
        )}
        {!loading && !loadError && predictions.length === 0 && (
          <p className="muted">No predictions submitted for this match yet.</p>
        )}
        {predictions.length > 0 && (
          <ul className="pred-list">
            {predictions.map((p) => (
              <li key={p.id} className="pred-item">
                <span>
                  Inn {p.innings} · Over {p.over} — <strong>{p.bucket}</strong>
                </span>
                <span className={p.points === null ? "badge-pending" : "badge-scored"}>
                  {p.points === null ? "Pending" : `+${p.points} pts`}
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
