package com.krikbuzz.chat.repository;

import com.krikbuzz.chat.entity.ChatMessage;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    @Query("SELECT c FROM ChatMessage c WHERE c.matchId = :matchId ORDER BY c.createdAt DESC")
    List<ChatMessage> findRecentByMatchId(@Param("matchId") String matchId, Pageable pageable);
}
