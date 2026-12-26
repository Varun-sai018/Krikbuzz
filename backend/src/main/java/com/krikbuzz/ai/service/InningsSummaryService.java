package com.krikbuzz.ai.service;

import com.krikbuzz.common.config.AppProperties.LlmProperties;
import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.realtime.service.Broadcaster;
import java.util.ArrayList;
import java.util.HashMap;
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

/** Computes factual innings highlights in Java and optionally phrases them via LLM. */
@Service
public class InningsSummaryService {

    private static final Logger log = LoggerFactory.getLogger(InningsSummaryService.class);
    private static final int DEFAULT_TIMEOUT_MS = 2000;

    private final BallRepository ballRepository;
    private final Broadcaster broadcaster;
    private final LlmClient llmClient;
    private final int timeoutMs;

    @Autowired
    public InningsSummaryService(
            BallRepository ballRepository,
            Broadcaster broadcaster,
            LlmClient llmClient,
            LlmProperties llmProperties) {
        this(
                ballRepository,
                broadcaster,
                llmClient,
                llmProperties != null && llmProperties.summaryTimeoutMs() > 0
                        ? llmProperties.summaryTimeoutMs()
                        : DEFAULT_TIMEOUT_MS);
    }

    public InningsSummaryService(BallRepository ballRepository, Broadcaster broadcaster, LlmClient llmClient) {
        this(ballRepository, broadcaster, llmClient, DEFAULT_TIMEOUT_MS);
    }

    public InningsSummaryService(
            BallRepository ballRepository, Broadcaster broadcaster, LlmClient llmClient, int timeoutMs) {
        this.ballRepository = ballRepository;
        this.broadcaster = broadcaster;
        this.llmClient = llmClient;
        this.timeoutMs = timeoutMs;
    }

    @Async("commentaryExecutor")
    public void generateAndBroadcast(String matchId, int inningsNo) {
        List<Ball> balls = ballRepository.findByMatchInningsOrderBySeqAsc(matchId, inningsNo);
        if (balls.isEmpty()) {
            return;
        }
        List<String> highlights = buildHighlights(balls);
        broadcaster.broadcastEvent(matchId, Map.of(
                "type", CricketConstants.BROADCAST_TYPE_SUMMARY,
                "innings", inningsNo,
                "highlights", highlights));
    }

    public List<String> buildHighlights(List<Ball> balls) {
        List<String> templateLines = computeTemplateHighlights(balls);
        if (!llmClient.isConfigured()) {
            return templateLines;
        }
        try {
            String system = "Rewrite these " + CricketConstants.SUMMARY_HIGHLIGHT_COUNT
                    + " cricket innings highlights into " + CricketConstants.SUMMARY_HIGHLIGHT_COUNT
                    + " concise bullet lines (one per line). Keep every single number exact and do not add new numbers.";
            String user = String.join("\n", templateLines);
            String reply = llmClient.complete(system, user, timeoutMs);
            if (reply != null && numbersMatch(reply, templateLines)) {
                List<String> lines = reply.lines()
                        .map(l -> l.replaceFirst("^[-*•\\d.)\\s]+", "").trim())
                        .filter(l -> !l.isBlank())
                        .limit(CricketConstants.SUMMARY_HIGHLIGHT_COUNT)
                        .toList();
                if (lines.size() == CricketConstants.SUMMARY_HIGHLIGHT_COUNT) {
                    return lines;
                }
            }
        } catch (Exception e) {
            log.debug("Innings summary LLM phrasing fallback: {}", e.getMessage());
        }
        return templateLines;
    }

    List<String> computeTemplateHighlights(List<Ball> balls) {
        Map<String, Integer> batterRuns = new HashMap<>();
        Map<String, Integer> batterBalls = new HashMap<>();
        Map<String, Integer> bowlerWickets = new HashMap<>();
        Map<String, Integer> bowlerRuns = new HashMap<>();
        Map<Integer, Integer> overRuns = new HashMap<>();

        for (Ball b : balls) {
            batterRuns.merge(b.getBatter(), b.getRunsBat(), Integer::sum);
            if (!CricketConstants.EXTRA_WIDE.equals(b.getExtraType())) {
                batterBalls.merge(b.getBatter(), 1, Integer::sum);
            }
            if (b.getWicketType() != null) {
                bowlerWickets.merge(b.getBowler(), 1, Integer::sum);
            }
            bowlerRuns.merge(b.getBowler(), b.getRunsBat() + b.getExtras(), Integer::sum);
            overRuns.merge(b.getOverNo(), b.getRunsBat() + b.getExtras(), Integer::sum);
        }

        List<String> out = new ArrayList<>(CricketConstants.SUMMARY_HIGHLIGHT_COUNT);

        var topBatter = batterRuns.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .orElse(null);
        if (topBatter != null) {
            int faced = batterBalls.getOrDefault(topBatter.getKey(), 0);
            out.add(String.format("Top scorer: %s — %d runs (%d balls)", topBatter.getKey(), topBatter.getValue(), faced));
        }

        var bestBowler = bowlerRuns.keySet().stream()
                .max((a, b) -> {
                    int wc = Integer.compare(
                            bowlerWickets.getOrDefault(a, 0),
                            bowlerWickets.getOrDefault(b, 0));
                    if (wc != 0) {
                        return wc;
                    }
                    return Integer.compare(bowlerRuns.get(b), bowlerRuns.get(a));
                })
                .orElse(null);
        if (bestBowler != null) {
            out.add(String.format("Best bowling: %s — %d/%d",
                    bestBowler, bowlerWickets.getOrDefault(bestBowler, 0), bowlerRuns.get(bestBowler)));
        }

        var bigOver = overRuns.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .orElse(null);
        if (bigOver != null) {
            out.add(String.format("Biggest over: Over %d — %d runs", bigOver.getKey(), bigOver.getValue()));
        }

        return out;
    }

    private static boolean numbersMatch(String candidate, List<String> sources) {
        Set<String> allowed = new HashSet<>();
        for (String s : sources) {
            Matcher m = Pattern.compile("\\d+").matcher(s);
            while (m.find()) {
                allowed.add(m.group());
            }
        }
        Matcher cm = Pattern.compile("\\d+").matcher(candidate);
        while (cm.find()) {
            if (!allowed.contains(cm.group())) {
                return false;
            }
        }
        return true;
    }
}
