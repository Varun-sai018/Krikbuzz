package com.krikbuzz.match.service;

import com.krikbuzz.common.constant.CricketConstants;
import com.krikbuzz.match.entity.Innings;
import com.krikbuzz.match.entity.Match;
import com.krikbuzz.match.repository.InningsRepository;
import com.krikbuzz.match.repository.MatchRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Ensures the default always-live demo match exists in PostgreSQL at startup. */
@Component
@Order(1)
public class MatchSeeder implements CommandLineRunner {

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;

    public MatchSeeder(MatchRepository matchRepository, InningsRepository inningsRepository) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
    }

    @Override
    public void run(String... args) {
        if (matchRepository.existsById(CricketConstants.DEFAULT_MATCH_ID)) {
            return;
        }
        Match demo = new Match(
                CricketConstants.DEFAULT_MATCH_ID,
                CricketConstants.DEFAULT_TEAM_A,
                CricketConstants.DEFAULT_TEAM_B);
        matchRepository.save(demo);
        inningsRepository.save(new Innings(CricketConstants.DEFAULT_MATCH_ID, 1, demo.getTeamA(), null));
    }
}
