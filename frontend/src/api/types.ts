export interface Score {
  runs: number;
  wickets: number;
  legalBalls: number;
  overs: string;
  runRate: number;
  target: number | null;
}

export interface OverTarget {
  innings: number;
  over: number;
}

export interface MatchData {
  id: string;
  teamA: string;
  teamB: string;
  status: string;
  currentInnings: number;
  lastSeq: number;
  score: Score;
  nextPredictableOver: OverTarget;
}

export interface BallWicket {
  type: string;
  playerOut: string;
}

export interface BallData {
  type: "ball";
  seq: number;
  matchId: string;
  innings: number;
  over: number;
  ballInOver: number;
  batter: string;
  nonStriker: string;
  bowler: string;
  runsBat: number;
  extras: number;
  extraType: string | null;
  wicket: BallWicket | null;
  commentary: string | null;
  commentarySource?: string | null;
  score: Score;
}

export interface ChatMessageData {
  id: number;
  matchId: string;
  userId: number;
  name: string;
  text: string;
  createdAt: string;
}

export interface UserInfo {
  id: number;
  email: string;
  name: string;
  role: "FAN" | "ADMIN";
}

export interface PredictionData {
  id: number;
  matchId: string;
  innings: number;
  over: number;
  bucket: "0-5" | "6-10" | "11+";
  points: number | null;
  createdAt: string;
}

export interface LeaderboardEntry {
  rank: number;
  userId: number;
  name: string;
  points: number;
}

export interface InningsSummaryData {
  innings: number;
  highlights: string[];
}

export type ConnectionStatus = "Live" | "Reconnecting" | "Offline";
