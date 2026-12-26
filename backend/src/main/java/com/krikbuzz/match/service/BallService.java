package com.krikbuzz.match.service;

import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import com.krikbuzz.match.dto.BallDto;
import com.krikbuzz.match.dto.BallEvent;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.entity.Innings;
import com.krikbuzz.match.entity.Match;
import com.krikbuzz.match.event.BallRecordedEvent;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.match.repository.InningsRepository;
import com.krikbuzz.match.repository.MatchRepository;
import com.krikbuzz.prediction.entity.Prediction;
import com.krikbuzz.prediction.repository.PredictionRepository;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Single atomic write path for recording every ball delivery and scoring predictions at over end. */
@Service
public class BallService {

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallRepository ballRepository;
    private final PredictionRepository predictionRepository;
    private final ApplicationEventPublisher events;

    public BallService(
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallRepository ballRepository,
            PredictionRepository predictionRepository,
            ApplicationEventPublisher events) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballRepository = ballRepository;
        this.predictionRepository = predictionRepository;
        this.events = events;
    }

    @Transactional
    public Ball record(BallEvent event) {
        Match match = matchRepository.lockById(event.matchId())
                .orElseThrow(() -> new AppException(404, ErrorCode.NOT_FOUND, "Match not found"));

        int seq = match.getLastSeq() + 1;

        Innings.InningsId inningsId = new Innings.InningsId(match.getId(), event.innings());
        Innings innings = inningsRepository.findById(inningsId)
                .orElseThrow(() -> new AppException(404, ErrorCode.NOT_FOUND, "Innings not found"));

        boolean legal = Ball.isLegalDelivery(event.extraType());

        int newRuns = innings.getRuns() + event.runsBat() + event.extras();
        int newWickets = innings.getWickets() + (event.wicketType() != null ? 1 : 0);
        int newLegalBalls = innings.getLegalBalls() + (legal ? 1 : 0);
        innings.setRuns(newRuns);
        innings.setWickets(newWickets);
        innings.setLegalBalls(newLegalBalls);
        inningsRepository.save(innings);

        Ball ball = new Ball(
                match.getId(),
                seq,
                event.innings(),
                event.overNo(),
                event.ballInOver(),
                event.batter(),
                event.nonStriker(),
                event.bowler(),
                event.runsBat(),
                event.extras(),
                event.extraType(),
                event.wicketType(),
                event.playerOut());
        ball = ballRepository.save(ball);

        match.setLastSeq(seq);
        matchRepository.save(match);

        boolean leaderboardUpdated = scoreOverIfComplete(match, innings, event.overNo(), legal, newLegalBalls);

        BallDto dto = BallDto.from(ball, innings.toScore());
        events.publishEvent(new BallRecordedEvent(this, dto, leaderboardUpdated, innings.isEnded()));

        return ball;
    }

    private boolean scoreOverIfComplete(Match match, Innings innings, int overNo, boolean legal, int newLegalBalls) {
        boolean overEnded = legal
                && newLegalBalls > 0
                && newLegalBalls % CricketConstants.BALLS_PER_OVER == 0;
        boolean inningsEnded = innings.isEnded();
        if (!(overEnded || inningsEnded)) {
            return false;
        }

        List<Prediction> unscored = predictionRepository.findUnscoredByMatchInningsOver(
                match.getId(), innings.getNumber(), overNo);
        if (unscored.isEmpty()) {
            return false;
        }

        int overRuns = overRuns(match.getId(), innings.getNumber(), overNo);
        String actualBucket = bucketFor(overRuns);
        for (Prediction p : unscored) {
            p.setPoints(pointsFor(p.getBucket(), actualBucket));
        }
        predictionRepository.saveAll(unscored);
        return true;
    }

    private int overRuns(String matchId, int innings, int overNo) {
        return ballRepository.findByInningsOver(matchId, innings, overNo).stream()
                .mapToInt(b -> b.getRunsBat() + b.getExtras())
                .sum();
    }

    public static String bucketFor(int runs) {
        if (runs <= CricketConstants.BUCKET_LOW_MAX) {
            return CricketConstants.BUCKET_LOW;
        }
        if (runs <= CricketConstants.BUCKET_MID_MAX) {
            return CricketConstants.BUCKET_MID;
        }
        return CricketConstants.BUCKET_HIGH;
    }

    public static int pointsFor(String predicted, String actual) {
        if (predicted.equals(actual)) {
            return CricketConstants.POINTS_EXACT;
        }
        if (adjacent(predicted, actual)) {
            return CricketConstants.POINTS_ADJACENT;
        }
        return CricketConstants.POINTS_MISS;
    }

    private static boolean adjacent(String a, String b) {
        return (a.equals(CricketConstants.BUCKET_LOW) && b.equals(CricketConstants.BUCKET_MID))
                || (a.equals(CricketConstants.BUCKET_MID) && b.equals(CricketConstants.BUCKET_LOW))
                || (a.equals(CricketConstants.BUCKET_MID) && b.equals(CricketConstants.BUCKET_HIGH))
                || (a.equals(CricketConstants.BUCKET_HIGH) && b.equals(CricketConstants.BUCKET_MID));
    }
}
