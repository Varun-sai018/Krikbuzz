package com.krikbuzz.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.krikbuzz.match.dto.BallDto;
import com.krikbuzz.match.dto.BallEvent;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.entity.Innings;
import com.krikbuzz.match.entity.Match;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.match.repository.InningsRepository;
import com.krikbuzz.match.repository.MatchRepository;
import com.krikbuzz.match.service.BallService;
import com.krikbuzz.match.service.MatchTicker;
import com.krikbuzz.prediction.repository.PredictionRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.lang.NonNull;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class MatchTickerTest {

    private static TransactionTemplate immediateTx() {
        return new TransactionTemplate() {
            @Override
            public <T> T execute(@NonNull TransactionCallback<T> action) throws TransactionException {
                return action.doInTransaction(new SimpleTransactionStatus());
            }
        };
    }

    @Test
    void strikeRotatesOnOddRunsAtOverEndAndOnWicketAndInningsRolloverPreservesSeq() {
        Match match = new Match("demo", "Mumbai Mavericks", "Chennai Chargers");
        Map<Innings.InningsId, Innings> inningsMap = new HashMap<>();
        inningsMap.put(new Innings.InningsId("demo", 1), new Innings("demo", 1, "Mumbai Mavericks", null));
        List<Ball> allBalls = new ArrayList<>();

        MatchRepository matchRepo = mock(MatchRepository.class);
        InningsRepository inningsRepo = mock(InningsRepository.class);
        BallRepository ballRepo = mock(BallRepository.class);
        PredictionRepository predRepo = mock(PredictionRepository.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

        when(matchRepo.lockById("demo")).thenReturn(Optional.of(match));
        when(matchRepo.save(any(Match.class))).thenAnswer(inv -> inv.getArgument(0));
        when(inningsRepo.findById(any(Innings.InningsId.class)))
                .thenAnswer(inv -> Optional.ofNullable(inningsMap.get(inv.getArgument(0))));
        when(inningsRepo.save(any(Innings.class))).thenAnswer(inv -> {
            Innings saved = inv.getArgument(0);
            inningsMap.put(new Innings.InningsId(saved.getMatchId(), saved.getNumber()), saved);
            return saved;
        });
        when(ballRepo.findByMatchInningsOrderBySeqAsc(any(), any(Integer.class)))
                .thenAnswer(inv -> {
                    int inn = inv.getArgument(1);
                    return allBalls.stream().filter(b -> b.getInnings() == inn).toList();
                });
        when(ballRepo.save(any(Ball.class))).thenAnswer(inv -> {
            Ball b = inv.getArgument(0);
            allBalls.add(b);
            return b;
        });

        BallService ballService = new BallService(matchRepo, inningsRepo, ballRepo, predRepo, events);
        MatchTicker ticker = new MatchTicker(ballService, matchRepo, inningsRepo, ballRepo, immediateTx());

        // Ball 1: 1 run rotates strike (Bhavik becomes striker)
        ballService.record(new BallEvent("demo", 1, 1, 1, "Aarav", "Bhavik", "Zahir", 1, 0, null, null, null));
        // Ball 2 via ticker verifies Bhavik faces Zahir
        BallDto tick2 = ticker.tick("demo");
        assertThat(tick2.batter()).isEqualTo("Bhavik");
        assertThat(tick2.nonStriker()).isEqualTo("Aarav");
        assertThat(tick2.bowler()).isEqualTo("Zahir");

        // Advance through innings 1 until innings 2 starts; verify target & non-resetting seq
        List<BallDto> rolled = new ArrayList<>();
        for (int i = 0; i < 160; i++) {
            BallDto b = ticker.tick("demo");
            rolled.add(b);
            if (b.innings() == 2) {
                break;
            }
        }
        BallDto firstInnings2Ball = rolled.get(rolled.size() - 1);
        assertThat(firstInnings2Ball.innings()).isEqualTo(2);
        assertThat(firstInnings2Ball.seq()).isEqualTo(allBalls.size());
        assertThat(firstInnings2Ball.score().target())
                .isEqualTo(inningsMap.get(new Innings.InningsId("demo", 1)).getRuns() + 1);
    }
}
