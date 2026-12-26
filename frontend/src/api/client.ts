import { clearAuth, getToken } from "./auth";

const API_BASE = import.meta.env.VITE_API_BASE ?? "/api";

interface ErrorPayload {
  error?: {
    code?: string;
    message?: string;
  };
}

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly response: { status: number; data: unknown };

  constructor(status: number, code: string, message: string, data: unknown) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.response = { status, data };
  }
}

export function getErrorMessage(err: unknown, fallback: string): string {
  if (err instanceof Error && err.message) {
    return err.message;
  }
  return fallback;
}

export const api = {
  get: async <T>(path: string): Promise<T> => {
    const token = getToken();
    const res = await fetch(`${API_BASE}${path}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });
    return handleJson<T>(res, path, Boolean(token));
  },
  post: async <T>(path: string, body?: unknown): Promise<T> => {
    const token = getToken();
    const res = await fetch(`${API_BASE}${path}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    return handleJson<T>(res, path, Boolean(token));
  },
};

async function handleJson<T>(res: Response, path: string, hadToken: boolean): Promise<T> {
  const raw: unknown = await res.json().catch(() => ({}));
  if (!res.ok) {
    if (res.status === 401 && hadToken && !path.startsWith("/auth/")) {
      clearAuth();
    }
    const payload = typeof raw === "object" && raw !== null ? (raw as ErrorPayload) : {};
    const code = payload.error?.code ?? "http_error";
    const message = payload.error?.message ?? `Request failed (${res.status})`;
    throw new ApiError(res.status, code, message, raw);
  }
  return raw as T;
}
