import type { BallData } from "../../api/types";
import { formatBallChip } from "../scoreboard/ballChip";

interface BallFeedProps {
  balls: BallData[];
  hasOlder: boolean;
  onLoadOlder: () => void;
}

interface OverGroup {
  key: string;
  innings: number;
  over: number;
  balls: BallData[];
}

export default function BallFeed({ balls, hasOlder, onLoadOlder }: BallFeedProps) {
  if (balls.length === 0) {
    return (
      <div className="empty-state">
        <p>No deliveries bowled yet. Live balls will appear here automatically.</p>
      </div>
    );
  }

  const newestFirst = [...balls].reverse();
  const groups: OverGroup[] = [];
  for (const ball of newestFirst) {
    const key = `${ball.innings}-${ball.over}`;
    let group = groups[groups.length - 1];
    if (!group || group.key !== key) {
      group = { key, innings: ball.innings, over: ball.over, balls: [] };
      groups.push(group);
    }
    group.balls.push(ball);
  }

  return (
    <div className="feed-list">
      {groups.map((g) => (
        <section
          key={g.key}
          className="over-group"
          aria-label={`Innings ${g.innings} over ${g.over}`}
        >
          <h2 className="over-heading">
            <span>
              Innings {g.innings} · Over {g.over}
            </span>
            <span className="over-count">{g.balls.length} balls</span>
          </h2>
          <ul className="ball-rows">
            {g.balls.map((b) => {
              const chip = formatBallChip(b);
              return (
                <li key={b.seq} className="ball-row">
                  <div className="ball-meta-col">
                    <span className="ball-over-num">
                      {b.over - 1}.{b.ballInOver}
                    </span>
                    <span className={chip.className} aria-label={chip.description}>
                      {chip.label}
                    </span>
                  </div>
                  <div className="ball-detail-col">
                    <div className="ball-headline">
                      <span>
                        {b.bowler} to {b.batter}
                        {b.wicket ? ` — OUT (${b.wicket.type})` : ""}
                        {b.extraType ? ` — ${b.extraType} (+${b.extras})` : ""}
                      </span>
                      <span className="ball-outcome-tag">{chip.tag}</span>
                    </div>
                    <p className="ball-commentary">
                      {b.commentary ||
                        `${b.batter} scores ${b.runsBat + b.extras} (${b.score.runs}/${b.score.wickets}).`}
                    </p>
                  </div>
                </li>
              );
            })}
          </ul>
        </section>
      ))}

      {hasOlder && (
        <div className="load-older-wrap">
          <button type="button" className="btn-secondary" onClick={onLoadOlder}>
            Load older deliveries
          </button>
        </div>
      )}
    </div>
  );
}
