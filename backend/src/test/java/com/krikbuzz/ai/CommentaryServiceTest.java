package com.krikbuzz.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.krikbuzz.ai.service.CommentaryService;
import com.krikbuzz.ai.service.LlmClient;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.realtime.service.Broadcaster;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CommentaryServiceTest {

    private Ball sampleBall() {
        return new Ball("demo", 7, 1, 2, 1, "Aarav", "Bhavik", "Zahir",
                4, 0, null, null, null);
    }

    @Test
    void validatorAcceptsValidOneSentenceAndRejectsUnknownNumbersOrNames() {
        LlmClient llm = mock(LlmClient.class);
        Broadcaster broadcaster = mock(Broadcaster.class);
        BallRepository repo = mock(BallRepository.class);
        CommentaryService service = new CommentaryService(llm, broadcaster, repo);
        Ball ball = sampleBall();

        assertThat(service.isValid("Aarav cracks 4 runs off Zahir in over 2.", ball)).isTrue();
        assertThat(service.isValid("Brilliant shot by Aarav for 4 runs!", ball)).isTrue();

        // Unknown number 99
        assertThat(service.isValid("Aarav hits his 99th boundary!", ball)).isFalse();
        // Unknown player name Kohli
        assertThat(service.isValid("Kohli would be proud of Aarav.", ball)).isFalse();
        // Multiple sentences
        assertThat(service.isValid("Aarav hits 4. Great shot.", ball)).isFalse();
        // >= 25 words
        assertThat(service.isValid("word ".repeat(25).trim() + ".", ball)).isFalse();
    }

    @Test
    void skipsLlmWhenNoSubscribersAndFallsBackToTemplate() {
        LlmClient llm = mock(LlmClient.class);
        when(llm.isConfigured()).thenReturn(true);
        Broadcaster broadcaster = mock(Broadcaster.class);
        when(broadcaster.hasSubscribers("demo")).thenReturn(false);
        BallRepository repo = mock(BallRepository.class);
        Ball ball = sampleBall();
        when(repo.findByMatchIdAndSeq("demo", 7)).thenReturn(Optional.of(ball));
        when(repo.save(any(Ball.class))).thenAnswer(inv -> inv.getArgument(0));

        CommentaryService service = new CommentaryService(llm, broadcaster, repo);
        service.generate("demo", ball);

        verify(llm, never()).complete(anyString(), anyString(), anyInt());
        assertThat(ball.getCommentarySource()).isEqualTo("template");
        assertThat(ball.getCommentary()).contains("Aarav").contains("four");
        verify(broadcaster).broadcastEvent(anyString(), any());
    }

    @Test
    void rejectsBadLlmOutputAndUsesTemplate() {
        LlmClient llm = mock(LlmClient.class);
        when(llm.isConfigured()).thenReturn(true);
        when(llm.complete(anyString(), anyString(), anyInt()))
                .thenReturn("Kohli smashes 50 off Bumrah!");
        Broadcaster broadcaster = mock(Broadcaster.class);
        when(broadcaster.hasSubscribers("demo")).thenReturn(true);
        BallRepository repo = mock(BallRepository.class);
        Ball ball = sampleBall();
        when(repo.findByMatchIdAndSeq("demo", 7)).thenReturn(Optional.of(ball));
        when(repo.save(any(Ball.class))).thenAnswer(inv -> inv.getArgument(0));

        CommentaryService service = new CommentaryService(llm, broadcaster, repo);
        service.generate("demo", ball);

        assertThat(ball.getCommentarySource()).isEqualTo("template");
        assertThat(ball.getCommentary()).doesNotContain("Kohli").doesNotContain("50");
    }
}
