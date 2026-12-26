import type { BallData } from "../api/types";
import {
  WS_RECONNECT_BASE_MS,
  WS_RECONNECT_JITTER_MS,
  WS_RECONNECT_MAX_MS,
} from "../constants/cricket";

export interface MergeResult {
  balls: BallData[];
  lastSeq: number;
  gapDetected: boolean;
}

/**
 * Pure merge helper used by useMatchSocket:
 * - Deduplicates by seq (ignoring any seq <= currentLastSeq or already present).
 * - Flags a gap if an incoming live ball skips ahead of currentLastSeq + 1.
 */
export function mergeBalls(
  existing: BallData[],
  incoming: BallData[],
  currentLastSeq: number,
  enforceGapCheck: boolean
): MergeResult {
  if (incoming.length === 0) {
    return { balls: existing, lastSeq: currentLastSeq, gapDetected: false };
  }

  const seen = new Set(existing.map((b) => b.seq));
  let maxSeq = currentLastSeq;
  let gapDetected = false;
  const added: BallData[] = [];

  const sorted = [...incoming].sort((a, b) => a.seq - b.seq);
  for (const ball of sorted) {
    if (seen.has(ball.seq) || ball.seq <= currentLastSeq) {
      continue;
    }
    if (enforceGapCheck && maxSeq > 0 && ball.seq > maxSeq + 1) {
      gapDetected = true;
      break;
    }
    seen.add(ball.seq);
    added.push(ball);
    if (ball.seq > maxSeq) {
      maxSeq = ball.seq;
    }
  }

  if (added.length === 0) {
    return { balls: existing, lastSeq: maxSeq, gapDetected };
  }

  const merged = [...existing, ...added].sort((a, b) => a.seq - b.seq);
  return { balls: merged, lastSeq: maxSeq, gapDetected };
}

export function backoffDelayMs(attempt: number, randomValue = Math.random()): number {
  const base = Math.min(
    WS_RECONNECT_MAX_MS,
    WS_RECONNECT_BASE_MS * Math.pow(2, Math.min(attempt, 4))
  );
  const jitter = Math.round(randomValue * WS_RECONNECT_JITTER_MS);
  return Math.min(WS_RECONNECT_MAX_MS, base + jitter);
}
