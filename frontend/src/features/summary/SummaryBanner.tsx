import type { InningsSummaryData } from "../../api/types";

interface SummaryBannerProps {
  summary: InningsSummaryData;
  onDismiss?: () => void;
}

export default function SummaryBanner({ summary, onDismiss }: SummaryBannerProps) {
  return (
    <div className="page-pad-x">
      <section className="card summary-banner" aria-label={`Innings ${summary.innings} summary`}>
        <div className="summary-head">
          <h2>Innings {summary.innings} Highlights</h2>
          {onDismiss && (
            <button
              type="button"
              className="btn-link"
              onClick={onDismiss}
              aria-label="Dismiss highlights"
            >
              Dismiss
            </button>
          )}
        </div>
        <ul>
          {summary.highlights.map((highlight, idx) => (
            <li key={idx}>{highlight}</li>
          ))}
        </ul>
      </section>
    </div>
  );
}
