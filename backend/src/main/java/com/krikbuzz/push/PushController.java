package com.krikbuzz.push;

import com.krikbuzz.auth.CurrentUser;
import com.krikbuzz.common.AppException;
import com.krikbuzz.common.ErrorCode;
import com.krikbuzz.match.BallDto;
import com.krikbuzz.match.MatchRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/push")
public class PushController {

    private static final Logger log = LoggerFactory.getLogger(PushController.class);

    private final String vapidPublicKey;
    private final String vapidPrivateKey;
    private final PushSubscriptionRepository subscriptionRepository;
    private final MatchRepository matchRepository;

    public PushController(@Value("${push.vapid.public-key:}") String vapidPublicKey,
                          @Value("${push.vapid.private-key:}") String vapidPrivateKey,
                          PushSubscriptionRepository subscriptionRepository,
                          MatchRepository matchRepository) {
        this.vapidPublicKey = vapidPublicKey == null ? "" : vapidPublicKey.trim();
        this.vapidPrivateKey = vapidPrivateKey == null ? "" : vapidPrivateKey.trim();
        this.subscriptionRepository = subscriptionRepository;
        this.matchRepository = matchRepository;
    }

    @GetMapping("/vapid-public-key")
    public ResponseEntity<Map<String, Object>> vapidKey() {
        boolean enabled = !vapidPublicKey.isBlank() && !vapidPrivateKey.isBlank();
        Map<String, Object> body = new HashMap<>();
        body.put("enabled", enabled);
        body.put("publicKey", enabled ? vapidPublicKey : null);
        return ResponseEntity.ok(body);
    }

    @PostMapping("/subscribe")
    @Transactional
    public ResponseEntity<Map<String, Object>> subscribe(@RequestBody(required = false) SubscriptionRequest request) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        if (request == null || request.matchId() == null || request.matchId().isBlank()
                || request.endpoint() == null || request.endpoint().isBlank()) {
            throw new AppException(400, ErrorCode.INVALID_REQUEST, "matchId and endpoint are required");
        }
        if (!matchRepository.existsById(request.matchId())) {
            throw new AppException(404, ErrorCode.NOT_FOUND, "Match not found");
        }
        String p256dh = request.keys() != null ? request.keys().get("p256dh") : null;
        String auth = request.keys() != null ? request.keys().get("auth") : null;

        PushSubscription sub = subscriptionRepository.findByMatchIdAndEndpoint(request.matchId(), request.endpoint())
                .orElseGet(() -> new PushSubscription(request.matchId(), userId, request.endpoint(), p256dh, auth));
        sub.setP256dh(p256dh);
        sub.setAuth(auth);
        subscriptionRepository.save(sub);

        return ResponseEntity.ok(Map.of("subscribed", true, "matchId", request.matchId()));
    }

    @PostMapping("/unsubscribe")
    @Transactional
    public ResponseEntity<Map<String, Object>> unsubscribe(@RequestBody(required = false) SubscriptionRequest request) {
        if (CurrentUser.getUserId() == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        if (request != null && request.matchId() != null && request.endpoint() != null) {
            subscriptionRepository.deleteByMatchIdAndEndpoint(request.matchId(), request.endpoint());
        }
        return ResponseEntity.ok(Map.of("subscribed", false));
    }

    public void notifyWicketIfSubscribed(String matchId, BallDto ball) {
        List<PushSubscription> subs = subscriptionRepository.findByMatchId(matchId);
        if (subs.isEmpty() || vapidPublicKey.isBlank() || vapidPrivateKey.isBlank()) {
            return;
        }
        log.info("Wicket notification queued for {} subscriber(s) on match {} (seq {})",
                subs.size(), matchId, ball.seq());
    }

    record SubscriptionRequest(String matchId, String endpoint, Map<String, String> keys) {
    }
}
