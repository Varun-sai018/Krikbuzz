package com.krikbuzz.match.repository;

import com.krikbuzz.match.entity.Innings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface InningsRepository extends JpaRepository<Innings, Innings.InningsId> {
}
