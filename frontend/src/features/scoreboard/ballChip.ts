import type { BallData } from "../../api/types";

export interface ChipView {
  label: string;
  tag: string;
  className: string;
  description: string;
}

export function formatBallChip(ball: BallData): ChipView {
  if (ball.wicket) {
    return {
      label: "W",
      tag: "WICKET",
      className: "chip chip-wicket",
      description: `Wicket, ${ball.wicket.playerOut} ${ball.wicket.type}`,
    };
  }
  if (ball.extraType === "wide") {
    const label = ball.extras > 1 ? `WD+${ball.extras}` : "WD";
    return {
      label,
      tag: "WIDE",
      className: "chip chip-extra",
      description: `Wide, ${ball.extras} extra runs`,
    };
  }
  if (ball.extraType === "no-ball") {
    const total = ball.runsBat + ball.extras;
    const label = ball.runsBat > 0 ? `NB+${ball.runsBat}` : "NB";
    return {
      label,
      tag: "NO-BALL",
      className: "chip chip-extra",
      description: `No-ball, ${total} runs`,
    };
  }
  if (ball.runsBat === 6) {
    return {
      label: "6",
      tag: "SIX",
      className: "chip chip-six",
      description: `Six runs by ${ball.batter}`,
    };
  }
  if (ball.runsBat === 4) {
    return {
      label: "4",
      tag: "FOUR",
      className: "chip chip-four",
      description: `Four runs by ${ball.batter}`,
    };
  }
  if (ball.runsBat === 0) {
    return {
      label: "0",
      tag: "DOT",
      className: "chip chip-dot",
      description: "Dot ball, 0 runs",
    };
  }
  return {
    label: String(ball.runsBat),
    tag: `${ball.runsBat} RUN${ball.runsBat === 1 ? "" : "S"}`,
    className: "chip chip-run",
    description: `${ball.runsBat} run${ball.runsBat === 1 ? "" : "s"}`,
  };
}

export function announcementForBall(ball: BallData | undefined): string {
  if (!ball) return "";
  const isOverEnd =
    ball.extraType !== "wide" &&
    ball.extraType !== "no-ball" &&
    ball.score.legalBalls > 0 &&
    ball.score.legalBalls % 6 === 0;

  if (ball.wicket) {
    return `Wicket! ${ball.wicket.playerOut} ${ball.wicket.type}. Score ${ball.score.runs} for ${ball.score.wickets}.`;
  }
  if (ball.runsBat === 6) {
    return `Six! ${ball.batter} hits 6. Score ${ball.score.runs} for ${ball.score.wickets}.`;
  }
  if (ball.runsBat === 4) {
    return `Four! ${ball.batter} hits 4. Score ${ball.score.runs} for ${ball.score.wickets}.`;
  }
  if (isOverEnd) {
    return `End of over ${ball.over}. Score ${ball.score.runs} for ${ball.score.wickets} in ${ball.score.overs} overs.`;
  }
  return "";
}
