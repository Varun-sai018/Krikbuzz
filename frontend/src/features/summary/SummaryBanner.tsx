import type { InningsSummaryData } from "../../api/types";

interface SummaryBannerProps {
  summary: InningsSummaryData;
}

export default function SummaryBanner({ summary }: SummaryBannerProps) {
  return (
    <div className="page-pad-x">
      <section className="card summary-banner" aria-label={`Innings ${summary.innings} summary`}>
        <h2>Innings {summary.innings} Highlights</h2>
        <ul>
          {summary.highlights.map((highlight, idx) => (
            <li key={idx}>{highlight}</li>
          ))}
        </ul>
      </section>
    </div>
  );
}
