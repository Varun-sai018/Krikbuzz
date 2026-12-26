import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { getUser } from "../../api/auth";
import { ApiError, api, getErrorMessage } from "../../api/client";
import type { OverTarget, PredictionData } from "../../api/types";
import LoadingSkeleton from "../../components/LoadingSkeleton";
import StatusAlert from "../../components/StatusAlert";
import {
  ADJACENT_PREDICTION_POINTS,
  EXACT_PREDICTION_POINTS,
  PREDICTION_BUCKETS,
  type PredictionBucket,
} from "../../constants/cricket";
import { useAuth } from "../../hooks/useAuth";
import { useOnlineRetry } from "../../hooks/useOnlineRetry";

interface PredictPanelProps {
  matchId: string;
  nextOver: OverTarget | null;
  onRefreshMatch: () => Promise<unknown>;
}

export default function PredictPanel({ matchId, nextOver, onRefreshMatch }: PredictPanelProps) {
  const user = useAuth();
  const [predictions, setPredictions] = useState<PredictionData[]>([]);
  const [loading, setLoading] = useState(() => Boolean(getUser()));
  const [loadError, setLoadError] = useState("");
  const [submitError, setSubmitError] = useState("");
  const [submittingBucket, setSubmittingBucket] = useState<string | null>(null);
  const [reloadCount, setReloadCount] = useState(0);

  const retryLoad = useCallback(() => {
    if (!getUser()) return;
    setLoading(true);
    setLoadError("");
    setReloadCount((n) => n + 1);
  }, []);

  useOnlineRetry(Boolean(loadError), retryLoad);

  useEffect(() => {
    if (!getUser()) return;
    let active = true;
    api
      .get<{ predictions: PredictionData[] }>(
        `/matches/${encodeURIComponent(matchId)}/predictions/me`
      )
      .then((res) => {
        if (!active) return;
        setPredictions(res.predictions ?? []);
        setLoadError("");
      })
      .catch((err: unknown) => {
        if (!active) return;
        setLoadError(getErrorMessage(err, "Failed to load predictions"));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [matchId, nextOver?.innings, nextOver?.over, reloadCount, user?.id]);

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
    ? predictions.find((p) => p.innings === nextOver.innings && p.over === nextOver.over)
    : undefined;

  async function handlePredict(bucket: PredictionBucket) {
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
    } catch (err: unknown) {
      setSubmitError(getErrorMessage(err, "Could not submit prediction"));
      if (err instanceof ApiError && err.status === 409) {
        await Promise.all([onRefreshMatch()]);
        retryLoad();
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
            Open for{" "}
            <strong>
              Innings {nextOver.innings} · Over {nextOver.over}
            </strong>
            . Exact match = {EXACT_PREDICTION_POINTS} pts, adjacent bucket ={" "}
            {ADJACENT_PREDICTION_POINTS} pts.
          </p>
        ) : (
          <p className="muted">Determining next over...</p>
        )}

        {submitError && <StatusAlert message={submitError} />}

        {currentPrediction ? (
          <div className="alert alert-success">
            <span>
              Submitted <strong>{currentPrediction.bucket}</strong> for Innings{" "}
              {currentPrediction.innings}, Over {currentPrediction.over} (locked until scored).
            </span>
          </div>
        ) : (
          <div className="bucket-grid">
            {PREDICTION_BUCKETS.map((b) => (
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
        {loading && <LoadingSkeleton count={1} label="Loading predictions" />}
        {loadError && <StatusAlert message={loadError} onRetry={retryLoad} />}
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
