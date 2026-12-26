import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import AskPanel from "./AskPanel";
import * as auth from "../../api/auth";
import { api, ApiError } from "../../api/client";

interface MockSpeechWindow extends Window {
  SpeechRecognition?: new () => object;
}

describe("AskPanel", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("prompts guests to log in", () => {
    vi.spyOn(auth, "getUser").mockReturnValue(null);
    render(
      <MemoryRouter>
        <AskPanel matchId="demo" />
      </MemoryRouter>
    );
    expect(screen.getByRole("link", { name: /Log in/i })).toBeInTheDocument();
  });

  it("sends suggested question and displays answer or 429 error", async () => {
    const user = userEvent.setup();
    vi.spyOn(auth, "getUser").mockReturnValue({
      id: 2,
      email: "fan@test.local",
      name: "Fan",
      role: "FAN",
    });
    vi.spyOn(api, "post")
      .mockResolvedValueOnce({ answer: "Current score: 42/1 in 5.0 overs (run rate 8.40)." })
      .mockRejectedValueOnce(
        new ApiError(429, "rate_limited", "Rate limited. Try again in 20 seconds", {})
      );

    render(
      <MemoryRouter>
        <AskPanel matchId="demo" />
      </MemoryRouter>
    );

    await user.click(screen.getByRole("button", { name: "What is the current score?" }));
    expect(await screen.findByText(/42\/1 in 5\.0 overs/)).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Who is the top scorer?" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Try again in 20 seconds");
    expect(screen.queryByRole("button", { name: /Voice ask/i })).not.toBeInTheDocument();
  });

  it("shows Voice ask button only when SpeechRecognition is supported", () => {
    vi.spyOn(auth, "getUser").mockReturnValue({
      id: 2,
      email: "fan@test.local",
      name: "Fan",
      role: "FAN",
    });
    const speechWin = window as MockSpeechWindow;
    speechWin.SpeechRecognition = class MockSpeech {};
    try {
      render(
        <MemoryRouter>
          <AskPanel matchId="demo" />
        </MemoryRouter>
      );
      expect(screen.getByRole("button", { name: /Voice ask/i })).toBeInTheDocument();
    } finally {
      delete speechWin.SpeechRecognition;
    }
  });

  it("submits spoken Voice Ask transcript to /ask", async () => {
    const user = userEvent.setup();
    vi.spyOn(auth, "getUser").mockReturnValue({
      id: 2,
      email: "fan@test.local",
      name: "Fan",
      role: "FAN",
    });
    const postSpy = vi.spyOn(api, "post").mockResolvedValue({ answer: "Current run rate: 9.00." });

    const speechWin = window as MockSpeechWindow;
    speechWin.SpeechRecognition = class MockSpeech {
      lang = "";
      interimResults = false;
      onresult: ((ev: { results: Array<Array<{ transcript: string }>> }) => void) | null = null;
      onerror: (() => void) | null = null;
      onend: (() => void) | null = null;
      start() {
        this.onresult?.({ results: [[{ transcript: "What is the run rate?" }]] });
      }
    };

    try {
      render(
        <MemoryRouter>
          <AskPanel matchId="demo" />
        </MemoryRouter>
      );
      await user.click(screen.getByRole("button", { name: /Voice ask/i }));
      expect(postSpy).toHaveBeenCalledWith("/matches/demo/ask", {
        question: "What is the run rate?",
      });
      expect(await screen.findByText("Current run rate: 9.00.")).toBeInTheDocument();
    } finally {
      delete speechWin.SpeechRecognition;
    }
  });
});
