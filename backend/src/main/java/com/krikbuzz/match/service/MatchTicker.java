package com.krikbuzz.match.service;

import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import com.krikbuzz.match.dto.BallDto;
import com.krikbuzz.match.dto.BallEvent;
import com.krikbuzz.match.entity.Ball;
import com.krikbuzz.match.entity.Innings;
import com.krikbuzz.match.entity.Match;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.match.repository.InningsRepository;
import com.krikbuzz.match.repository.MatchRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Generates weighted cricket deliveries, advances innings/games continuously, and tracks strike/bowlers. */
@Service
public class MatchTicker {

    private static final String[] TEAM_A_BATTERS = {
        "Aarav", "Bhavik", "Chetan", "Dev", "Eashan", "Farhan", "Gautam", "Hari", "Ishan", "Jay", "Kabir"
    };
    private static final String[] TEAM_B_BATTERS = {
        "Laksh", "Manav", "Nikhil", "Omkar", "Pranav", "Qasim", "Rohan", "Sahil", "Tanmay", "Uday", "Varun"
    };
    private static final String[] TEAM_A_BOWLERS = {
        "Arjun", "Bala", "Chirag", "Deepak", "Ekansh", "Firoz", "Gaurav"
    };
    private static final String[] TEAM_B_BOWLERS = {
        "Zahir", "Yuvan", "Xayan", "Wahid", "Viren", "Umair", "Tarun"
    };

    private static final double P_WICKET = 0.05;
    private static final double P_WIDE = 0.08;
    private static final double P_NO_BALL = 0.10;
    private static final double P_LOW_RUNS = 0.42;
    private static final double P_MID_RUNS = 0.72;
    private static final double P_FOUR = 0.89;

    private final BallService ballService;
    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallRepository ballRepository;
    private final TransactionTemplate txTemplate;
    private final ConcurrentHashMap<String, ReentrantLock> matchLocks = new ConcurrentHashMap<>();

    public MatchTicker(
            BallService ballService,
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallRepository ballRepository,
            TransactionTemplate txTemplate) {
        this.ballService = ballService;
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballRepository = ballRepository;
        this.txTemplate = txTemplate;
    }

    public List<BallDto> simulateBalls(String matchId, Integer requestedCount) {
        int balls = requestedCount != null ? requestedCount : 1;
        if (balls < 1 || balls > CricketConstants.MAX_SIMULATE_BALLS) {
            throw new AppException(
                    400,
                    ErrorCode.INVALID_REQUEST,
                    "balls must be between 1 and " + CricketConstants.MAX_SIMULATE_BALLS);
        }
        List<BallDto> recorded = new ArrayList<>(balls);
        for (int i = 0; i < balls; i++) {
            recorded.add(tick(matchId));
        }
        return recorded;
    }

    public BallDto tick(String matchId) {
        ReentrantLock lock = matchLocks.computeIfAbsent(matchId, k -> new ReentrantLock());
        lock.lock();
        try {
            return txTemplate.execute(status -> tickInTransaction(matchId));
        } finally {
            lock.unlock();
        }
    }

