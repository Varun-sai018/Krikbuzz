package com.krikbuzz.match;

import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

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
        if (matchRepository.existsById("demo")) {
            return;
        }
        Match demo = new Match("demo", "Mumbai Mavericks", "Chennai Chargers");
        matchRepository.save(demo);
        inningsRepository.save(new Innings("demo", 1, demo.getTeamA(), null));
    }
}
