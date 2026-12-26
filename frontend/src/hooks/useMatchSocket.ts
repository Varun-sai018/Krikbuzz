import { useCallback, useEffect, useRef, useState } from "react";
import { api, getErrorMessage } from "../api/client";
import type {
  BallData,
  ChatMessageData,
  ConnectionStatus,
  InningsSummaryData,
  LeaderboardEntry,
  MatchData,
  OverTarget,
  Score,
} from "../api/types";
import {
  BALLS_PER_OVER,
  CACHED_BALL_LIMIT,
  MATCH_CACHE_PREFIX,
  MAX_FEED_ROWS,
  MAX_LEGAL_BALLS,
  MAX_WICKETS,
  OVERS_PER_INNINGS,
} from "../constants/cricket";
import { backoffDelayMs, mergeBalls } from "./ballStream";

interface CachedScorecard {
  match: MatchData;
  score: Score;
  balls: BallData[];
  updatedAt: string;
}

interface WsBallPayload extends BallData {
  type: "ball";
}

interface WsCommentaryPayload {
  type: "commentary";
  seq: number;
  text: string;
  source?: string | null;
}

interface WsChatPayload {
  type: "chat";
  message: ChatMessageData;
}

interface WsLeaderboardPayload {
  type: "leaderboard";
  leaderboard: LeaderboardEntry[];
}

interface WsSummaryPayload {
  type: "summary";
  innings: number;
  highlights: string[];
}

type WsIncomingPayload =
  | WsBallPayload
  | WsCommentaryPayload
  | WsChatPayload
  | WsLeaderboardPayload
  | WsSummaryPayload
  | { type?: string };

function readCache(matchId: string): CachedScorecard | null {
  try {
    const raw = localStorage.getItem(`${MATCH_CACHE_PREFIX}${matchId}`);
    return raw ? (JSON.parse(raw) as CachedScorecard) : null;
  } catch {
    return null;
  }
}

function writeCache(matchId: string, match: MatchData, score: Score, balls: BallData[]) {
  try {
    const payload: CachedScorecard = {
      match,
      score,
      balls: balls.slice(-CACHED_BALL_LIMIT),
      updatedAt: new Date().toISOString(),
    };
    localStorage.setItem(`${MATCH_CACHE_PREFIX}${matchId}`, JSON.stringify(payload));
  } catch {
    // ignore storage quota errors
  }
}

function computeNextOverFromBall(ball: BallData): OverTarget {
  const legalBalls = ball.score.legalBalls;
  const ended =
    legalBalls >= MAX_LEGAL_BALLS ||
    ball.score.wickets >= MAX_WICKETS ||
    (ball.score.target !== null && ball.score.runs >= ball.score.target);
  if (ended) {
    return { innings: ball.innings + 1, over: 1 };
  }
  const completedOvers = Math.floor(legalBalls / BALLS_PER_OVER);
  const startedOver = ball.over;
  if (startedOver > completedOvers) {
    return startedOver < OVERS_PER_INNINGS
      ? { innings: ball.innings, over: startedOver + 1 }
      : { innings: ball.innings + 1, over: 1 };
  }
  return completedOvers < OVERS_PER_INNINGS
    ? { innings: ball.innings, over: completedOvers + 1 }
    : { innings: ball.innings + 1, over: 1 };
}

