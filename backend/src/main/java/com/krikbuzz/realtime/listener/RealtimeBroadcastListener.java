package com.krikbuzz.realtime.listener;

import com.krikbuzz.ai.service.CommentaryService;
import com.krikbuzz.ai.service.InningsSummaryService;
import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.event.BallRecordedEvent;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.prediction.service.PredictionService;
import com.krikbuzz.push.service.PushService;
import com.krikbuzz.realtime.service.Broadcaster;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Publishes post-commit ball deliveries and triggers asynchronous commentary/summary/push work. */
@Component
public class RealtimeBroadcastListener {

    private final Broadcaster broadcaster;
    private final PredictionService predictionService;
    private final CommentaryService commentaryService;
    private final InningsSummaryService inningsSummaryService;
    private final BallRepository ballRepository;
    private final PushService pushService;

    public RealtimeBroadcastListener(
            Broadcaster broadcaster,
            PredictionService predictionService,
            CommentaryService commentaryService,
            InningsSummaryService inningsSummaryService,
            BallRepository ballRepository,
            PushService pushService) {
        this.broadcaster = broadcaster;
        this.predictionService = predictionService;
        this.commentaryService = commentaryService;
        this.inningsSummaryService = inningsSummaryService;
        this.ballRepository = ballRepository;
        this.pushService = pushService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBallCommitted(BallRecordedEvent event) {
        String matchId = event.getBallDto().matchId();
        broadcaster.broadcastBall(matchId, event.getBallDto());

        if (event.isLeaderboardUpdated()) {
            broadcaster.broadcastEvent(matchId, Map.of(
                    "type", CricketConstants.BROADCAST_TYPE_LEADERBOARD,
                    "leaderboard", predictionService.getLeaderboard(matchId)));
        }

        if (event.getBallDto().wicket() != null) {
            pushService.notifyWicketIfSubscribed(matchId, event.getBallDto());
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
