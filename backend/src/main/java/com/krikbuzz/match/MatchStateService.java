package com.krikbuzz.match;

import com.krikbuzz.common.AppException;
import com.krikbuzz.common.ErrorCode;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class MatchStateService {

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallRepository ballRepository;

    public MatchStateService(MatchRepository matchRepository,
                             InningsRepository inningsRepository,
                             BallRepository ballRepository) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballRepository = ballRepository;
    }

    public Score currentScore(Match match) {
        Innings in = inningsRepository.findById(new Innings.InningsId(match.getId(), match.getCurrentInnings()))
                .orElse(null);
        return in == null ? Score.of(0, 0, 0, null) : in.toScore();
    }

    public MatchDto.OverTarget nextPredictableOver(Match match) {
        int curInningsNo = match.getCurrentInnings();
        Innings cur = inningsRepository.findById(new Innings.InningsId(match.getId(), curInningsNo))
                .orElse(null);
        if (cur == null) {
            return new MatchDto.OverTarget(curInningsNo, 1);
        }
        if (cur.isEnded()) {
            return new MatchDto.OverTarget(curInningsNo + 1, 1);
        }

        int completedOvers = cur.getLegalBalls() / 6;
        int maxOverWithDelivery = ballRepository.maxOverInInnings(match.getId(), curInningsNo);

        if (maxOverWithDelivery == 0) {
            return new MatchDto.OverTarget(curInningsNo, 1);
        }
        if (maxOverWithDelivery > completedOvers) {
            if (maxOverWithDelivery < 20) {
                return new MatchDto.OverTarget(curInningsNo, maxOverWithDelivery + 1);
            }
            return new MatchDto.OverTarget(curInningsNo + 1, 1);
        }
        if (completedOvers < 20) {
            return new MatchDto.OverTarget(curInningsNo, completedOvers + 1);
        }
        return new MatchDto.OverTarget(curInningsNo + 1, 1);
    }

    public MatchDto toMatchDto(Match match) {
        return new MatchDto(
                match.getId(),
                match.getTeamA(),
                match.getTeamB(),
                match.getStatus(),
                match.getCurrentInnings(),
                match.getLastSeq(),
                currentScore(match),
                nextPredictableOver(match)
        );
    }

    public Match requireMatch(String matchId) {
        return matchRepository.findById(matchId)
                .orElseThrow(() -> new AppException(404, ErrorCode.NOT_FOUND, "Match not found"));
    }

    public List<BallDto> toBallDtosWithScore(String matchId, List<Ball> requestedBalls) {
        if (requestedBalls.isEmpty()) {
            return List.of();
        }
        Set<Integer> inningsNums = new LinkedHashSet<>();
        for (Ball b : requestedBalls) {
            inningsNums.add(b.getInnings());
        }

        Map<Integer, Score> scoreBySeq = new HashMap<>();
        for (Integer innNo : inningsNums) {
            Integer target = inningsRepository.findById(new Innings.InningsId(matchId, innNo))
                    .map(Innings::getTarget)
                    .orElse(null);
            List<Ball> allInInnings = ballRepository.findByMatchInningsOrderBySeqAsc(matchId, innNo);
            int runs = 0;
            int wickets = 0;
            int legalBalls = 0;
            for (Ball b : allInInnings) {
                runs += b.getRunsBat() + b.getExtras();
                if (b.getWicketType() != null) {
                    wickets++;
                }
                if (b.isLegal()) {
                    legalBalls++;
                }
                scoreBySeq.put(b.getSeq(), Score.of(runs, wickets, legalBalls, target));
            }
        }

        List<BallDto> out = new ArrayList<>(requestedBalls.size());
        for (Ball b : requestedBalls) {
            out.add(BallDto.from(b, scoreBySeq.get(b.getSeq())));
        }
        return out;
    }
}