export function useMatchSocket(matchId: string | undefined) {
  const [match, setMatch] = useState<MatchData | null>(null);
  const [balls, setBalls] = useState<BallData[]>([]);
  const [score, setScore] = useState<Score | null>(null);
  const [nextPredictableOver, setNextPredictableOver] = useState<OverTarget | null>(null);
  const [leaderboard, setLeaderboard] = useState<LeaderboardEntry[] | null>(null);
  const [incomingChats, setIncomingChats] = useState<ChatMessageData[]>([]);
  const [summary, setSummary] = useState<InningsSummaryData | null>(null);
  const summaryRef = useRef<InningsSummaryData | null>(null);
  const [lastUpdatedAt, setLastUpdatedAt] = useState<string | null>(null);
  const [status, setStatus] = useState<ConnectionStatus>(
    typeof navigator !== "undefined" && !navigator.onLine ? "Offline" : "Reconnecting"
  );
  const [loading, setLoading] = useState(Boolean(matchId));
  const [error, setError] = useState("");
  const [showAll, setShowAll] = useState(false);
  const [reloadCount, setReloadCount] = useState(0);

  const lastSeqRef = useRef(0);
  const ballsRef = useRef<BallData[]>([]);
  const matchRef = useRef<MatchData | null>(null);
  const wsRef = useRef<WebSocket | null>(null);
  const retryTimerRef = useRef<number | null>(null);
  const attemptRef = useRef(0);
  const unmountedRef = useRef(false);

  const clearRetryTimer = () => {
    if (retryTimerRef.current !== null) {
      window.clearTimeout(retryTimerRef.current);
      retryTimerRef.current = null;
    }
  };

  const refreshMatchMeta = useCallback(async () => {
    if (!matchId) return undefined;
    const m = await api.get<MatchData>(`/matches/${encodeURIComponent(matchId)}`);
    if (unmountedRef.current) return undefined;
    matchRef.current = m;
    setMatch(m);
    if (m.score) setScore(m.score);
    if (m.nextPredictableOver) setNextPredictableOver(m.nextPredictableOver);
    return m;
  }, [matchId]);

  const retry = useCallback(() => {
    setLoading(true);
    setError("");
    setReloadCount((n) => n + 1);
  }, []);

  useEffect(() => {
    if (!matchId) return;
    unmountedRef.current = false;

    const openSocket = () => {
      if (unmountedRef.current) return;

      if (typeof navigator !== "undefined" && !navigator.onLine) {
        setStatus("Offline");
        return;
      }

      clearRetryTimer();
      if (wsRef.current) {
        try {
          wsRef.current.close();
        } catch {
          // ignore close errors
        }
        wsRef.current = null;
      }

      setStatus("Reconnecting");
      const proto = window.location.protocol === "https:" ? "wss:" : "ws:";
      const since = lastSeqRef.current;
      const url = `${proto}//${window.location.host}/ws?matchId=${encodeURIComponent(matchId)}&since=${since}`;
      const ws = new WebSocket(url);
      wsRef.current = ws;

      ws.onopen = () => {
        if (unmountedRef.current || wsRef.current !== ws) return;
        attemptRef.current = 0;
        setStatus("Live");
      };

      ws.onmessage = (event: MessageEvent<string>) => {
        if (unmountedRef.current || wsRef.current !== ws) return;
        try {
          const payload = JSON.parse(event.data) as WsIncomingPayload;
          if (payload?.type === "ball" && "seq" in payload) {
            const ball = payload;
            const res = mergeBalls(ballsRef.current, [ball], lastSeqRef.current, true);
            if (res.gapDetected) {
              ws.close();
              return;
            }
            if (res.lastSeq !== lastSeqRef.current || res.balls !== ballsRef.current) {
              ballsRef.current = res.balls;
              lastSeqRef.current = res.lastSeq;
              setBalls(res.balls);
              if (ball.score) setScore(ball.score);
              setNextPredictableOver(computeNextOverFromBall(ball));
              const activeSummary = summaryRef.current;
              if (
                activeSummary &&
                (ball.innings > activeSummary.innings + 1 ||
                  (ball.innings > activeSummary.innings && ball.over >= 2))
              ) {
                summaryRef.current = null;
                setSummary(null);
              }
              const nowIso = new Date().toISOString();
              setLastUpdatedAt(nowIso);
              if (matchRef.current && ball.score) {
                const updatedMatch = {
                  ...matchRef.current,
                  lastSeq: res.lastSeq,
                  score: ball.score,
                };
                matchRef.current = updatedMatch;
                writeCache(matchId, updatedMatch, ball.score, res.balls);
              }
            }
          } else if (
            payload?.type === "leaderboard" &&
            "leaderboard" in payload &&
            Array.isArray(payload.leaderboard)
          ) {
            setLeaderboard(payload.leaderboard);
          } else if (payload?.type === "chat" && "message" in payload && payload.message) {
            const chatMsg = payload.message;
            setIncomingChats((prev) =>
              prev.some((m) => m.id === chatMsg.id) ? prev : [...prev, chatMsg]
            );
          } else if (
            payload?.type === "summary" &&
            "highlights" in payload &&
            Array.isArray(payload.highlights)
          ) {
            const nextSummary = { innings: payload.innings, highlights: payload.highlights };
            summaryRef.current = nextSummary;
            setSummary(nextSummary);
          } else if (
            payload?.type === "commentary" &&
            "seq" in payload &&
            typeof payload.seq === "number"
          ) {
            const updated = ballsRef.current.map((b) =>
              b.seq === payload.seq
                ? { ...b, commentary: payload.text, commentarySource: payload.source }
                : b
            );
            ballsRef.current = updated;
            setBalls(updated);
          }
        } catch {
          // ignore malformed WS frames
        }
      };

      ws.onerror = () => {
        if (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING) {
          ws.close();
        }
      };

      ws.onclose = () => {
        if (unmountedRef.current || wsRef.current !== ws) return;
        wsRef.current = null;
        if (typeof navigator !== "undefined" && !navigator.onLine) {
          setStatus("Offline");
          return;
        }
        setStatus("Reconnecting");
        const delay = backoffDelayMs(attemptRef.current++);
        retryTimerRef.current = window.setTimeout(() => {
          openSocket();
        }, delay);
      };
    };

    Promise.all([
      api.get<MatchData>(`/matches/${encodeURIComponent(matchId)}`),
      api.get<{ balls: BallData[] }>(`/matches/${encodeURIComponent(matchId)}/balls?since=0`),
    ])
      .then(([m, ballRes]) => {
        if (unmountedRef.current) return;
        const initialBalls = ballRes.balls ?? [];
        const merged = mergeBalls([], initialBalls, 0, false);
        ballsRef.current = merged.balls;
        lastSeqRef.current = Math.max(merged.lastSeq, m.lastSeq ?? 0);
        matchRef.current = m;

        const latestBall = merged.balls[merged.balls.length - 1];
        const latestScore = latestBall?.score ?? m.score;
        setMatch(m);
        setBalls(merged.balls);
        setScore(latestScore);
        setNextPredictableOver(m.nextPredictableOver);
        const nowIso = new Date().toISOString();
        setLastUpdatedAt(nowIso);
        writeCache(matchId, m, latestScore, merged.balls);
        setError("");
        setLoading(false);

        openSocket();
      })
      .catch((err: unknown) => {
        if (unmountedRef.current) return;
        const cached = readCache(matchId);
        if (cached) {
          const cachedLastBallSeq = cached.balls[cached.balls.length - 1]?.seq ?? 0;
          matchRef.current = cached.match;
          ballsRef.current = cached.balls;
          lastSeqRef.current = Math.max(cached.match.lastSeq ?? 0, cachedLastBallSeq);
          setMatch(cached.match);
          setScore(cached.score);
          setBalls(cached.balls);
          setLastUpdatedAt(cached.updatedAt);
          setStatus("Offline");
          setLoading(false);
          return;
        }
        setError(getErrorMessage(err, "Failed to load match"));
        setLoading(false);
      });

    const onOnline = () => {
      attemptRef.current = 0;
      if (!matchRef.current) {
        setLoading(true);
        setError("");
        setReloadCount((n) => n + 1);
        return;
      }
      openSocket();
    };
    const onOffline = () => {
      clearRetryTimer();
      if (wsRef.current) {
        const sock = wsRef.current;
        wsRef.current = null;
        try {
          sock.close();
        } catch {
          // ignore close errors while offline
        }
      }
      setStatus("Offline");
    };
    const onVisibility = () => {
      if (
        document.visibilityState === "visible" &&
        (!wsRef.current || wsRef.current.readyState !== WebSocket.OPEN)
      ) {
        attemptRef.current = 0;
        openSocket();
      }
    };

    window.addEventListener("online", onOnline);
    window.addEventListener("offline", onOffline);
    document.addEventListener("visibilitychange", onVisibility);

    return () => {
      unmountedRef.current = true;
      clearRetryTimer();
      window.removeEventListener("online", onOnline);
      window.removeEventListener("offline", onOffline);
      document.removeEventListener("visibilitychange", onVisibility);
      if (wsRef.current) {
        wsRef.current.close();
        wsRef.current = null;
      }
    };
  }, [matchId, reloadCount]);

  const visibleBalls =
    showAll || balls.length <= MAX_FEED_ROWS ? balls : balls.slice(-MAX_FEED_ROWS);
  const hasOlder = !showAll && balls.length > MAX_FEED_ROWS;

  return {
    match,
    balls,
    visibleBalls,
    hasOlder,
    loadOlder: () => setShowAll(true),
    score,
    nextPredictableOver,
    leaderboard,
    incomingChats,
    summary,
    dismissSummary: () => {
      summaryRef.current = null;
      setSummary(null);
    },
    lastUpdatedAt,
    status,
    loading,
    error,
    retry,
    refreshMatchMeta,
  };
}
