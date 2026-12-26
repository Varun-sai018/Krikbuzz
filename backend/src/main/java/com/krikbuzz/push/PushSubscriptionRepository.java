package com.krikbuzz.push;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {
    Optional<PushSubscription> findByMatchIdAndEndpoint(String matchId, String endpoint);
    List<PushSubscription> findByMatchId(String matchId);
    void deleteByMatchIdAndEndpoint(String matchId, String endpoint);
}
