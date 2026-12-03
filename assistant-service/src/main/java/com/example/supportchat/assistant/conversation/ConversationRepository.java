package com.example.supportchat.assistant.conversation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    List<Conversation> findByCustomerIdOrderByUpdatedAtDesc(String customerId);

    /** Conversations in a status that have not changed since a given time, oldest first, at most 50. */
    List<Conversation> findTop50ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(Conversation.Status status, Instant before);
}
