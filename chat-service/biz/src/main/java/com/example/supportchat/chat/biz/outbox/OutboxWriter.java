package com.example.supportchat.chat.biz.outbox;

import com.example.supportchat.chat.biz.broker.EventSaved;
import com.example.supportchat.chat.data.outbox.OutboxEntity;
import com.example.supportchat.chat.data.outbox.OutboxRepository;
import com.example.supportchat.chat.protocol.event.EventResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Adds an outbox row for every saved chat event, in the SAME transaction that saved the event.
 *
 * BEFORE_COMMIT runs inside that transaction, just before it commits. So the event and its outbox row are
 * committed together, or (if anything fails) neither is: an event can never be saved without being queued
 * for Kafka. Every writer of events (messages, joins, leaves, handover, end of chat) already raises
 * EventSaved, so none of them needed changing.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "chat.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxWriter {

    private final OutboxRepository outbox;
    private final ObjectMapper json;
    private final Clock clock;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onEventSaved(EventSaved saved) {
        EventResponse event = saved.event();
        if (event.id() == null) {
            return;   // typing indicator: never saved, so never published
        }
        OutboxEntity row = new OutboxEntity();
        row.setChannelId(saved.channelId());
        row.setConversationId(saved.conversationId());
        row.setEventId(event.eventId());
        row.setEventType(event.type().name());
        row.setEventJson(toJson(new OutboxMessage(saved.channelId(), saved.conversationId(), event)));
        row.setCreatedAt(Instant.now(clock));
        outbox.save(row);
    }

    private String toJson(OutboxMessage message) {
        try {
            return json.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            // Failing here rolls the whole transaction back: better no event than an event that is never published.
            throw new IllegalStateException("Could not serialise event " + message.event().eventId(), e);
        }
    }
}
