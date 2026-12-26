package com.krikbuzz.push.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.common.config.AppProperties.PushProperties;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import com.krikbuzz.match.dto.BallDto;
import com.krikbuzz.match.repository.MatchRepository;
import com.krikbuzz.push.dto.SubscriptionRequest;
import com.krikbuzz.push.dto.SubscriptionResponse;
import com.krikbuzz.push.dto.VapidPublicKeyResponse;
import com.krikbuzz.push.entity.PushSubscription;
import com.krikbuzz.push.repository.PushSubscriptionRepository;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages persisted browser Web Push subscriptions and dispatches VAPID-signed wicket alerts. */
@Service
public class PushService {

    private static final Logger log = LoggerFactory.getLogger(PushService.class);
    private static final long VAPID_EXPIRY_SECONDS = 12 * 3600L;

    private final PushProperties properties;
    private final PushSubscriptionRepository subscriptionRepository;
    private final MatchRepository matchRepository;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public PushService(
            PushProperties properties,
            PushSubscriptionRepository subscriptionRepository,
            MatchRepository matchRepository,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.subscriptionRepository = subscriptionRepository;
        this.matchRepository = matchRepository;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    public VapidPublicKeyResponse getVapidPublicKey() {
        String pub = trimOrEmpty(properties.publicKey());
        String priv = trimOrEmpty(properties.privateKey());
        boolean enabled = !pub.isBlank() && !priv.isBlank();
        return new VapidPublicKeyResponse(enabled, enabled ? pub : null);
    }

    @Transactional
    public SubscriptionResponse subscribe(Long userId, SubscriptionRequest request) {
        if (request == null || request.matchId() == null || request.matchId().isBlank()
                || request.endpoint() == null || request.endpoint().isBlank()) {
            throw new AppException(400, ErrorCode.INVALID_REQUEST, "matchId and endpoint are required");
        }
        if (!matchRepository.existsById(request.matchId())) {
            throw new AppException(404, ErrorCode.NOT_FOUND, "Match not found");
        }
        String p256dh = request.keys() != null ? request.keys().get("p256dh") : null;
        String auth = request.keys() != null ? request.keys().get("auth") : null;

        PushSubscription sub = subscriptionRepository
                .findByMatchIdAndEndpoint(request.matchId(), request.endpoint())
                .orElseGet(() -> new PushSubscription(request.matchId(), userId, request.endpoint(), p256dh, auth));
        sub.setP256dh(p256dh);
        sub.setAuth(auth);
        subscriptionRepository.save(sub);
        return new SubscriptionResponse(true, request.matchId());
    }

    @Transactional
    public SubscriptionResponse unsubscribe(SubscriptionRequest request) {
        String matchId = request != null ? request.matchId() : null;
        if (matchId != null && request.endpoint() != null) {
            subscriptionRepository.deleteByMatchIdAndEndpoint(matchId, request.endpoint());
        }
        return new SubscriptionResponse(false, matchId);
    }

    @Async("commentaryExecutor")
    public void notifyWicketIfSubscribed(String matchId, BallDto ball) {
        String pub = trimOrEmpty(properties.publicKey());
        String priv = trimOrEmpty(properties.privateKey());
        if (pub.isBlank() || priv.isBlank()) {
            return;
        }
        List<PushSubscription> subs = subscriptionRepository.findByMatchId(matchId);
        if (subs.isEmpty()) {
            return;
        }

        PrivateKey privateKey = parseVapidPrivateKey(priv);
        if (privateKey == null) {
            log.warn("Invalid VAPID_PRIVATE_KEY; skipping push delivery for match {} seq {}", matchId, ball.seq());
            return;
        }

        String subject = trimOrEmpty(properties.subject());
        if (subject.isBlank()) {
            subject = "mailto:admin@krikbuzz.local";
        }

        for (PushSubscription sub : subs) {
            try {
                URI endpointUri = URI.create(sub.getEndpoint());
                String audience = endpointUri.getScheme() + "://" + endpointUri.getAuthority();
                String jwt = buildVapidJwt(audience, subject, privateKey);

                HttpRequest req = HttpRequest.newBuilder()
                        .uri(endpointUri)
                        .timeout(Duration.ofSeconds(4))
                        .header("Authorization", "vapid t=" + jwt + ", k=" + pub)
                        .header("TTL", "60")
                        .header("Urgency", "high")
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build();

                HttpResponse<Void> resp = httpClient.send(req, HttpResponse.BodyHandlers.discarding());
                if (resp.statusCode() == 404 || resp.statusCode() == 410) {
                    subscriptionRepository.deleteByMatchIdAndEndpoint(matchId, sub.getEndpoint());
                } else if (resp.statusCode() >= 400) {
                    log.debug("Web Push endpoint returned HTTP {} for match {}", resp.statusCode(), matchId);
                }
            } catch (Exception e) {
                log.debug("Web Push dispatch skipped for endpoint on match {}: {}", matchId, e.getMessage());
            }
        }
    }

    private String buildVapidJwt(String audience, String subject, PrivateKey key) throws Exception {
        Base64.Encoder urlEnc = Base64.getUrlEncoder().withoutPadding();
        String headerJson = objectMapper.writeValueAsString(Map.of("typ", "JWT", "alg", "ES256"));
        long exp = Instant.now().getEpochSecond() + VAPID_EXPIRY_SECONDS;
        String claimsJson = objectMapper.writeValueAsString(Map.of("aud", audience, "exp", exp, "sub", subject));

        String signingInput = urlEnc.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8))
                + "."
                + urlEnc.encodeToString(claimsJson.getBytes(StandardCharsets.UTF_8));

        Signature sig = Signature.getInstance("SHA256withECDSA");
        sig.initSign(key);
        sig.update(signingInput.getBytes(StandardCharsets.UTF_8));
        byte[] der = sig.sign();
        byte[] rawRs = derToRaw64(der);
        return signingInput + "." + urlEnc.encodeToString(rawRs);
    }

    private static PrivateKey parseVapidPrivateKey(String rawKey) {
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(rawKey);
            KeyFactory kf = KeyFactory.getInstance("EC");
            if (decoded.length == 32) {
                AlgorithmParameters params = AlgorithmParameters.getInstance("EC");
                params.init(new ECGenParameterSpec("secp256r1"));
                ECParameterSpec ecSpec = params.getParameterSpec(ECParameterSpec.class);
                return kf.generatePrivate(new ECPrivateKeySpec(new BigInteger(1, decoded), ecSpec));
            }
            return kf.generatePrivate(new PKCS8EncodedKeySpec(decoded));
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] derToRaw64(byte[] der) {
        int rLen = der[3] & 0xFF;
        int rStart = 4;
        int sLenPos = rStart + rLen + 1;
        int sLen = der[sLenPos] & 0xFF;
        int sStart = sLenPos + 1;

        byte[] out = new byte[64];
        copyIntComponent(der, rStart, rLen, out, 0);
        copyIntComponent(der, sStart, sLen, out, 32);
        return out;
    }

    private static void copyIntComponent(byte[] src, int offset, int len, byte[] dest, int destPos) {
        byte[] slice = Arrays.copyOfRange(src, offset, offset + len);
        int start = 0;
        while (start < slice.length - 32 && slice[start] == 0) {
            start++;
        }
        int copyLen = Math.min(32, slice.length - start);
        System.arraycopy(slice, start + (slice.length - start - copyLen), dest, destPos + (32 - copyLen), copyLen);
    }

    private static String trimOrEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
