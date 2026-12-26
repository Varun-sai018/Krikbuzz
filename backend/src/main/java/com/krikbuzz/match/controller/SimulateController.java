package com.krikbuzz.match.controller;

import com.krikbuzz.auth.security.CurrentUser;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import com.krikbuzz.match.dto.SimulateRequest;
import com.krikbuzz.match.dto.SimulateResponse;
import com.krikbuzz.match.service.MatchTicker;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin-only endpoint to trigger synchronous match deliveries for testing/simulation. */
@RestController
@RequestMapping("/api/matches")
public class SimulateController {

    private final MatchTicker ticker;

    public SimulateController(MatchTicker ticker) {
        this.ticker = ticker;
    }

    @PostMapping("/{id}/simulate")
    public ResponseEntity<SimulateResponse> simulate(
            @PathVariable String id,
            @RequestBody(required = false) SimulateRequest request) {
        if (!CurrentUser.isAdmin()) {
            throw new AppException(403, ErrorCode.FORBIDDEN, "Admin only");
        }
        Integer count = request != null ? request.balls() : null;
        return ResponseEntity.ok(new SimulateResponse(ticker.simulateBalls(id, count)));
    }
}
