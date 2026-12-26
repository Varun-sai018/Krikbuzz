package com.krikbuzz.match;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/matches")
public class MatchController {

    private final MatchRepository matchRepository;
    private final BallRepository ballRepository;
    private final MatchStateService matchStateService;

    public MatchController(MatchRepository matchRepository,
                           BallRepository ballRepository,
                           MatchStateService matchStateService) {
        this.matchRepository = matchRepository;
        this.ballRepository = ballRepository;
        this.matchStateService = matchStateService;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> list() {
        List<MatchDto> matches = matchRepository.findAll().stream()
                .map(matchStateService::toMatchDto)
                .toList();
        return ResponseEntity.ok(Map.of("matches", matches));
    }

    @GetMapping("/{id}")
    public ResponseEntity<MatchDto> get(@PathVariable String id) {
        Match match = matchStateService.requireMatch(id);
        return ResponseEntity.ok(matchStateService.toMatchDto(match));
    }

    @GetMapping("/{id}/balls")
    public ResponseEntity<Map<String, Object>> balls(@PathVariable String id,
                                                     @RequestParam(name = "since", defaultValue = "0") int since) {
        matchStateService.requireMatch(id);
        List<Ball> balls = ballRepository.findAfterSeq(id, since);
        List<BallDto> dtos = matchStateService.toBallDtosWithScore(id, balls);
        return ResponseEntity.ok(Map.of("balls", dtos));
    }
}
