package com.example.supportchat.assistant.conversation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One customer conversation with the bot. Stored in assistant-service's own database, not in chat-service. */
@Entity
@Table(name = "conversation")
public class Conversation {

    /**
     * BOT: the AI answers. HANDOVER_PENDING: the customer asked for a human and chat-service has not confirmed yet
     * (the bot stops answering; the handover is retried). HANDED_OVER: chat-service confirmed; continue in the agent chat.
     */
    public enum Status { BOT, HANDOVER_PENDING, HANDED_OVER }

    /** Sender name used for the bot's turns. */
    public static final String BOT_SENDER = "bot";

    /** One message of the conversation, as shown to the app and sent to the model. */
    public record Turn(String sender, String text, Instant at) {
    }

    @Id
    private UUID id;

    @Column(name = "customer_id", nullable = false, length = 100)
    private String customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(name = "chat_channel_id")
    private Long chatChannelId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Conversation() {
        // for JPA
    }

    public Conversation(UUID id, String customerId, Instant now) {
        this.id = id;
        this.customerId = customerId;
        this.status = Status.BOT;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID id() {
        return id;
    }

    public String customerId() {
        return customerId;
    }

    public Status status() {
        return status;
    }

    public Long chatChannelId() {
        return chatChannelId;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    void touch(Instant now) {
        this.updatedAt = now;
    }

    /** Records the intent to hand over, before chat-service is called. Only from BOT; repeats change nothing. */
    void markHandoverPending(Instant now) {
        if (status == Status.BOT) {
            this.status = Status.HANDOVER_PENDING;
            this.updatedAt = now;
        }
    }

    void markHandedOver(Long channelId, Instant now) {
        this.status = Status.HANDED_OVER;
        this.chatChannelId = channelId;
        this.updatedAt = now;
    }
}
