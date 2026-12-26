package com.krikbuzz.ai.service;

import com.krikbuzz.common.config.AppProperties.LlmProperties;
import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.realtime.service.Broadcaster;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/** Asynchronous commentary generator with rate capping, numeric/name validation, and template fallback. */
@Service
public class CommentaryService {

    private static final Logger log = LoggerFactory.getLogger(CommentaryService.class);
    private static final int DEFAULT_MAX_CALLS_PER_MINUTE = 12;
    private static final int DEFAULT_TIMEOUT_MS = 2000;

    private static final Set<String> ALLOWED_STARTERS = Set.of(
            "A", "An", "The", "That", "This", "There", "Here", "What", "Such", "Absolute",
            "Audacious", "Beautiful", "Big", "Bold", "Bowled", "Brilliant", "Calm", "Caught",
            "Classic", "Clean", "Clinical", "Clipped", "Compact", "Controlled", "Cracking",
            "Crisp", "Crucial", "Dabbed", "Defended", "Delightful", "Driven", "Easy", "Edged",
            "Effortless", "Excellent", "Exquisite", "Fast", "Fierce", "Fine", "Flicked",
            "Four", "Full", "Gentle", "Glanced", "Good", "Graceful", "Great", "Guided",
            "Heavy", "High", "Huge", "In", "Into", "Just", "Left", "Length", "Lofted", "Lovely",
            "Low", "Magnificent", "Marvellous", "Marvelous", "Massive", "Neat", "Nice", "No",
            "On", "One", "Out", "Over", "Paced", "Patient", "Placed", "Powerful", "Pulled",
            "Pure", "Quick", "Quiet", "Right", "Sharp", "Short", "Silky", "Six", "Slogged",
            "Slow", "Slower", "Smart", "Smoked", "Solid", "Steered", "Straight", "Strong",
            "Stunning", "Sublime", "Superb", "Swept", "Terrific", "Tidy", "Tight", "Timed",
            "To", "Tucked", "Two", "Three", "Unbelievable", "Well", "Wide", "Wicket", "Worked",
            "Yorker", "Dot");

    private final LlmClient llmClient;
    private final Broadcaster broadcaster;
    private final BallRepository ballRepository;
    private final Clock clock;
    private final int maxCallsPerMinute;
    private final int timeoutMs;

    private int llmCallsThisMinute = 0;
    private long minuteWindowStart;

    @Autowired
    public CommentaryService(
            LlmClient llmClient,
            Broadcaster broadcaster,
            BallRepository ballRepository,
            LlmProperties llmProperties) {
        this(
                llmClient,
                broadcaster,
                ballRepository,
                Clock.systemUTC(),
                llmProperties != null && llmProperties.commentaryMaxPerMinute() > 0
                        ? llmProperties.commentaryMaxPerMinute()
                        : DEFAULT_MAX_CALLS_PER_MINUTE,
                llmProperties != null && llmProperties.commentaryTimeoutMs() > 0
                        ? llmProperties.commentaryTimeoutMs()
                        : DEFAULT_TIMEOUT_MS);
    }

    public CommentaryService(LlmClient llmClient, Broadcaster broadcaster, BallRepository ballRepository) {
        this(
                llmClient,
                broadcaster,
                ballRepository,
                Clock.systemUTC(),
                DEFAULT_MAX_CALLS_PER_MINUTE,
                DEFAULT_TIMEOUT_MS);
    }

    public CommentaryService(
            LlmClient llmClient,
            Broadcaster broadcaster,
            BallRepository ballRepository,
            Clock clock,
            int maxCallsPerMinute,
            int timeoutMs) {
        this.llmClient = llmClient;
        this.broadcaster = broadcaster;
        this.ballRepository = ballRepository;
        this.clock = clock;
        this.maxCallsPerMinute = maxCallsPerMinute;
        this.timeoutMs = timeoutMs;
        this.minuteWindowStart = clock.millis();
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
                    if (candidate != null) {
                        log.debug("Rejected LLM commentary output for seq {}: {}", ball.getSeq(), candidate);
                    }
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
                    "type", CricketConstants.BROADCAST_TYPE_COMMENTARY,
                    "seq", latest.getSeq(),
                    "text", text,
                    "source", source));
        } catch (Exception e) {
            log.warn("Commentary generation failed for seq {}: {}", ball.getSeq(), e.getMessage());
        }
    }

    public synchronized boolean tryConsumeQuota() {
        long now = clock.millis();
        if (now - minuteWindowStart >= 60_000L) {
            minuteWindowStart = now;
            llmCallsThisMinute = 0;
        }
        if (llmCallsThisMinute >= maxCallsPerMinute) {
            return false;
        }
        llmCallsThisMinute++;
        return true;
    }

    private String callLlm(Ball ball) {
        String system = "You are a cricket commentator. Reply with exactly one sentence under "
                + CricketConstants.COMMENTARY_MAX_WORDS
                + " words. Use only the ball data provided. Do not invent numbers or player names.";
        String user = String.format(
                "Ball data: batter=%s, nonStriker=%s, bowler=%s, runsBat=%d, extras=%d, "
                        + "extraType=%s, wicketType=%s, playerOut=%s, over=%d, ballInOver=%d",
                ball.getBatter(), ball.getNonStriker(), ball.getBowler(),
                ball.getRunsBat(), ball.getExtras(), ball.getExtraType(),
                ball.getWicketType(), ball.getPlayerOut(), ball.getOverNo(), ball.getBallInOver());
        return llmClient.complete(system, user, timeoutMs);
    }

    public boolean isValid(String text, Ball ball) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String trimmed = text.trim();
        String[] words = trimmed.split("\\s+");
        if (words.length >= CricketConstants.COMMENTARY_MAX_WORDS) {
            return false;
        }

        long sentenceEnds = trimmed.chars().filter(c -> c == '.' || c == '!' || c == '?').count();
        if (sentenceEnds > 1) {
            return false;
        }

        Set<String> allowedNumbers = new HashSet<>(List.of(
                String.valueOf(ball.getRunsBat()),
                String.valueOf(ball.getExtras()),
                String.valueOf(ball.getRunsBat() + ball.getExtras()),
                String.valueOf(ball.getOverNo()),
                String.valueOf(ball.getBallInOver())));
        Matcher numMatcher = Pattern.compile("\\d+").matcher(trimmed);
        while (numMatcher.find()) {
            if (!allowedNumbers.contains(numMatcher.group())) {
                return false;
            }
        }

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

    public String template(Ball ball) {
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
        if (CricketConstants.EXTRA_WIDE.equals(ball.getExtraType())) {
            return "Wide delivery by " + ball.getBowler() + ", " + ball.getExtras() + " extra"
                    + (ball.getExtras() > 1 ? "s" : "") + ".";
        }
        if (CricketConstants.EXTRA_NO_BALL.equals(ball.getExtraType())) {
            return "No-ball from " + ball.getBowler() + ", " + runs + " total run"
                    + (runs == 1 ? "" : "s") + ".";
        }
        if (runs == 0) {
            return "Dot ball, tight line from " + ball.getBowler() + ".";
        }
        return ball.getBatter() + " collects " + runs + " run" + (runs > 1 ? "s" : "") + ".";
    }
}
