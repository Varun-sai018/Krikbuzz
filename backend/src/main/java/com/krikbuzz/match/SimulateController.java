package com.krikbuzz.match;

import com.krikbuzz.auth.CurrentUser;
import com.krikbuzz.common.AppException;
import com.krikbuzz.common.ErrorCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/matches")
public class SimulateController {

    private final MatchTicker ticker;

    public SimulateController(MatchTicker ticker) {
        this.ticker = ticker;
    }

    @PostMapping("/{id}/simulate")
    public ResponseEntity<Map<String, Object>> simulate(@PathVariable String id,
                                                        @RequestBody(required = false) SimulateRequest request) {
        if (!CurrentUser.isAdmin()) {
            throw new AppException(403, ErrorCode.FORBIDDEN, "Admin only");
        }
        int balls = request != null && request.balls() != null ? request.balls() : 1;
        if (balls < 1 || balls > 36) {
            throw new AppException(400, ErrorCode.INVALID_REQUEST, "balls must be between 1 and 36");
        }
        List<BallDto> recorded = new ArrayList<>(balls);
        for (int i = 0; i < balls; i++) {
            recorded.add(ticker.tick(id));
        }
        return ResponseEntity.ok(Map.of("balls", recorded));
    }

    record SimulateRequest(Integer balls) {
    }
}
