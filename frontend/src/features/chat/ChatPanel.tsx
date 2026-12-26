import { useCallback, useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api/client";
import type { ChatMessageData } from "../../api/types";
import { getUser } from "../../api/auth";

interface ChatPanelProps {
  matchId: string;
  incomingMessage?: ChatMessageData | null;
}

export default function ChatPanel({ matchId, incomingMessage }: ChatPanelProps) {
  const [messages, setMessages] = useState<ChatMessageData[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [text, setText] = useState("");
  const [sending, setSending] = useState(false);
  const [submitError, setSubmitError] = useState("");
  const [waitSeconds, setWaitSeconds] = useState(0);
  const [hasNewBelow, setHasNewBelow] = useState(false);

  const listRef = useRef<HTMLDivElement>(null);
  const atBottomRef = useRef(true);
  const user = getUser();

  const isAtBottom = () => {
    const el = listRef.current;
    if (!el) return true;
    return el.scrollHeight - el.scrollTop - el.clientHeight < 50;
  };

  const scrollToBottom = () => {
    const el = listRef.current;
    if (el) {
      el.scrollTop = el.scrollHeight;
      setHasNewBelow(false);
    }
  };

  const loadMessages = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const res = await api.get<{ messages: ChatMessageData[] }>(
        `/matches/${encodeURIComponent(matchId)}/chat`
      );
      setMessages(res.messages ?? []);
    } catch (err: any) {
      setError(err?.message || "Failed to load chat");
    } finally {
      setLoading(false);
    }
  }, [matchId]);

  useEffect(() => {
    loadMessages();
  }, [loadMessages]);

  useEffect(() => {
    if (!incomingMessage) return;
    setMessages((prev) => {
      if (prev.some((m) => m.id === incomingMessage.id)) {
        return prev;
      }
      return [...prev, incomingMessage];
    });
  }, [incomingMessage]);

  useEffect(() => {
    if (atBottomRef.current) {
      scrollToBottom();
    } else if (messages.length > 0) {
      setHasNewBelow(true);
    }
  }, [messages]);

  async function handleSend(e: React.FormEvent) {
    e.preventDefault();
    if (!text.trim()) return;
    setSending(true);
    setSubmitError("");
    setWaitSeconds(0);
    try {
      const msg = await api.post<ChatMessageData>(
        `/matches/${encodeURIComponent(matchId)}/chat`,
        { text }
      );
      setMessages((prev) => (prev.some((m) => m.id === msg.id) ? prev : [...prev, msg]));
      setText("");
      atBottomRef.current = true;
    } catch (err: any) {
      if (err.status === 422) {
        setSubmitError("Message blocked by moderation.");
      } else if (err.status === 429) {
        const match = err.message?.match(/(\d+)\s*seconds?/);
        setWaitSeconds(match ? parseInt(match[1], 10) : 10);
        setSubmitError(err.message || "Rate limited. Please wait.");
      } else {
        setSubmitError(err?.message || "Failed to send message");
      }
    } finally {
      setSending(false);
    }
  }

  if (loading) {
    return (
      <div className="chat-panel">
        <div className="skeleton-box" aria-label="Loading chat" />
        <div className="skeleton-box" />
      </div>
    );
  }

  if (error) {
    return (
      <div className="chat-panel">
        <div className="alert alert-error">
          <span>{error}</span>
          <button type="button" className="btn-secondary" onClick={loadMessages}>
            Retry
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="card chat-panel">
      <div
        ref={listRef}
        className="chat-messages"
        onScroll={() => {
          const atBottom = isAtBottom();
          atBottomRef.current = atBottom;
          if (atBottom) setHasNewBelow(false);
        }}
      >
        {messages.length === 0 && (
          <div className="empty-state">
            <p>No messages yet. Be the first to chat!</p>
          </div>
        )}
        {messages.map((m) => (
          <div key={m.id} className="chat-message">
            <span className="chat-name">{m.name}</span>
            <span className="chat-text">{m.text}</span>
          </div>
        ))}
      </div>

      {hasNewBelow && (
        <button type="button" className="btn-secondary chat-jump-btn" onClick={scrollToBottom}>
          Jump to latest messages ↓
        </button>
      )}

      {!user && (
        <div className="chat-guest-prompt">
          <p>
            <Link to="/login">Log in</Link> to join the conversation.
          </p>
        </div>
      )}

      {user && (
        <form onSubmit={handleSend} className="chat-form">
          {submitError && (
            <p className="alert alert-error" role="alert">
              {submitError}
              {waitSeconds > 0 && !submitError.includes(`${waitSeconds}`) && ` (wait ${waitSeconds}s)`}
            </p>
          )}
          <div className="chat-input-row">
            <label htmlFor="chat-input" className="sr-only">
              Message
            </label>
            <input
              id="chat-input"
              type="text"
              maxLength={200}
              value={text}
              onChange={(e) => setText(e.target.value)}
              placeholder="Type a message..."
              aria-label="Chat message"
            />
            <button type="submit" className="btn-primary" disabled={sending || !text.trim()}>
              {sending ? "..." : "Send"}
            </button>
          </div>
        </form>
      )}
    </div>
  );
}
