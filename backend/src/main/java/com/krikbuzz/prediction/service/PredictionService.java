package com.krikbuzz.prediction.service;

import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import com.krikbuzz.match.dto.MatchDto;
import com.krikbuzz.match.entity.Match;
import com.krikbuzz.match.repository.BallRepository;
import com.krikbuzz.match.repository.MatchRepository;
import com.krikbuzz.match.service.MatchStateService;
import com.krikbuzz.prediction.dto.LeaderboardEntryDto;
import com.krikbuzz.prediction.dto.PredictionDto;
import com.krikbuzz.prediction.entity.Prediction;
import com.krikbuzz.prediction.repository.PredictionRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Enforces over locking, uniqueness, and leaderboard rankings for fan over-run predictions. */
@Service
public class PredictionService {

    private final PredictionRepository predictionRepository;
    private final MatchRepository matchRepository;
    private final BallRepository ballRepository;
    private final MatchStateService matchStateService;

    public PredictionService(
            PredictionRepository predictionRepository,
            MatchRepository matchRepository,
            BallRepository ballRepository,
            MatchStateService matchStateService) {
        this.predictionRepository = predictionRepository;
        this.matchRepository = matchRepository;
        this.ballRepository = ballRepository;
        this.matchStateService = matchStateService;
    }

    @Transactional
    public PredictionDto submit(String matchId, Long userId, int innings, int over, String bucket) {
        if (bucket == null || !CricketConstants.VALID_BUCKETS.contains(bucket)) {
            throw new AppException(400, ErrorCode.INVALID_REQUEST, "bucket must be one of 0-5, 6-10, 11+");
        }
        if (innings < 1 || over < 1 || over > CricketConstants.OVERS_PER_INNINGS) {
            throw new AppException(
                    400,
                    ErrorCode.INVALID_REQUEST,
                    "innings must be >= 1 and over between 1 and " + CricketConstants.OVERS_PER_INNINGS);
        }

        Match match = matchRepository.lockById(matchId)
                .orElseThrow(() -> new AppException(404, ErrorCode.NOT_FOUND, "Match not found"));

        if (ballRepository.existsByMatchIdAndInningsAndOverNo(matchId, innings, over)) {
            throw new AppException(409, ErrorCode.CONFLICT, "Over has already started");
        }

        MatchDto.OverTarget expected = matchStateService.nextPredictableOver(match);
        if (expected.innings() != innings || expected.over() != over) {
            throw new AppException(
                    409,
                    ErrorCode.CONFLICT,
                    "Predictions are currently open only for innings " + expected.innings() + " over " + expected.over());
        }

        if (predictionRepository.existsByUserIdAndMatchIdAndInningsAndOverNo(userId, matchId, innings, over)) {
            throw new AppException(409, ErrorCode.CONFLICT, "Prediction already submitted for this over");
        }

        try {
            Prediction saved = predictionRepository.saveAndFlush(new Prediction(userId, matchId, innings, over, bucket));
            return PredictionDto.from(saved);
        } catch (DataIntegrityViolationException e) {
            throw new AppException(409, ErrorCode.CONFLICT, "Prediction already submitted for this over");
        }
    }

    @Transactional(readOnly = true)
    public List<PredictionDto> listForUser(String matchId, Long userId) {
        matchStateService.requireMatch(matchId);
        return predictionRepository.findByMatchIdAndUserIdOrderByInningsDescOverNoDesc(matchId, userId).stream()
                .map(PredictionDto::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LeaderboardEntryDto> getLeaderboard(String matchId) {
        matchStateService.requireMatch(matchId);
        List<Object[]> rows = predictionRepository.leaderboardRows(matchId);
        List<LeaderboardEntryDto> out = new ArrayList<>(rows.size());
        int rank = 1;
        for (Object[] row : rows) {
            Long userId = ((Number) row[0]).longValue();
            String name = (String) row[1];
            long points = ((Number) row[2]).longValue();
            out.add(new LeaderboardEntryDto(rank++, userId, name, points));
        }
        return out;
    }
}
