package com.krikbuzz.match;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface InningsRepository extends JpaRepository<Innings, Innings.InningsId> {
    Optional<Innings> findById(Innings.InningsId id);
}
