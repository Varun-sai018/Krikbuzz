package com.krikbuzz.ai;

import com.krikbuzz.match.Ball;
import com.krikbuzz.match.BallRepository;
import com.krikbuzz.realtime.Broadcaster;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class CommentaryService {

    private static final Logger log = LoggerFactory.getLogger(CommentaryService.class);
    private static final int MAX_LLM_CALLS_PER_MINUTE = 12;
    private static final int LLM_TIMEOUT_MS = 2000;
    private static final Set<String> ALLOWED_STARTERS = Set.of(
            "A", "An", "The", "What", "Great", "Brilliant", "Good", "Nice", "Big", "Huge",
            "Sharp", "Clean", "Quick", "Tight", "Solid", "Four", "Six", "Wide", "Dot",
            "Out", "Bowled", "Caught", "Wicket", "No", "One", "Two", "Three", "Over", "Well"
    );

    private final LlmClient llmClient;
    private final Broadcaster broadcaster;
    private final BallRepository ballRepository;
    private int llmCallsThisMinute = 0;
    private long minuteWindowStart = System.currentTimeMillis();

    public CommentaryService(LlmClient llmClient, Broadcaster broadcaster, BallRepository ballRepository) {
        this.llmClient = llmClient;
        this.broadcaster = broadcaster;
        this.ballRepository = ballRepository;
    }

    @Async("commentaryExecutor")
    public void generate(String matchId, Ball ball) {
        try {
            String text;
            String source;

            boolean canCallLlm = llmClient.isConfigured()
                    && broadcaster.hasSubscribers(matchId)
                    && tryConsumeQuota();

            if (canCallLlm) {
                String candidate = callLlm(ball);
                if (candidate != null && isValid(candidate, ball)) {
                    text = candidate.trim();
                    source = "llm";
                } else {
                    text = template(ball);
                    source = "template";
                }
            } else {
                text = template(ball);
                source = "template";
            }

            Ball latest = ballRepository.findByMatchIdAndSeq(matchId, ball.getSeq()).orElse(ball);
            latest.setCommentary(text);
            latest.setCommentarySource(source);
            ballRepository.save(latest);

            broadcaster.broadcastEvent(matchId, Map.of(
                    "type", "commentary",
                    "seq", latest.getSeq(),
                    "text", text,
                    "source", source
            ));
        } catch (Exception e) {
            log.warn("Commentary generation failed for seq {}: {}", ball.getSeq(), e.getMessage());
        }
    }

    synchronized boolean tryConsumeQuota() {
        long now = System.currentTimeMillis();
        if (now - minuteWindowStart >= 60_000) {
            minuteWindowStart = now;
            llmCallsThisMinute = 0;
        }
        if (llmCallsThisMinute >= MAX_LLM_CALLS_PER_MINUTE) {
            return false;
        }
        llmCallsThisMinute++;
        return true;
    }

    private String callLlm(Ball ball) {
        String system = "You are a cricket commentator. Reply with exactly one sentence under 25 words. "
                + "Use only the ball data provided. Do not invent numbers or player names.";
        String user = String.format(
                "Ball data: batter=%s, nonStriker=%s, bowler=%s, runsBat=%d, extras=%d, "
                        + "extraType=%s, wicketType=%s, playerOut=%s, over=%d, ballInOver=%d",
                ball.getBatter(), ball.getNonStriker(), ball.getBowler(),
                ball.getRunsBat(), ball.getExtras(), ball.getExtraType(),
                ball.getWicketType(), ball.getPlayerOut(), ball.getOverNo(), ball.getBallInOver());
        return llmClient.complete(system, user, LLM_TIMEOUT_MS);
    }

    boolean isValid(String text, Ball ball) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String trimmed = text.trim();
        String[] words = trimmed.split("\\s+");
        if (words.length >= 25) {
            return false;
        }

        // At most one sentence terminator
        long sentenceEnds = trimmed.chars().filter(c -> c == '.' || c == '!' || c == '?').count();
        if (sentenceEnds > 1) {
            return false;
        }

        // Reject any number not present in this ball's fields
        Set<String> allowedNumbers = new HashSet<>(java.util.List.of(
                String.valueOf(ball.getRunsBat()),
                String.valueOf(ball.getExtras()),
                String.valueOf(ball.getRunsBat() + ball.getExtras()),
                String.valueOf(ball.getOverNo()),
                String.valueOf(ball.getBallInOver())
        ));
        Matcher numMatcher = Pattern.compile("\\d+").matcher(trimmed);
        while (numMatcher.find()) {
            if (!allowedNumbers.contains(numMatcher.group())) {
                return false;
            }
        }

        // Reject capitalized player-like names not in this ball's players
        Set<String> allowedNames = new HashSet<>();
        if (ball.getBatter() != null) allowedNames.add(ball.getBatter());
        if (ball.getNonStriker() != null) allowedNames.add(ball.getNonStriker());
        if (ball.getBowler() != null) allowedNames.add(ball.getBowler());
        if (ball.getPlayerOut() != null) allowedNames.add(ball.getPlayerOut());

        Matcher nameMatcher = Pattern.compile("\\b[A-Z][a-z]{2,}\\b").matcher(trimmed);
        while (nameMatcher.find()) {
            String word = nameMatcher.group();
            if (nameMatcher.start() == 0 && ALLOWED_STARTERS.contains(word)) {
                continue;
            }
            if (!allowedNames.contains(word)) {
                return false;
            }
        }
        return true;
    }

    String template(Ball ball) {
        int runs = ball.getRunsBat() + ball.getExtras();
        if (ball.getWicketType() != null) {
            return ball.getBowler() + " strikes, " + ball.getPlayerOut() + " is out (" + ball.getWicketType() + ")!";
        }
        if (ball.getRunsBat() == 4) {
            return ball.getBatter() + " drives it cleanly for four!";
        }
        if (ball.getRunsBat() == 6) {
            return ball.getBatter() + " launches it over the rope for six!";
        }
        if ("wide".equals(ball.getExtraType())) {
            return "Wide delivery by " + ball.getBowler() + ", " + ball.getExtras() + " extra"
                    + (ball.getExtras() > 1 ? "s" : "") + ".";
        }
        if ("no-ball".equals(ball.getExtraType())) {
            return "No-ball from " + ball.getBowler() + ", " + runs + " total run"
                    + (runs == 1 ? "" : "s") + ".";
        }
        if (runs == 0) {
            return "Dot ball, tight line from " + ball.getBowler() + ".";
        }
        return ball.getBatter() + " collects " + runs + " run" + (runs > 1 ? "s" : "") + ".";
    }
}
