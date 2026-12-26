package com.krikbuzz.realtime;

import com.krikbuzz.ai.CommentaryService;
import com.krikbuzz.ai.InningsSummaryService;
import com.krikbuzz.match.Ball;
import com.krikbuzz.match.BallRecordedEvent;
import com.krikbuzz.match.BallRepository;
import com.krikbuzz.prediction.PredictionService;
import com.krikbuzz.push.PushController;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import java.util.Map;

@Component
public class RealtimeBroadcastListener {

    private final Broadcaster broadcaster;
    private final PredictionService predictionService;
    private final CommentaryService commentaryService;
    private final InningsSummaryService inningsSummaryService;
    private final BallRepository ballRepository;
    private final PushController pushController;

    public RealtimeBroadcastListener(Broadcaster broadcaster,
                                     PredictionService predictionService,
                                     CommentaryService commentaryService,
                                     InningsSummaryService inningsSummaryService,
                                     BallRepository ballRepository,
                                     PushController pushController) {
        this.broadcaster = broadcaster;
        this.predictionService = predictionService;
        this.commentaryService = commentaryService;
        this.inningsSummaryService = inningsSummaryService;
        this.ballRepository = ballRepository;
        this.pushController = pushController;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBallCommitted(BallRecordedEvent event) {
        String matchId = event.getBallDto().matchId();
        broadcaster.broadcastBall(matchId, event.getBallDto());

        if (event.isLeaderboardUpdated()) {
            broadcaster.broadcastEvent(matchId, Map.of(
                    "type", "leaderboard",
                    "leaderboard", predictionService.getLeaderboard(matchId)
            ));
        }

        if (event.getBallDto().wicket() != null) {
            pushController.notifyWicketIfSubscribed(matchId, event.getBallDto());
        }

        if (event.isInningsEnded()) {
            inningsSummaryService.generateAndBroadcast(matchId, event.getBallDto().innings());
        }

        Ball ball = ballRepository.findByMatchIdAndSeq(matchId, event.getBallDto().seq()).orElse(null);
        if (ball != null) {
            commentaryService.generate(matchId, ball);
        }
    }
}
