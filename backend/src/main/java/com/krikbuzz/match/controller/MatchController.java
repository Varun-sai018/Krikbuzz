package com.krikbuzz.match.controller;

import com.krikbuzz.match.dto.BallListResponse;
import com.krikbuzz.match.dto.MatchDto;
import com.krikbuzz.match.dto.MatchListResponse;
import com.krikbuzz.match.service.MatchStateService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public match metadata and delivery replay endpoints. */
@RestController
@RequestMapping("/api/matches")
public class MatchController {

    private final MatchStateService matchStateService;

    public MatchController(MatchStateService matchStateService) {
        this.matchStateService = matchStateService;
    }

    @GetMapping
    public ResponseEntity<MatchListResponse> list() {
        return ResponseEntity.ok(new MatchListResponse(matchStateService.listAllMatches()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<MatchDto> get(@PathVariable String id) {
        return ResponseEntity.ok(matchStateService.getMatchDto(id));
    }

    @GetMapping("/{id}/balls")
    public ResponseEntity<BallListResponse> balls(
            @PathVariable String id,
            @RequestParam(name = "since", defaultValue = "0") int since) {
        return ResponseEntity.ok(new BallListResponse(matchStateService.getBallsSince(id, since)));
    }
}
