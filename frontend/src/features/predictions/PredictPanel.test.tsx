import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import PredictPanel from "./PredictPanel";
import * as auth from "../../api/auth";
import { api, ApiError } from "../../api/client";

describe("PredictPanel", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("prompts guests to log in", () => {
    vi.spyOn(auth, "getUser").mockReturnValue(null);
    render(
      <MemoryRouter>
        <PredictPanel
          matchId="demo"
          nextOver={{ innings: 1, over: 2 }}
          onRefreshMatch={async () => {}}
        />
      </MemoryRouter>
    );
    expect(screen.getByRole("link", { name: /Log in to predict/i })).toBeInTheDocument();
  });

  it("handles 409 conflict cleanly and refreshes state", async () => {
    const user = userEvent.setup();
    vi.spyOn(auth, "getUser").mockReturnValue({
      id: 2,
      email: "fan@test.local",
      name: "Fan",
      role: "FAN",
    });
    vi.spyOn(api, "get").mockResolvedValue({ predictions: [] });
    vi.spyOn(api, "post").mockRejectedValue(
      new ApiError(409, "conflict", "Over has already started", {})
    );
    const refreshMock = vi.fn().mockResolvedValue(undefined);

    render(
      <MemoryRouter>
        <PredictPanel
          matchId="demo"
          nextOver={{ innings: 1, over: 2 }}
          onRefreshMatch={refreshMock}
        />
      </MemoryRouter>
    );

    await user.click(await screen.findByRole("button", { name: /6-10 runs/i }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Over has already started");
    expect(refreshMock).toHaveBeenCalled();
  });
});
