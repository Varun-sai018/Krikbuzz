package com.krikbuzz.match.repository;

import com.krikbuzz.match.entity.Ball;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface BallRepository extends JpaRepository<Ball, Long> {

    @Query("SELECT b FROM Ball b WHERE b.matchId = :matchId AND b.seq > :since ORDER BY b.seq ASC")
    List<Ball> findAfterSeq(@Param("matchId") String matchId, @Param("since") int since);

    Optional<Ball> findByMatchIdAndSeq(String matchId, int seq);

    @Query("SELECT b FROM Ball b WHERE b.matchId = :matchId AND b.seq > :since ORDER BY b.seq ASC")
    List<Ball> findAfterSeqPaged(@Param("matchId") String matchId, @Param("since") int since, Pageable pageable);

    @Query("SELECT b FROM Ball b WHERE b.matchId = :matchId AND b.innings = :innings AND b.overNo = :overNo ORDER BY b.seq ASC")
    List<Ball> findByInningsOver(
            @Param("matchId") String matchId, @Param("innings") int innings, @Param("overNo") int overNo);

    @Query("SELECT b FROM Ball b WHERE b.matchId = :matchId AND b.innings = :innings ORDER BY b.seq ASC")
    List<Ball> findByMatchInningsOrderBySeqAsc(@Param("matchId") String matchId, @Param("innings") int innings);

    boolean existsByMatchIdAndInningsAndOverNo(String matchId, int innings, int overNo);

    @Query("SELECT COALESCE(MAX(b.overNo), 0) FROM Ball b WHERE b.matchId = :matchId AND b.innings = :innings")
    int maxOverInInnings(@Param("matchId") String matchId, @Param("innings") int innings);
}
