import { renderHook, act, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { useMatchSocket } from "./useMatchSocket";

class FakeWebSocket {
  static instances: FakeWebSocket[] = [];
  static OPEN = 1;
  static CONNECTING = 0;

  readonly url: string;
  readyState = FakeWebSocket.OPEN;
  onopen: (() => void) | null = null;
  onmessage: ((ev: MessageEvent<string>) => void) | null = null;
  onerror: (() => void) | null = null;
  onclose: (() => void) | null = null;
  closed = false;

  constructor(url: string) {
    this.url = url;
    FakeWebSocket.instances.push(this);
  }

  close() {
    this.closed = true;
    this.readyState = 3;
    this.onclose?.();
  }
}

describe("useMatchSocket", () => {
  beforeEach(() => {
    localStorage.clear();
    FakeWebSocket.instances = [];
    vi.restoreAllMocks();
    vi.stubGlobal("WebSocket", FakeWebSocket);
  });

  it("restores cached scorecard offline and replays from latest ball seq on reconnect", async () => {
    const match = {
      id: "demo",
      teamA: "Mumbai Mavericks",
      teamB: "Chennai Chargers",
      status: "LIVE",
      currentInnings: 1,
      lastSeq: 1,
      score: { runs: 4, wickets: 0, legalBalls: 1, overs: "0.1", runRate: 24, target: null },
      nextPredictableOver: { innings: 1, over: 2 },
    };
    const ball1 = {
      type: "ball",
      seq: 1,
      matchId: "demo",
      innings: 1,
      over: 1,
      ballInOver: 1,
      batter: "Aarav",
      nonStriker: "Bhavik",
      bowler: "Zahir",
      runsBat: 4,
      extras: 0,
      extraType: null,
      wicket: null,
      commentary: null,
      score: match.score,
    };

    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce({ ok: true, json: async () => match })
      .mockResolvedValueOnce({ ok: true, json: async () => ({ balls: [ball1] }) });
    vi.stubGlobal("fetch", fetchMock);

    const { result, unmount } = renderHook(() => useMatchSocket("demo"));

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(FakeWebSocket.instances).toHaveLength(1);
    expect(FakeWebSocket.instances[0].url).toContain("since=1");

    act(() => {
      FakeWebSocket.instances[0].onopen?.();
    });
    expect(result.current.status).toBe("Live");

    const ball2 = {
      ...ball1,
      seq: 2,
      ballInOver: 2,
      runsBat: 6,
      score: { runs: 10, wickets: 0, legalBalls: 2, overs: "0.2", runRate: 30, target: null },
    };
    act(() => {
      FakeWebSocket.instances[0].onmessage?.({
        data: JSON.stringify(ball2),
      } as MessageEvent<string>);
    });
    expect(result.current.score?.runs).toBe(10);

    // Simulate going offline and returning online: WS must reconnect with updated since=2
    act(() => {
      Object.defineProperty(navigator, "onLine", { value: false, configurable: true });
      window.dispatchEvent(new Event("offline"));
    });
    expect(result.current.status).toBe("Offline");
    expect(FakeWebSocket.instances[0].closed).toBe(true);

    act(() => {
      Object.defineProperty(navigator, "onLine", { value: true, configurable: true });
      window.dispatchEvent(new Event("online"));
    });
    expect(FakeWebSocket.instances).toHaveLength(2);
    expect(FakeWebSocket.instances[1].url).toContain("since=2");
    unmount();

    // Unmount and re-mount while initial fetch fails (offline reload): must load cached 10 runs cleanly
    fetchMock.mockRejectedValue(new Error("Network down"));
    const second = renderHook(() => useMatchSocket("demo"));
    await waitFor(() => expect(second.result.current.loading).toBe(false));
    expect(second.result.current.status).toBe("Offline");
    expect(second.result.current.score?.runs).toBe(10);
    second.unmount();
  });
});
