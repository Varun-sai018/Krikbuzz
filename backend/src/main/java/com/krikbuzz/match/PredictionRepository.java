package com.krikbuzz.match;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface PredictionRepository extends JpaRepository<Prediction, Long> {

    @Query("SELECT p FROM Prediction p WHERE p.matchId = :matchId AND p.innings = :innings AND p.overNo = :overNo")
    List<Prediction> findByMatchInningsOver(@Param("matchId") String matchId, @Param("innings") int innings,
                                            @Param("overNo") int overNo);

    @Query("SELECT p FROM Prediction p WHERE p.matchId = :matchId AND p.innings = :innings AND p.overNo = :overNo AND p.points IS NULL")
    List<Prediction> findUnscoredByMatchInningsOver(@Param("matchId") String matchId, @Param("innings") int innings,
                                                    @Param("overNo") int overNo);

    boolean existsByUserIdAndMatchIdAndInningsAndOverNo(Long userId, String matchId, int innings, int overNo);

    List<Prediction> findByMatchIdAndUserIdOrderByInningsDescOverNoDesc(String matchId, Long userId);

    @Query("SELECT p.userId, u.name, COALESCE(SUM(COALESCE(p.points, 0)), 0) " +
           "FROM Prediction p JOIN User u ON p.userId = u.id " +
           "WHERE p.matchId = :matchId " +
           "GROUP BY p.userId, u.name " +
           "ORDER BY COALESCE(SUM(COALESCE(p.points, 0)), 0) DESC, u.name ASC")
    List<Object[]> leaderboardRows(@Param("matchId") String matchId);
}
