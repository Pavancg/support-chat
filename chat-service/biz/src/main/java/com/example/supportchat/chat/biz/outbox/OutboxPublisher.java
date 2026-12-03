package com.example.supportchat.chat.biz.outbox;

import com.example.supportchat.chat.data.outbox.OutboxEntity;
import com.example.supportchat.chat.data.outbox.OutboxRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Sends unpublished outbox rows to Kafka, then marks them published.
 *
 * Delivery is AT LEAST ONCE: if chat-service stops after Kafka confirmed a row but before the row is marked,
 * the row is sent again later. Consumers therefore de-duplicate by event.eventId.
 * Order: rows are sent in id order, keyed by channelId, so one channel's events land on one partition in order.
 * If Kafka is down, rows simply wait; sending a chat message is never slowed or failed by Kafka.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "chat.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisher {

    public static final String CONVERSATION_HEADER = "conversationId";
    private static final long CONFIRM_TIMEOUT_SECONDS = 10;

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionOperations transactions;
    private final Clock clock;
    private final String topic;
    private final int batchSize;
    private final Duration keepPublished;
    private final Counter published;
    private final Counter failed;

    public OutboxPublisher(OutboxRepository outbox, KafkaTemplate<String, String> kafka,
                           TransactionOperations transactions, Clock clock, MeterRegistry metrics,
                           @Value("${chat.outbox.topic:supportchat.chat-events}") String topic,
                           @Value("${chat.outbox.batch-size:100}") int batchSize,
                           @Value("${chat.outbox.keep-published:3d}") Duration keepPublished) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.transactions = transactions;
        this.clock = clock;
        this.topic = topic;
        this.batchSize = batchSize;
        this.keepPublished = keepPublished;
        Gauge.builder("chat.outbox.backlog", outbox, OutboxRepository::countByPublishedAtIsNull)
                .description("Saved events not yet published to Kafka")
                .register(metrics);
        this.published = Counter.builder("chat.outbox.published")
                .description("Events confirmed by Kafka").register(metrics);
        this.failed = Counter.builder("chat.outbox.failed")
                .description("Event publish attempts that failed (retried later)").register(metrics);
    }

    @Scheduled(initialDelayString = "${chat.outbox.poll-ms:500}", fixedDelayString = "${chat.outbox.poll-ms:500}")
    public void publishPending() {
        // One transaction per batch: the rows stay locked (SKIP LOCKED for other instances) until marked.
        // A full, fully confirmed batch means more may be waiting: go again at once instead of sleeping,
        // so the publisher keeps up with a high message rate. Any failure ends the round.
        Integer confirmed;
        do {
            confirmed = transactions.execute(status -> publishBatch());
        } while (confirmed != null && confirmed == batchSize);
    }

    /** Returns how many rows Kafka confirmed. */
    private int publishBatch() {
        List<OutboxEntity> rows = outbox.lockNextBatch(batchSize);
        if (rows.isEmpty()) {
            return 0;
        }

        // 1. Hand the whole batch to the producer; it sends them together and keeps per-partition order.
        List<OutboxEntity> handedOver = new ArrayList<>(rows.size());
        List<CompletableFuture<SendResult<String, String>>> confirmations = new ArrayList<>(rows.size());
        for (OutboxEntity row : rows) {
            CompletableFuture<SendResult<String, String>> confirmation = send(row);
            if (confirmation.isCompletedExceptionally()) {
                // Failed at once (typically Kafka unreachable): stop here, so later rows neither wait
                // for the same failure nor overtake this one. They are tried again next round.
                markFailed(row, confirmation);
                log.warn("outbox: Kafka not reachable, {} event(s) wait for the next attempt: {}",
                        rows.size() - handedOver.size(), row.getLastError());
                break;
            }
            handedOver.add(row);
            confirmations.add(confirmation);
        }

        // 2. Wait for Kafka's confirmations and mark what was confirmed.
        Instant now = Instant.now(clock);
        int ok = 0;
        for (int i = 0; i < handedOver.size(); i++) {
            OutboxEntity row = handedOver.get(i);
            if (confirmed(confirmations.get(i))) {
                row.setPublishedAt(now);
                ok++;
            } else {
                markFailed(row, confirmations.get(i));
            }
        }
        published.increment(ok);
        if (ok > 0) {
            log.debug("outbox: published {} event(s)", ok);
        }
        return ok;
    }

    @Scheduled(initialDelay = 60_000, fixedDelayString = "${chat.outbox.cleanup-ms:3600000}")
    public void deleteOldPublished() {
        Integer deleted = transactions.execute(
                status -> outbox.deletePublishedBefore(Instant.now(clock).minus(keepPublished)));
        if (deleted != null && deleted > 0) {
            log.info("outbox: deleted {} published row(s) older than {}", deleted, keepPublished);
        }
    }

    private CompletableFuture<SendResult<String, String>> send(OutboxEntity row) {
        ProducerRecord<String, String> record =
                new ProducerRecord<>(topic, String.valueOf(row.getChannelId()), row.getEventJson());
        if (row.getConversationId() != null) {
            // Header for tracing: consumers can log the same conversationId chat-service logs.
            record.headers().add(CONVERSATION_HEADER,
                    row.getConversationId().toString().getBytes(StandardCharsets.UTF_8));
        }
        try {
            return kafka.send(record);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private static boolean confirmed(CompletableFuture<SendResult<String, String>> confirmation) {
        try {
            confirmation.get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private void markFailed(OutboxEntity row, CompletableFuture<SendResult<String, String>> confirmation) {
        failed.increment();
        row.setAttempts(row.getAttempts() + 1);
        row.setLastError(truncate(reason(confirmation)));
    }

    private static String reason(CompletableFuture<?> confirmation) {
        try {
            confirmation.getNow(null);
            return "no confirmation from Kafka in time";
        } catch (Exception e) {
            Throwable cause = e instanceof ExecutionException || e.getCause() != null ? e.getCause() : e;
            return cause == null ? e.toString() : cause.toString();
        }
    }

    private static String truncate(String text) {
        return text.length() <= 500 ? text : text.substring(0, 500);
    }
}