    private BallDto tickInTransaction(String matchId) {
        Match match = matchRepository.lockById(matchId)
                .orElseThrow(() -> new AppException(404, ErrorCode.NOT_FOUND, "Match not found"));

        int inningsNo = match.getCurrentInnings();
        Innings inn = inningsRepository.findById(new Innings.InningsId(matchId, inningsNo))
                .orElseThrow(() -> new AppException(404, ErrorCode.NOT_FOUND, "Innings not found"));

        if (inn.isEnded()) {
            int prevRuns = inn.getRuns();
            String nextBatting = inn.getBattingTeam().equals(match.getTeamA()) ? match.getTeamB() : match.getTeamA();
            inningsNo++;
            Integer nextTarget = (inningsNo % 2 == 0) ? prevRuns + 1 : null;
            match.setCurrentInnings(inningsNo);
            matchRepository.save(match);

            Innings existingNext = inningsRepository.findById(new Innings.InningsId(matchId, inningsNo)).orElse(null);
            if (existingNext == null) {
                inn = inningsRepository.save(new Innings(matchId, inningsNo, nextBatting, nextTarget));
            } else {
                if (existingNext.getLegalBalls() == 0 && existingNext.getTarget() == null) {
                    existingNext.setTarget(nextTarget);
                }
                inn = inningsRepository.save(existingNext);
            }
        }

        boolean teamABatting = inn.getBattingTeam().equals(match.getTeamA());
        String[] batters = teamABatting ? TEAM_A_BATTERS : TEAM_B_BATTERS;
        String[] bowlers = teamABatting ? TEAM_B_BOWLERS : TEAM_A_BOWLERS;

        List<Ball> inningsBalls = ballRepository.findByMatchInningsOrderBySeqAsc(matchId, inningsNo);
        State state = deriveState(inningsBalls, inn.getLegalBalls(), batters, bowlers);

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double r = rng.nextDouble();
        int runsBat;
        int extras = 0;
        String extraType = null;
        String wicketType = null;
        String playerOut = null;

        if (r < P_WICKET) {
            wicketType = rng.nextBoolean() ? "caught" : "bowled";
            playerOut = state.batter;
            runsBat = 0;
        } else if (r < P_WIDE) {
            extraType = CricketConstants.EXTRA_WIDE;
            runsBat = 0;
            extras = 1 + rng.nextInt(2);
        } else if (r < P_NO_BALL) {
            extraType = CricketConstants.EXTRA_NO_BALL;
            runsBat = rng.nextInt(5);
            extras = 1;
        } else if (r < P_LOW_RUNS) {
            runsBat = rng.nextInt(2);
        } else if (r < P_MID_RUNS) {
            runsBat = 2 + rng.nextInt(2);
        } else if (r < P_FOUR) {
            runsBat = 4;
        } else {
            runsBat = 6;
        }

        Ball recorded = ballService.record(new BallEvent(
                matchId,
                inningsNo,
                state.overNo,
                state.ballInOver,
                state.batter,
                state.nonStriker,
                state.bowler,
                runsBat,
                extras,
                extraType,
                wicketType,
                playerOut));

        Innings updatedInnings = inningsRepository.findById(new Innings.InningsId(matchId, inningsNo)).orElse(inn);
        return BallDto.from(recorded, updatedInnings.toScore());
    }

    private State deriveState(List<Ball> balls, int legalBalls, String[] batters, String[] bowlers) {
        int overNo = (legalBalls / CricketConstants.BALLS_PER_OVER) + 1;
        int ballInOver = (legalBalls % CricketConstants.BALLS_PER_OVER) + 1;

        String batter = batters[0];
        String nonStriker = batters[1];
        int nextBatterIdx = 2;

        Map<String, Integer> bowlerLegalBalls = new HashMap<>();
        String lastCompletedOverBowler = null;
        String currentOverBowler = null;

        for (Ball b : balls) {
            if (b.getOverNo() == overNo) {
                currentOverBowler = b.getBowler();
            }
            if (b.isLegal()) {
                bowlerLegalBalls.merge(b.getBowler(), 1, Integer::sum);
            }
            if (b.getWicketType() != null && nextBatterIdx < batters.length) {
                String out = b.getPlayerOut();
                if (Objects.equals(out, nonStriker)) {
                    nonStriker = batters[nextBatterIdx++];
                } else {
                    batter = batters[nextBatterIdx++];
                }
            } else if (b.getRunsBat() % 2 == 1) {
                String tmp = batter;
                batter = nonStriker;
                nonStriker = tmp;
            }
            if (b.isLegal() && b.getBallInOver() == CricketConstants.BALLS_PER_OVER) {
                String tmp = batter;
                batter = nonStriker;
                nonStriker = tmp;
                lastCompletedOverBowler = b.getBowler();
                currentOverBowler = null;
            }
        }

        String bowler = currentOverBowler;
        if (bowler == null) {
            for (int i = 0; i < bowlers.length; i++) {
                String candidate = bowlers[(overNo - 1 + i) % bowlers.length];
                if (!candidate.equals(lastCompletedOverBowler)
                        && bowlerLegalBalls.getOrDefault(candidate, 0) < CricketConstants.MAX_BOWLER_LEGAL_BALLS) {
                    bowler = candidate;
                    break;
                }
            }
            if (bowler == null) {
                bowler = bowlers[(overNo - 1) % bowlers.length];
            }
        }

        return new State(overNo, ballInOver, batter, nonStriker, bowler);
    }

    private record State(int overNo, int ballInOver, String batter, String nonStriker, String bowler) {
    }
}
