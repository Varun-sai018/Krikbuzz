import { getToken } from "./auth";

const API_BASE = import.meta.env.VITE_API_BASE ?? "/api";

export class ApiError extends Error {
  status: number;
  code: string;
  response: { status: number; data: any };

  constructor(status: number, code: string, message: string, data: any) {
    super(message);
    this.status = status;
    this.code = code;
    this.response = { status, data };
  }
}

export const api = {
  get: async <T = any>(path: string): Promise<T> => {
    const token = getToken();
    const res = await fetch(`${API_BASE}${path}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });
    return handleJson<T>(res);
  },
  post: async <T = any>(path: string, body?: unknown): Promise<T> => {
    const token = getToken();
    const res = await fetch(`${API_BASE}${path}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    return handleJson<T>(res);
  },
};

async function handleJson<T>(res: Response): Promise<T> {
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    const code = data?.error?.code || "http_error";
    const message = data?.error?.message || `Request failed (${res.status})`;
    throw new ApiError(res.status, code, message, data);
  }
  return data as T;
}
