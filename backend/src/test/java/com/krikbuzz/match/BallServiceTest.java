package com.krikbuzz.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import com.krikbuzz.match.dto.BallEvent;
import com.krikbuzz.match.dto.Score;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.entity.Innings;
import com.krikbuzz.match.entity.Match;
import com.krikbuzz.match.event.BallRecordedEvent;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.match.repository.InningsRepository;
import com.krikbuzz.match.repository.MatchRepository;
import com.krikbuzz.match.service.BallService;
import com.krikbuzz.prediction.entity.Prediction;
import com.krikbuzz.prediction.repository.PredictionRepository;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class BallServiceTest {

    @Mock
    MatchRepository matchRepository;
    @Mock
    InningsRepository inningsRepository;
    @Mock
    BallRepository ballRepository;
    @Mock
    PredictionRepository predictionRepository;
    @Mock
    ApplicationEventPublisher events;

    @InjectMocks
    BallService ballService;

    @Test
    void scoreOversAndRunRateMath() {
        Score zero = Score.of(0, 0, 0, null);
        assertThat(zero.overs()).isEqualTo("0.0");
        assertThat(zero.runRate()).isEqualTo(0.0);

        Score mid = Score.of(61, 2, 39, 150);
        assertThat(mid.overs()).isEqualTo("6.3");
        assertThat(mid.runRate()).isEqualTo(9.38);
        assertThat(mid.target()).isEqualTo(150);
    }

    @Test
    void predictionBucketAndPointsMath() {
        assertThat(BallService.bucketFor(0)).isEqualTo("0-5");
        assertThat(BallService.bucketFor(5)).isEqualTo("0-5");
        assertThat(BallService.bucketFor(6)).isEqualTo("6-10");
        assertThat(BallService.bucketFor(10)).isEqualTo("6-10");
        assertThat(BallService.bucketFor(11)).isEqualTo("11+");

        assertThat(BallService.pointsFor("0-5", "0-5")).isEqualTo(10);
        assertThat(BallService.pointsFor("0-5", "6-10")).isEqualTo(3);
        assertThat(BallService.pointsFor("6-10", "11+")).isEqualTo(3);
        assertThat(BallService.pointsFor("0-5", "11+")).isEqualTo(0);
    }

    @Test
    void wideAddsRunsWithoutIncrementingLegalBallsOrScoringOverZero() {
        Match match = new Match("demo", "Team A", "Team B");
        Innings innings = new Innings("demo", 1, "Team A", null);

        when(matchRepository.lockById("demo")).thenReturn(Optional.of(match));
        when(inningsRepository.findById(new Innings.InningsId("demo", 1))).thenReturn(Optional.of(innings));
        when(ballRepository.save(any(Ball.class))).thenAnswer(inv -> inv.getArgument(0));

        Ball recorded = ballService.record(new BallEvent(
                "demo", 1, 1, 1, "Aarav", "Bhavik", "Zahir", 0, 2, "wide", null, null
        ));

        assertThat(recorded.getSeq()).isEqualTo(1);
        assertThat(innings.getRuns()).isEqualTo(2);
        assertThat(innings.getLegalBalls()).isEqualTo(0);
        assertThat(match.getLastSeq()).isEqualTo(1);

        ArgumentCaptor<BallRecordedEvent> evCap = ArgumentCaptor.forClass(BallRecordedEvent.class);
        verify(events).publishEvent(evCap.capture());
        assertThat(evCap.getValue().isLeaderboardUpdated()).isFalse();
    }

    @Test
    void overEndScoresPredictionsOnce() {
        Match match = new Match("demo", "Team A", "Team B");
        match.setLastSeq(5);
        Innings innings = new Innings("demo", 1, "Team A", null);
        innings.setRuns(6);
        innings.setLegalBalls(5);

        Prediction pExact = new Prediction(10L, "demo", 1, 1, "11+");
        Prediction pAdj = new Prediction(11L, "demo", 1, 1, "6-10");
        Prediction pMiss = new Prediction(12L, "demo", 1, 1, "0-5");

        Ball b6 = new Ball("demo", 6, 1, 1, 6, "Aarav", "Bhavik", "Zahir", 6, 0, null, null, null);
        Ball b1 = new Ball("demo", 1, 1, 1, 1, "Aarav", "Bhavik", "Zahir", 6, 0, null, null, null);

        when(matchRepository.lockById("demo")).thenReturn(Optional.of(match));
        when(inningsRepository.findById(new Innings.InningsId("demo", 1))).thenReturn(Optional.of(innings));
        when(ballRepository.save(any(Ball.class))).thenReturn(b6);
        when(predictionRepository.findUnscoredByMatchInningsOver("demo", 1, 1))
                .thenReturn(List.of(pExact, pAdj, pMiss));
        when(ballRepository.findByInningsOver("demo", 1, 1)).thenReturn(List.of(b1, b6));

        ballService.record(new BallEvent("demo", 1, 1, 6, "Aarav", "Bhavik", "Zahir", 6, 0, null, null, null));

        assertThat(pExact.getPoints()).isEqualTo(10);
        assertThat(pAdj.getPoints()).isEqualTo(3);
        assertThat(pMiss.getPoints()).isEqualTo(0);

        ArgumentCaptor<BallRecordedEvent> evCap = ArgumentCaptor.forClass(BallRecordedEvent.class);
        verify(events).publishEvent(evCap.capture());
        assertThat(evCap.getValue().isLeaderboardUpdated()).isTrue();
    }
}
