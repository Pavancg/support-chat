package com.example.supportchat.assistant.conversation;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

interface ConversationTurnRepository extends JpaRepository<ConversationTurn, Long> {

    /** The newest turns first, at most {@code limit} of them. */
    List<ConversationTurn> findByConversationIdOrderByIdDesc(UUID conversationId, Limit limit);
}
