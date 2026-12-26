package com.krikbuzz.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.entity.Innings;
import com.krikbuzz.match.entity.Match;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.match.repository.InningsRepository;
import com.krikbuzz.match.repository.MatchRepository;
import com.krikbuzz.ai.service.AskService;
import com.krikbuzz.ai.service.LlmClient;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class AskServiceTest {

    @Test
    void answersAllSupportedIntentsFromDbWithoutLlmKey() {
        LlmClient llm = mock(LlmClient.class);
        when(llm.isConfigured()).thenReturn(false);

        Match match = new Match("demo", "Team A", "Team B");
        Innings inn = new Innings("demo", 1, "Team A", null);
        inn.setRuns(14);
        inn.setWickets(1);
        inn.setLegalBalls(6);

        Ball b1 = new Ball("demo", 1, 1, 1, 1, "Aarav", "Bhavik", "Zahir", 4, 0, null, null, null);
        Ball b2 = new Ball("demo", 2, 1, 1, 2, "Aarav", "Bhavik", "Zahir", 6, 0, null, null, null);
        Ball b3 = new Ball("demo", 3, 1, 1, 3, "Bhavik", "Aarav", "Zahir", 0, 0, null, "bowled", "Bhavik");
        Ball b4 = new Ball("demo", 4, 1, 1, 4, "Chetan", "Aarav", "Zahir", 4, 0, null, null, null);

        MatchRepository matchRepo = mock(MatchRepository.class);
        InningsRepository innRepo = mock(InningsRepository.class);
        BallRepository ballRepo = mock(BallRepository.class);

        when(matchRepo.findById("demo")).thenReturn(Optional.of(match));
        when(innRepo.findById(new Innings.InningsId("demo", 1))).thenReturn(Optional.of(inn));
        when(ballRepo.findByMatchInningsOrderBySeqAsc("demo", 1)).thenReturn(List.of(b1, b2, b3, b4));
        when(ballRepo.findByInningsOver("demo", 1, 1)).thenReturn(List.of(b1, b2, b3, b4));

        AtomicLong nowMs = new AtomicLong(1_000_000L);
        Clock clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
            @Override public Clock withZone(ZoneId z) { return this; }
            @Override public Instant instant() { return Instant.ofEpochMilli(nowMs.get()); }
        };

        AskService service = new AskService(llm, matchRepo, innRepo, ballRepo, new ObjectMapper(), clock);

        assertThat(service.ask("demo", 1L, "What is the score?")).contains("14/1").contains("1.0 overs");
        assertThat(service.ask("demo", 1L, "What is the run rate?")).contains("14.00");
        assertThat(service.ask("demo", 1L, "Who is the top scorer?")).contains("Aarav").contains("10 runs");
        assertThat(service.ask("demo", 1L, "How many runs did Chetan score?")).contains("Chetan").contains("4 runs");
        assertThat(service.ask("demo", 1L, "Who is the best bowler?")).contains("Zahir").contains("1 wicket");

        nowMs.addAndGet(31_000L);
        assertThat(service.ask("demo", 1L, "What happened in the last over?")).contains("14 runs").contains("1 wicket");
        assertThat(service.ask("demo", 1L, "What is the fall of wickets?")).contains("10/1 (Bhavik)");
        assertThat(service.ask("demo", 1L, "What is the target?")).isEqualTo(AskService.UNSUPPORTED_ANSWER);
        assertThat(service.ask("demo", 1L, "Who will win the World Cup?")).isEqualTo(AskService.UNSUPPORTED_ANSWER);
        assertThat(service.ask("demo", 1L, "How many runs did Kohli score?")).isEqualTo(AskService.UNSUPPORTED_ANSWER);

        // 6th call within 30s rate limits with 429
        assertThatThrownBy(() -> service.ask("demo", 1L, "score?"))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getStatus()).isEqualTo(429));
    }

    @Test
    void validatesLlmIntentJsonAndRejectsUnknownIntent() {
        LlmClient llm = mock(LlmClient.class);
        when(llm.isConfigured()).thenReturn(true);
        when(llm.complete(anyString(), anyString(), anyInt()))
                .thenReturn("```json\n{\"intent\":\"TOP_SCORER\",\"player\":null}\n```");

        AskService service = new AskService(
                llm, mock(MatchRepository.class), mock(InningsRepository.class),
                mock(BallRepository.class), new ObjectMapper());

        AskService.ClassifiedIntent res = service.classify("leading batter?", List.of());
        assertThat(res.intent()).isEqualTo(AskService.Intent.TOP_SCORER);

        when(llm.complete(anyString(), anyString(), anyInt()))
                .thenReturn("{\"intent\":\"SELECT * FROM balls\"}");
        AskService.ClassifiedIntent fallback = service.classify("what is the score?", List.of());
        assertThat(fallback.intent()).isEqualTo(AskService.Intent.SCORE);
    }
}
