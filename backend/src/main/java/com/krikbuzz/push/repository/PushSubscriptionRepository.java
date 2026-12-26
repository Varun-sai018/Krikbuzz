package com.krikbuzz.push.repository;

import com.krikbuzz.push.entity.PushSubscription;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {
    Optional<PushSubscription> findByMatchIdAndEndpoint(String matchId, String endpoint);

    List<PushSubscription> findByMatchId(String matchId);

    void deleteByMatchIdAndEndpoint(String matchId, String endpoint);
}
