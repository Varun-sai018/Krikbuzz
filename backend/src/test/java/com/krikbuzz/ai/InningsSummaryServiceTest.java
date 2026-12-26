package com.krikbuzz.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.krikbuzz.ai.service.InningsSummaryService;
import com.krikbuzz.ai.service.LlmClient;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.realtime.service.Broadcaster;
import java.util.List;
import org.junit.jupiter.api.Test;

class InningsSummaryServiceTest {

    @Test
    void computesThreeFactualHighlightsWithoutLlm() {
        LlmClient llm = mock(LlmClient.class);
        when(llm.isConfigured()).thenReturn(false);
        InningsSummaryService svc = new InningsSummaryService(
                mock(BallRepository.class), mock(Broadcaster.class), llm);

        List<Ball> balls = List.of(
                new Ball("demo", 1, 1, 1, 1, "Aarav", "Bhavik", "Zahir", 4, 0, null, null, null),
                new Ball("demo", 2, 1, 1, 2, "Aarav", "Bhavik", "Zahir", 6, 0, null, null, null),
                new Ball("demo", 3, 1, 2, 1, "Bhavik", "Aarav", "Yuvan", 1, 0, null, "bowled", "Bhavik")
        );

        List<String> highlights = svc.buildHighlights(balls);
        assertThat(highlights).hasSize(3);
        assertThat(highlights.get(0)).contains("Aarav").contains("10 runs");
        assertThat(highlights.get(1)).contains("Yuvan").contains("1/1");
        assertThat(highlights.get(2)).contains("Over 1").contains("10 runs");
    }
}
