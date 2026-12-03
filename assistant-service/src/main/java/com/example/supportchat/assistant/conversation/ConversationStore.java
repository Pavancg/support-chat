package com.example.supportchat.assistant.conversation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves and loads conversations and their turns (PostgreSQL, database "assistant").
 * Every turn is stored. Callers choose how many recent turns they need:
 * a few for the model's memory, more for the history shown in the app.
 */
@Service
public class ConversationStore {

    private final ConversationRepository conversations;
    private final ConversationTurnRepository turns;

    public ConversationStore(ConversationRepository conversations, ConversationTurnRepository turns) {
        this.conversations = conversations;
        this.turns = turns;
    }

    @Transactional
    public Conversation create(String customerId) {
        return conversations.save(new Conversation(UUID.randomUUID(), customerId, Instant.now()));
    }

    @Transactional(readOnly = true)
    public Optional<Conversation> find(UUID id) {
        return conversations.findById(id);
    }

    /** A customer's conversations, most recently active first. */
    @Transactional(readOnly = true)
    public List<Conversation> findByCustomer(String customerId) {
        return conversations.findByCustomerIdOrderByUpdatedAtDesc(customerId);
    }

    /** The last {@code limit} turns of a conversation, oldest first (the order people read them in). */
    @Transactional(readOnly = true)
    public List<Conversation.Turn> lastTurns(UUID conversationId, int limit) {
        List<Conversation.Turn> newestFirst = turns
                .findByConversationIdOrderByIdDesc(conversationId, Limit.of(limit)).stream()
                .map(ConversationTurn::toTurn)
                .toList();
        List<Conversation.Turn> oldestFirst = new ArrayList<>(newestFirst);
        Collections.reverse(oldestFirst);
        return oldestFirst;
    }

    @Transactional
    public void addTurn(UUID conversationId, String sender, String text) {
        Instant now = Instant.now();
        turns.save(new ConversationTurn(conversationId, sender, text, now));
        conversations.findById(conversationId).ifPresent(c -> c.touch(now));
    }

    /** Saved in its own transaction before chat-service is called, so the intent survives a crash mid-call. */
    @Transactional
    public void markHandoverPending(UUID conversationId) {
        conversations.findById(conversationId).ifPresent(c -> c.markHandoverPending(Instant.now()));
    }

    /** Handovers still waiting for chat-service's confirmation and untouched since {@code before}: work for the retry job. */
    @Transactional(readOnly = true)
    public List<Conversation> findPendingHandovers(Instant before) {
        return conversations.findTop50ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(
                Conversation.Status.HANDOVER_PENDING, before);
    }

    @Transactional
    public Conversation markHandedOver(UUID conversationId, Long channelId) {
        Conversation conversation = conversations.findById(conversationId).orElseThrow();
        conversation.markHandedOver(channelId, Instant.now());
        return conversation;
    }
}
