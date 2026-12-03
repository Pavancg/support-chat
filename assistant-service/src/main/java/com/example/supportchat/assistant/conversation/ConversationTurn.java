package com.example.supportchat.assistant.conversation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One saved message of a conversation: who said it, what, and when. */
@Entity
@Table(name = "conversation_turn")
public class ConversationTurn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false, updatable = false)
    private UUID conversationId;

    @Column(nullable = false, length = 100)
    private String sender;

    @Column(nullable = false, columnDefinition = "text")
    private String text;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ConversationTurn() {
        // for JPA
    }

    ConversationTurn(UUID conversationId, String sender, String text, Instant now) {
        this.conversationId = conversationId;
        this.sender = sender;
        this.text = text;
        this.createdAt = now;
    }

    Conversation.Turn toTurn() {
        return new Conversation.Turn(sender, text, createdAt);
    }
}
