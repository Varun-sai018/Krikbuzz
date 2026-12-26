import { describe, it, expect, vi, beforeEach } from "vitest";
import { api } from "./client";
import { getToken, getUser, setAuth } from "./auth";

describe("api client", () => {
  beforeEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it("clears stale auth session when a non-auth endpoint returns 401", async () => {
    setAuth("stale-jwt-token", { id: 4, email: "old@test.local", name: "Old", role: "FAN" });
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 401,
        json: async () => ({
          error: { code: "unauthenticated", message: "Authentication required" },
        }),
      })
    );

    await expect(
      api.post("/matches/demo/predictions", { innings: 1, over: 2, bucket: "0-5" })
    ).rejects.toThrow("Authentication required");
    expect(getToken()).toBeNull();
    expect(getUser()).toBeNull();
  });
});
