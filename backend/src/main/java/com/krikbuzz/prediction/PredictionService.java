package com.krikbuzz.prediction;

import com.krikbuzz.common.AppException;
import com.krikbuzz.common.ErrorCode;
import com.krikbuzz.match.BallRepository;
import com.krikbuzz.match.Match;
import com.krikbuzz.match.MatchDto;
import com.krikbuzz.match.MatchRepository;
import com.krikbuzz.match.MatchStateService;
import com.krikbuzz.match.Prediction;
import com.krikbuzz.match.PredictionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class PredictionService {

    private static final Set<String> VALID_BUCKETS = Set.of("0-5", "6-10", "11+");

    private final PredictionRepository predictionRepository;
    private final MatchRepository matchRepository;
    private final BallRepository ballRepository;
    private final MatchStateService matchStateService;

    public PredictionService(PredictionRepository predictionRepository,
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
        if (bucket == null || !VALID_BUCKETS.contains(bucket)) {
            throw new AppException(400, ErrorCode.INVALID_REQUEST, "bucket must be one of 0-5, 6-10, 11+");
        }
        if (innings < 1 || over < 1 || over > 20) {
            throw new AppException(400, ErrorCode.INVALID_REQUEST, "innings must be >= 1 and over between 1 and 20");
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
                    "Predictions are currently open only for innings " + expected.innings() + " over " + expected.over()
            );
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
        return predictionRepository.findByMatchIdAndUserIdOrderByInningsDescOverNoDesc(matchId, userId)
                .stream()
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

    public record PredictionDto(Long id, String matchId, int innings, int over, String bucket,
                                Integer points, Instant createdAt) {
        public static PredictionDto from(Prediction p) {
            return new PredictionDto(p.getId(), p.getMatchId(), p.getInnings(), p.getOverNo(),
                    p.getBucket(), p.getPoints(), p.getCreatedAt());
        }
    }

    public record LeaderboardEntryDto(int rank, Long userId, String name, long points) {
    }
}
