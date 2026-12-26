import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import ChatPanel from "./ChatPanel";
import * as auth from "../../api/auth";
import { api, ApiError } from "../../api/client";

describe("ChatPanel", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("renders chat messages as plain text without HTML execution", async () => {
    vi.spyOn(auth, "getUser").mockReturnValue(null);
    vi.spyOn(api, "get").mockResolvedValue({
      messages: [
        {
          id: 1,
          matchId: "demo",
          userId: 2,
          name: "Fan One",
          text: "<img src=x onerror=alert(1)> hello",
          createdAt: "2026-12-26T10:00:00Z",
        },
      ],
    });

    const { container } = render(
      <MemoryRouter>
        <ChatPanel matchId="demo" />
      </MemoryRouter>
    );

    expect(await screen.findByText("<img src=x onerror=alert(1)> hello")).toBeInTheDocument();
    expect(container.querySelector("img")).toBeNull();
  });

  it("keeps typed text and shows clear errors on 422 and 429", async () => {
    const user = userEvent.setup();
    vi.spyOn(auth, "getUser").mockReturnValue({
      id: 2,
      email: "fan@test.local",
      name: "Fan",
      role: "FAN",
    });
    vi.spyOn(api, "get").mockResolvedValue({ messages: [] });
    const postSpy = vi
      .spyOn(api, "post")
      .mockRejectedValueOnce(new ApiError(422, "unprocessable_entity", "Blocked", {}))
      .mockRejectedValueOnce(
        new ApiError(429, "rate_limited", "Rate limited. Try again in 7 seconds", {})
      );

    render(
      <MemoryRouter>
        <ChatPanel matchId="demo" />
      </MemoryRouter>
    );

    const input = await screen.findByLabelText("Chat message");
    await user.type(input, "bad words");
    await user.click(screen.getByRole("button", { name: "Send" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Message blocked by moderation.");
    expect(input).toHaveValue("bad words");

    await user.clear(input);
    await user.type(input, "fast msg");
    await user.click(screen.getByRole("button", { name: "Send" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Try again in 7 seconds");
    expect(input).toHaveValue("fast msg");
    expect(postSpy).toHaveBeenCalledTimes(2);
  });
});
