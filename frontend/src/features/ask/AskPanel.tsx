import { useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api/client";
import { getUser } from "../../api/auth";

const SUGGESTED = [
  "What is the current score?",
  "Who is the top scorer?",
  "Who is the best bowler?",
  "What happened in the last over?",
  "What is the target?",
];

function getSpeechRecognitionCtor(): any {
  if (typeof window === "undefined") return null;
  return (window as any).SpeechRecognition || (window as any).webkitSpeechRecognition || null;
}

export default function AskPanel({ matchId }: { matchId: string }) {
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState("");
  const [loading, setLoading] = useState(false);
  const [listening, setListening] = useState(false);
  const [error, setError] = useState("");
  const user = getUser();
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
    } catch (err: any) {
      setError(err?.message || "Failed to get answer");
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
    recognition.onresult = (event: any) => {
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
          maxLength={200}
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

      {loading && <div className="skeleton-box" aria-label="Loading answer" />}

      {error && (
        <div className="alert alert-error" role="alert">
          {error}
        </div>
      )}

      {answer && (
        <div className="answer-card">
          <p>{answer}</p>
        </div>
      )}
    </div>
  );
}
