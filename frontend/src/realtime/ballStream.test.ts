import { describe, it, expect } from "vitest";
import type { BallData } from "../api/types";
import { backoffDelayMs, mergeBalls } from "./ballStream";

function makeBall(seq: number): BallData {
  return {
    type: "ball",
    seq,
    matchId: "demo",
    innings: 1,
    over: 1,
    ballInOver: ((seq - 1) % 6) + 1,
    batter: "Aarav",
    nonStriker: "Bhavik",
    bowler: "Zahir",
    runsBat: 1,
    extras: 0,
    extraType: null,
    wicket: null,
    commentary: null,
    score: {
      runs: seq,
      wickets: 0,
      legalBalls: seq,
      overs: `0.${seq}`,
      runRate: 6,
      target: null,
    },
  };
}

describe("ballStream", () => {
  it("deduplicates already seen seq values", () => {
    const existing = [makeBall(1), makeBall(2)];
    const res = mergeBalls(existing, [makeBall(2), makeBall(3)], 2, true);
    expect(res.gapDetected).toBe(false);
    expect(res.lastSeq).toBe(3);
    expect(res.balls.map((b) => b.seq)).toEqual([1, 2, 3]);
  });

  it("flags gap when incoming live seq skips ahead", () => {
    const existing = [makeBall(1), makeBall(2)];
    const res = mergeBalls(existing, [makeBall(4)], 2, true);
    expect(res.gapDetected).toBe(true);
    expect(res.lastSeq).toBe(2);
    expect(res.balls.map((b) => b.seq)).toEqual([1, 2]);
  });

  it("bounds exponential backoff with jitter between 1s and 15s", () => {
    expect(backoffDelayMs(0, 0)).toBe(1000);
    expect(backoffDelayMs(1, 0.5)).toBe(2200);
    expect(backoffDelayMs(10, 1)).toBe(15000);
  });
});
