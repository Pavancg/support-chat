package com.example.supportchat.chat.biz.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.supportchat.chat.data.outbox.OutboxEntity;
import com.example.supportchat.chat.data.outbox.OutboxRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionOperations;

class OutboxPublisherTest {

    private static final Instant NOW = Instant.parse("2026-12-01T08:00:00Z");

    private final OutboxRepository outbox = mock(OutboxRepository.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final OutboxPublisher publisher = new OutboxPublisher(outbox, kafka,
            TransactionOperations.withoutTransaction(), Clock.fixed(NOW, ZoneOffset.UTC), metrics,
            "chat.chat-events", 100, Duration.ofDays(3));

    @Test
    @SuppressWarnings("unchecked")
    void confirmedRowsAreMarkedPublishedAndKeyedByChannel() {
        OutboxEntity first = row(7L);
        OutboxEntity second = row(8L);
        when(outbox.lockNextBatch(anyInt())).thenReturn(List.of(first, second));
        when(kafka.send(any(ProducerRecord.class))).thenReturn(confirmed());

        publisher.publishPending();

        assertThat(first.getPublishedAt()).isEqualTo(NOW);
        assertThat(second.getPublishedAt()).isEqualTo(NOW);
        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka, times(2)).send(sent.capture());
        assertThat(sent.getAllValues()).extracting(ProducerRecord::key).containsExactly("7", "8");
        assertThat(sent.getValue().headers().lastHeader(OutboxPublisher.CONVERSATION_HEADER)).isNotNull();
        assertThat(metrics.counter("chat.outbox.published").count()).isEqualTo(2.0);
    }

    @Test
    @SuppressWarnings("unchecked")
    void kafkaDownLeavesRowsUnpublishedAndStopsTheBatch() {
        OutboxEntity first = row(7L);
        OutboxEntity second = row(8L);
        when(outbox.lockNextBatch(anyInt())).thenReturn(List.of(first, second));
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new TimeoutException("Kafka unreachable")));

        publisher.publishPending();

        assertThat(first.getPublishedAt()).isNull();
        assertThat(first.getAttempts()).isEqualTo(1);
        assertThat(first.getLastError()).contains("Kafka unreachable");
        // The second row was not even tried: it waits for the next round, behind the first.
        verify(kafka, times(1)).send(any(ProducerRecord.class));
        assertThat(second.getAttempts()).isZero();
        assertThat(second.getPublishedAt()).isNull();
    }

    @Test
    void nothingToDoWhenTheOutboxIsEmpty() {
        when(outbox.lockNextBatch(anyInt())).thenReturn(List.of());

        publisher.publishPending();

        org.mockito.Mockito.verifyNoInteractions(kafka);
    }

    private static OutboxEntity row(long channelId) {
        OutboxEntity row = new OutboxEntity();
        row.setChannelId(channelId);
        row.setConversationId(UUID.randomUUID());
        row.setEventId(UUID.randomUUID());
        row.setEventType("MESSAGE");
        row.setEventJson("{\"channelId\":" + channelId + "}");
        row.setCreatedAt(NOW);
        return row;
    }

    @SuppressWarnings("unchecked")
    private static CompletableFuture<SendResult<String, String>> confirmed() {
        return CompletableFuture.completedFuture(mock(SendResult.class));
    }
}
