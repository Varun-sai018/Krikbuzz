import { describe, it, expect, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import Scoreboard from "./Scoreboard";
import type { BallData, MatchData, Score } from "../../api/types";

const match: MatchData = {
  id: "demo",
  teamA: "Mumbai Mavericks",
  teamB: "Chennai Chargers",
  status: "live",
  currentInnings: 1,
  lastSeq: 1,
  score: { runs: 42, wickets: 1, legalBalls: 25, overs: "4.1", runRate: 10.08, target: null },
  nextPredictableOver: { innings: 1, over: 6 },
};

const scoreFromServer: Score = {
  runs: 99,
  wickets: 3,
  legalBalls: 30,
  overs: "5.0",
  runRate: 19.8,
  target: 140,
};

const balls: BallData[] = [
  {
    type: "ball",
    seq: 1,
    matchId: "demo",
    innings: 1,
    over: 5,
    ballInOver: 1,
    batter: "Aarav",
    nonStriker: "Bhavik",
    bowler: "Zahir",
    runsBat: 4,
    extras: 0,
    extraType: null,
    wicket: null,
    commentary: null,
    score: scoreFromServer,
  },
];

describe("Scoreboard", () => {
  it("renders score directly from server score without summing ball runs", () => {
    render(
      <Scoreboard
        match={match}
        score={scoreFromServer}
        balls={balls}
        status="Live"
        isAdmin={false}
        simulating={false}
        onSimulate={() => {}}
      />
    );
    expect(screen.getByText(/99\/3/)).toBeInTheDocument();
    expect(screen.getByText(/\(5\.0 ov\)/)).toBeInTheDocument();
    expect(screen.getByText("140")).toBeInTheDocument();
    expect(screen.getByText("Live")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Simulate/i })).not.toBeInTheDocument();
  });

  it("shows simulate controls for admins and fires callback", async () => {
    const user = userEvent.setup();
    const onSim = vi.fn();
    render(
      <Scoreboard
        match={match}
        score={scoreFromServer}
        balls={balls}
        status="Live"
        isAdmin={true}
        simulating={false}
        onSimulate={onSim}
      />
    );
    await user.click(screen.getByRole("button", { name: /Simulate \+1 Ball/i }));
    expect(onSim).toHaveBeenCalledWith(1);
  });

  it("shows cached offline timestamp when Offline", () => {
    render(
      <Scoreboard
        match={match}
        score={scoreFromServer}
        balls={balls}
        status="Offline"
        lastUpdatedAt="2026-12-26T10:00:00Z"
        isAdmin={false}
        simulating={false}
        onSimulate={() => {}}
      />
    );
    expect(screen.getByRole("status")).toHaveTextContent(/Offline, last updated at/i);
  });
});
