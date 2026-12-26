package com.krikbuzz.push.controller;

import com.krikbuzz.auth.security.CurrentUser;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import com.krikbuzz.push.dto.SubscriptionRequest;
import com.krikbuzz.push.dto.SubscriptionResponse;
import com.krikbuzz.push.dto.VapidPublicKeyResponse;
import com.krikbuzz.push.service.PushService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST controller for Web Push VAPID public key lookup and subscription management. */
@RestController
@RequestMapping("/api/push")
public class PushController {

    private final PushService pushService;

    public PushController(PushService pushService) {
        this.pushService = pushService;
    }

    @GetMapping("/vapid-public-key")
    public ResponseEntity<VapidPublicKeyResponse> vapidKey() {
        return ResponseEntity.ok(pushService.getVapidPublicKey());
    }

    @PostMapping("/subscribe")
    public ResponseEntity<SubscriptionResponse> subscribe(@RequestBody(required = false) SubscriptionRequest request) {
        Long userId = CurrentUser.getUserId();
        if (userId == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        return ResponseEntity.ok(pushService.subscribe(userId, request));
    }

    @PostMapping("/unsubscribe")
    public ResponseEntity<SubscriptionResponse> unsubscribe(
            @RequestBody(required = false) SubscriptionRequest request) {
        if (CurrentUser.getUserId() == null) {
            throw new AppException(401, ErrorCode.UNAUTHENTICATED, "Authentication required");
        }
        return ResponseEntity.ok(pushService.unsubscribe(request));
    }
}
