package com.example.supportchat.chat.biz.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.example.supportchat.chat.biz.broker.EventSaved;
import com.example.supportchat.chat.data.outbox.OutboxEntity;
import com.example.supportchat.chat.data.outbox.OutboxRepository;
import com.example.supportchat.chat.protocol.channel.RoleType;
import com.example.supportchat.chat.protocol.event.EventResponse;
import com.example.supportchat.chat.protocol.event.EventType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OutboxWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-01T08:00:00Z");
    private static final UUID CONV = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID EVENT = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");

    private final OutboxRepository outbox = mock(OutboxRepository.class);
    private final OutboxWriter writer = new OutboxWriter(outbox, new ObjectMapper().findAndRegisterModules(),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void savedEventGetsAnOutboxRow() {
        writer.onEventSaved(new EventSaved(7L, CONV, event(42L, EventType.MESSAGE)));

        ArgumentCaptor<OutboxEntity> row = ArgumentCaptor.forClass(OutboxEntity.class);
        verify(outbox).save(row.capture());
        assertThat(row.getValue().getChannelId()).isEqualTo(7L);
        assertThat(row.getValue().getConversationId()).isEqualTo(CONV);
        assertThat(row.getValue().getEventId()).isEqualTo(EVENT);
        assertThat(row.getValue().getEventType()).isEqualTo("MESSAGE");
        assertThat(row.getValue().getCreatedAt()).isEqualTo(NOW);
        assertThat(row.getValue().getPublishedAt()).isNull();
        assertThat(row.getValue().getEventJson())
                .contains("\"channelId\":7", CONV.toString(), EVENT.toString(), "hello");
    }

    @Test
    void typingIndicatorIsNotPublished() {
        writer.onEventSaved(new EventSaved(7L, CONV, event(null, EventType.TYPING)));

        verifyNoInteractions(outbox);
    }

    private static EventResponse event(Long id, EventType type) {
        return new EventResponse(id, EVENT, 7L, 3, type, "cust-1", RoleType.CUSTOMER,
                Map.of("text", "hello"), NOW);
    }
}
