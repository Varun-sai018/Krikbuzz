package com.krikbuzz.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.common.config.AppProperties.PushProperties;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.match.repository.MatchRepository;
import com.krikbuzz.push.dto.SubscriptionRequest;
import com.krikbuzz.push.dto.SubscriptionResponse;
import com.krikbuzz.push.dto.VapidPublicKeyResponse;
import com.krikbuzz.push.entity.PushSubscription;
import com.krikbuzz.push.repository.PushSubscriptionRepository;
import com.krikbuzz.push.service.PushService;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PushServiceTest {

    @Test
    void returnsDisabledWhenVapidKeysMissingAndEnabledWhenConfigured() {
        PushService disabled = new PushService(
                new PushProperties("", "", ""),
                mock(PushSubscriptionRepository.class),
                mock(MatchRepository.class),
                new ObjectMapper());
        assertThat(disabled.getVapidPublicKey()).isEqualTo(new VapidPublicKeyResponse(false, null));

        PushService enabled = new PushService(
                new PushProperties("pubKey123", "privKey123", "mailto:admin@test.local"),
                mock(PushSubscriptionRepository.class),
                mock(MatchRepository.class),
                new ObjectMapper());
        assertThat(enabled.getVapidPublicKey()).isEqualTo(new VapidPublicKeyResponse(true, "pubKey123"));
    }

    @Test
    void subscribesValidMatchAndRejectsUnknownMatch() {
        PushSubscriptionRepository repo = mock(PushSubscriptionRepository.class);
        MatchRepository matchRepo = mock(MatchRepository.class);
        PushService service = new PushService(new PushProperties("", "", ""), repo, matchRepo, new ObjectMapper());

        when(matchRepo.existsById("demo")).thenReturn(true);
        when(repo.findByMatchIdAndEndpoint("demo", "https://push.test/1")).thenReturn(Optional.empty());
        when(repo.save(any(PushSubscription.class))).thenAnswer(inv -> inv.getArgument(0));

        SubscriptionResponse ok = service.subscribe(
                10L,
                new SubscriptionRequest(
                        "demo", "https://push.test/1", Map.of("p256dh", "k1", "auth", "k2")));
        assertThat(ok.subscribed()).isTrue();
        verify(repo).save(any(PushSubscription.class));

        when(matchRepo.existsById("nope")).thenReturn(false);
        assertThatThrownBy(() -> service.subscribe(
                        10L, new SubscriptionRequest("nope", "https://push.test/1", Map.of())))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Match not found");
    }
}
