import { useCallback, useEffect, useRef, useState } from "react";
import { api } from "../api/client";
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
import { backoffDelayMs, mergeBalls } from "./ballStream";

const PAGE_LIMIT = 200;

interface CachedScorecard {
  match: MatchData;
  score: Score;
  balls: BallData[];
  updatedAt: string;
}

function readCache(matchId: string): CachedScorecard | null {
  try {
    const raw = localStorage.getItem(`krikbuzz_cache_${matchId}`);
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
      balls: balls.slice(-30),
      updatedAt: new Date().toISOString(),
    };
    localStorage.setItem(`krikbuzz_cache_${matchId}`, JSON.stringify(payload));
  } catch {
    // ignore storage quota errors
  }
}

export function useMatchSocket(matchId: string | undefined) {
  const [match, setMatch] = useState<MatchData | null>(null);
  const [balls, setBalls] = useState<BallData[]>([]);
  const [score, setScore] = useState<Score | null>(null);
  const [nextPredictableOver, setNextPredictableOver] = useState<OverTarget | null>(null);
  const [leaderboard, setLeaderboard] = useState<LeaderboardEntry[] | null>(null);
  const [incomingChat, setIncomingChat] = useState<ChatMessageData | null>(null);
  const [summary, setSummary] = useState<InningsSummaryData | null>(null);
  const [lastUpdatedAt, setLastUpdatedAt] = useState<string | null>(null);
  const [status, setStatus] = useState<ConnectionStatus>(
    typeof navigator !== "undefined" && !navigator.onLine ? "Offline" : "Reconnecting"
  );
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [showAll, setShowAll] = useState(false);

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

  const computeNextOverFromBall = useCallback(
    (ball: BallData): OverTarget => {
      const legalBalls = ball.score.legalBalls;
      const ended =
        legalBalls >= 120 ||
        ball.score.wickets >= 10 ||
        (ball.score.target !== null && ball.score.runs >= ball.score.target);
      if (ended) {
        return { innings: ball.innings + 1, over: 1 };
      }
      const completedOvers = Math.floor(legalBalls / 6);
      const startedOver = ball.over;
      if (startedOver > completedOvers) {
        return startedOver < 20
          ? { innings: ball.innings, over: startedOver + 1 }
          : { innings: ball.innings + 1, over: 1 };
      }
      return completedOvers < 20
        ? { innings: ball.innings, over: completedOvers + 1 }
        : { innings: ball.innings + 1, over: 1 };
    },
    []
  );

  const refreshMatchMeta = useCallback(async () => {
    if (!matchId) return;
    const m = await api.get<MatchData>(`/matches/${encodeURIComponent(matchId)}`);
    if (unmountedRef.current) return;
    matchRef.current = m;
    setMatch(m);
    if (m.score) setScore(m.score);
    if (m.nextPredictableOver) setNextPredictableOver(m.nextPredictableOver);
    return m;
  }, [matchId]);

  const connectSocket = useCallback(() => {
    if (!matchId || unmountedRef.current) return;

    if (typeof navigator !== "undefined" && !navigator.onLine) {
      setStatus("Offline");
      return;
    }

    clearRetryTimer();
    if (wsRef.current) {
      try {
        wsRef.current.close();
      } catch {
        // ignore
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

    ws.onmessage = (event) => {
      if (unmountedRef.current || wsRef.current !== ws) return;
      try {
        const payload = JSON.parse(event.data);
        if (payload?.type === "ball") {
          const ball = payload as BallData;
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
            const nowIso = new Date().toISOString();
            setLastUpdatedAt(nowIso);
            if (matchRef.current && ball.score) {
              writeCache(matchId, matchRef.current, ball.score, res.balls);
            }
          }
        } else if (payload?.type === "leaderboard" && Array.isArray(payload.leaderboard)) {
          setLeaderboard(payload.leaderboard as LeaderboardEntry[]);
        } else if (payload?.type === "chat" && payload.message) {
          setIncomingChat(payload.message as ChatMessageData);
        } else if (payload?.type === "summary" && Array.isArray(payload.highlights)) {
          setSummary({ innings: payload.innings, highlights: payload.highlights });
        } else if (payload?.type === "commentary" && typeof payload.seq === "number") {
          const updated = ballsRef.current.map((b) =>
            b.seq === payload.seq ? { ...b, commentary: payload.text, commentarySource: payload.source } : b
          );
          ballsRef.current = updated;
          setBalls(updated);
        }
      } catch {
        // ignore malformed message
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
        connectSocket();
      }, delay);
    };
  }, [matchId, computeNextOverFromBall]);

  const loadInitial = useCallback(async () => {
    if (!matchId) return;
    setLoading(true);
    setError("");
    try {
      const [m, ballRes] = await Promise.all([
        api.get<MatchData>(`/matches/${encodeURIComponent(matchId)}`),
        api.get<{ balls: BallData[] }>(`/matches/${encodeURIComponent(matchId)}/balls?since=0`),
      ]);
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
      setLoading(false);

      connectSocket();
    } catch (err: any) {
      if (unmountedRef.current) return;
      const cached = readCache(matchId);
      if (cached) {
        matchRef.current = cached.match;
        ballsRef.current = cached.balls;
        lastSeqRef.current = cached.match.lastSeq ?? 0;
        setMatch(cached.match);
        setScore(cached.score);
        setBalls(cached.balls);
        setLastUpdatedAt(cached.updatedAt);
        setStatus("Offline");
        setLoading(false);
        return;
      }
      setError(err?.message || "Failed to load match");
      setLoading(false);
    }
  }, [matchId, connectSocket]);

  useEffect(() => {
    unmountedRef.current = false;
    ballsRef.current = [];
    lastSeqRef.current = 0;
    attemptRef.current = 0;
    setBalls([]);
    setMatch(null);
    setScore(null);
    setLeaderboard(null);
    setIncomingChat(null);
    setSummary(null);
    loadInitial();

    const onOnline = () => {
      attemptRef.current = 0;
      connectSocket();
    };
    const onOffline = () => {
      clearRetryTimer();
      setStatus("Offline");
    };
    const onVisibility = () => {
      if (
        document.visibilityState === "visible" &&
        (!wsRef.current || wsRef.current.readyState !== WebSocket.OPEN)
      ) {
        attemptRef.current = 0;
        connectSocket();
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
  }, [matchId, loadInitial, connectSocket]);

  const visibleBalls = showAll || balls.length <= PAGE_LIMIT ? balls : balls.slice(-PAGE_LIMIT);
  const hasOlder = !showAll && balls.length > PAGE_LIMIT;

  return {
    match,
    balls,
    visibleBalls,
    hasOlder,
    loadOlder: () => setShowAll(true),
    score,
    nextPredictableOver,
    leaderboard,
    incomingChat,
    summary,
    lastUpdatedAt,
    status,
    loading,
    error,
    retry: loadInitial,
    refreshMatchMeta,
  };
}
