import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { ApiError, api, getErrorMessage } from "../../api/client";
import type { ChatMessageData } from "../../api/types";
import LoadingSkeleton from "../../components/LoadingSkeleton";
import StatusAlert from "../../components/StatusAlert";
import { CHAT_MAX_LENGTH, DEFAULT_RATE_LIMIT_WAIT_SECONDS } from "../../constants/cricket";
import { useAuth } from "../../hooks/useAuth";
import { useOnlineRetry } from "../../hooks/useOnlineRetry";

interface ChatPanelProps {
  matchId: string;
  incomingMessages?: ChatMessageData[];
  incomingMessage?: ChatMessageData | null;
}

export default function ChatPanel({
  matchId,
  incomingMessages = [],
  incomingMessage = null,
}: ChatPanelProps) {
  const [fetchedMessages, setFetchedMessages] = useState<ChatMessageData[]>([]);
  const [sentMessages, setSentMessages] = useState<ChatMessageData[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [text, setText] = useState("");
  const [sending, setSending] = useState(false);
  const [submitError, setSubmitError] = useState("");
  const [waitSeconds, setWaitSeconds] = useState(0);
  const [atBottom, setAtBottom] = useState(true);
  const [seenCount, setSeenCount] = useState(0);
  const [reloadCount, setReloadCount] = useState(0);

  const listRef = useRef<HTMLDivElement>(null);
  const atBottomRef = useRef(true);
  const user = useAuth();

  const messages = useMemo(() => {
    const byId = new Map<number, ChatMessageData>();
    for (const msg of fetchedMessages) {
      byId.set(msg.id, msg);
    }
    for (const msg of incomingMessages) {
      byId.set(msg.id, msg);
    }
    if (incomingMessage) {
      byId.set(incomingMessage.id, incomingMessage);
    }
    for (const msg of sentMessages) {
      byId.set(msg.id, msg);
    }
    return Array.from(byId.values());
  }, [fetchedMessages, incomingMessages, incomingMessage, sentMessages]);

  const hasNewBelow = !atBottom && messages.length > seenCount;

  const isScrollAtBottom = () => {
    const el = listRef.current;
    if (!el) return true;
    return el.scrollHeight - el.scrollTop - el.clientHeight < 50;
  };

  const scrollToBottom = () => {
    const el = listRef.current;
    if (el) {
      el.scrollTop = el.scrollHeight;
    }
    atBottomRef.current = true;
    setAtBottom(true);
    setSeenCount(messages.length);
  };

  const retry = useCallback(() => {
    setLoading(true);
    setError("");
    setReloadCount((n) => n + 1);
  }, []);

  useOnlineRetry(Boolean(error), retry);

  useEffect(() => {
    let active = true;
    api
      .get<{ messages: ChatMessageData[] }>(`/matches/${encodeURIComponent(matchId)}/chat`)
      .then((res) => {
        if (!active) return;
        const loaded = res.messages ?? [];
        setFetchedMessages(loaded);
        setSeenCount(loaded.length);
        setError("");
      })
      .catch((err: unknown) => {
        if (!active) return;
        setError(getErrorMessage(err, "Failed to load chat"));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [matchId, reloadCount]);

  useEffect(() => {
    if (atBottomRef.current && listRef.current) {
      listRef.current.scrollTop = listRef.current.scrollHeight;
    }
  }, [messages.length]);

  async function handleSend(e: React.FormEvent) {
    e.preventDefault();
    if (!text.trim()) return;
    setSending(true);
    setSubmitError("");
    setWaitSeconds(0);
    try {
      const msg = await api.post<ChatMessageData>(`/matches/${encodeURIComponent(matchId)}/chat`, {
        text,
      });
      setSentMessages((prev) => (prev.some((m) => m.id === msg.id) ? prev : [...prev, msg]));
      setText("");
      atBottomRef.current = true;
      setAtBottom(true);
    } catch (err: unknown) {
      if (err instanceof ApiError && err.status === 422) {
        setSubmitError("Message blocked by moderation.");
      } else if (err instanceof ApiError && err.status === 429) {
        const match = err.message.match(/(\d+)\s*seconds?/);
        setWaitSeconds(match ? parseInt(match[1], 10) : DEFAULT_RATE_LIMIT_WAIT_SECONDS);
        setSubmitError(err.message || "Rate limited. Please wait.");
      } else {
        setSubmitError(getErrorMessage(err, "Failed to send message"));
      }
    } finally {
      setSending(false);
    }
  }

  if (loading) {
    return <LoadingSkeleton count={2} label="Loading chat" />;
  }

  if (error) {
    return <StatusAlert message={error} onRetry={retry} />;
  }

  return (
    <div className="card chat-panel">
      <div
        ref={listRef}
        className="chat-messages"
        onScroll={() => {
          const bottom = isScrollAtBottom();
          atBottomRef.current = bottom;
          setAtBottom(bottom);
          if (bottom) {
            setSeenCount(messages.length);
          }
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
              {waitSeconds > 0 &&
                !submitError.includes(`${waitSeconds}`) &&
                ` (wait ${waitSeconds}s)`}
            </p>
          )}
          <div className="chat-input-row">
            <label htmlFor="chat-input" className="sr-only">
              Message
            </label>
            <input
              id="chat-input"
              type="text"
              maxLength={CHAT_MAX_LENGTH}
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
