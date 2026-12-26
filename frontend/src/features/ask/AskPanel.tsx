import { useState } from "react";
import { Link } from "react-router-dom";
import { api, getErrorMessage } from "../../api/client";
import LoadingSkeleton from "../../components/LoadingSkeleton";
import StatusAlert from "../../components/StatusAlert";
import { ASK_MAX_LENGTH } from "../../constants/cricket";
import { useAuth } from "../../hooks/useAuth";

const SUGGESTED = [
  "What is the current score?",
  "Who is the top scorer?",
  "Who is the best bowler?",
  "What happened in the last over?",
  "What is the target?",
];

interface SpeechRecognitionResultEventLike {
  results?: ArrayLike<ArrayLike<{ transcript?: string }>>;
}

interface SpeechRecognitionLike {
  lang: string;
  interimResults: boolean;
  onresult: ((event: SpeechRecognitionResultEventLike) => void) | null;
  onerror: (() => void) | null;
  onend: (() => void) | null;
  start: () => void;
}

type SpeechRecognitionConstructor = new () => SpeechRecognitionLike;

interface SpeechWindow extends Window {
  SpeechRecognition?: SpeechRecognitionConstructor;
  webkitSpeechRecognition?: SpeechRecognitionConstructor;
}

function getSpeechRecognitionCtor(): SpeechRecognitionConstructor | null {
  if (typeof window === "undefined") return null;
  const win = window as SpeechWindow;
  return win.SpeechRecognition ?? win.webkitSpeechRecognition ?? null;
}

export default function AskPanel({ matchId }: { matchId: string }) {
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState("");
  const [loading, setLoading] = useState(false);
  const [listening, setListening] = useState(false);
  const [error, setError] = useState("");
  const user = useAuth();
  const speechSupported = Boolean(getSpeechRecognitionCtor());

  async function handleAsk(q?: string) {
    const qText = (q ?? question).trim();
    if (!qText) return;
    setLoading(true);
    setError("");
    setAnswer("");
    try {
      const res = await api.post<{ answer: string }>(
        `/matches/${encodeURIComponent(matchId)}/ask`,
        { question: qText }
      );
      setAnswer(res.answer);
    } catch (err: unknown) {
      setError(getErrorMessage(err, "Failed to get answer"));
    } finally {
      setLoading(false);
    }
  }

  function handleVoiceAsk() {
    const Ctor = getSpeechRecognitionCtor();
    if (!Ctor) return;
    const recognition = new Ctor();
    recognition.lang = "en-IN";
    recognition.interimResults = false;
    setListening(true);
    setError("");
    recognition.onresult = (event) => {
      const transcript = event.results?.[0]?.[0]?.transcript?.trim();
      setListening(false);
      if (transcript) {
        setQuestion(transcript);
        handleAsk(transcript);
      }
    };
    recognition.onerror = () => {
      setListening(false);
      setError("Could not recognize speech. Try typing your question.");
    };
    recognition.onend = () => setListening(false);
    recognition.start();
  }

  if (!user) {
    return (
      <div className="empty-state">
        <p>
          <Link to="/login">Log in</Link> to ask questions about this match.
        </p>
      </div>
    );
  }

  return (
    <div className="ask-panel">
      <div className="suggested-chips">
        {SUGGESTED.map((q) => (
          <button
            key={q}
            type="button"
            className="suggested-chip"
            onClick={() => {
              setQuestion(q);
              handleAsk(q);
            }}
          >
            {q}
          </button>
        ))}
      </div>

      <form
        onSubmit={(e) => {
          e.preventDefault();
          handleAsk();
        }}
        className="ask-form"
      >
        <label htmlFor="ask-input" className="sr-only">
          Question
        </label>
        <input
          id="ask-input"
          type="text"
          maxLength={ASK_MAX_LENGTH}
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder="Ask about this match..."
          aria-label="Ask a question"
        />
        {speechSupported && (
          <button
            type="button"
            className="btn-secondary"
            onClick={handleVoiceAsk}
            disabled={listening || loading}
            aria-label="Voice ask"
          >
            {listening ? "Listening..." : "Voice"}
          </button>
        )}
        <button type="submit" className="btn-primary" disabled={loading || !question.trim()}>
          {loading ? "..." : "Ask"}
        </button>
      </form>

      {loading && <LoadingSkeleton count={1} label="Loading answer" />}

      {error && <StatusAlert message={error} />}

      {answer && (
        <div className="answer-card">
          <p>{answer}</p>
        </div>
      )}
    </div>
  );
}
