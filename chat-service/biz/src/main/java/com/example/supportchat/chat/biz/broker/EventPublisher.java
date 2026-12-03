package com.example.supportchat.chat.biz.broker;

import com.example.supportchat.chat.biz.common.LogContext;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.Order;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends every saved event to the real-time delivery service, in the background.
 * The request thread only hands the work over, so it can return its database connection and respond at once.
 */
@Slf4j
@Component
public class EventPublisher {

    private final MessageBroker broker;
    private final MeterRegistry metrics;
    private final TaskExecutor publishExecutor;

    public EventPublisher(MessageBroker broker, MeterRegistry metrics,
                          @Qualifier("publishExecutor") TaskExecutor publishExecutor) {
        this.broker = broker;
        this.metrics = metrics;
        this.publishExecutor = publishExecutor;
    }

    // Order 1: the publish is handed over before the bot router (order 2) runs.
    // Publishes for one channel may now reach the delivery service out of order; clients sort by sequence.
    @Order(1)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEventSaved(EventSaved saved) {
        try {
            publishExecutor.execute(() -> publish(saved));
        } catch (TaskRejectedException busy) {
            // Queue is full: skip live delivery rather than slow down the sender. The event is saved.
            metrics.counter("chat.publish.rejected").increment();
            log.warn("publish REJECTED (queue full) channel={} sequence={}",
                    saved.channelId(), saved.event().sequence());
        }
    }

    private void publish(EventSaved saved) {
        // A different thread: the request's logging context is not here, so set the ids again.
        MDC.put(LogContext.CONVERSATION_ID, String.valueOf(saved.conversationId()));
        MDC.put(LogContext.CHANNEL_ID, String.valueOf(saved.channelId()));
        MDC.put(LogContext.EVENT_ID, String.valueOf(saved.event().eventId()));
        Timer.Sample timing = Timer.start(metrics);
        String outcome = "success";
        try {
            broker.publish(saved.channelId(), saved.conversationId(), saved.event());
            log.info("published sequence={} type={}", saved.event().sequence(), saved.event().type());
        } catch (RuntimeException ex) {
            outcome = "failure";
            log.warn("publish FAILED sequence={} type={}: {}",
                    saved.event().sequence(), saved.event().type(), ex.toString());
        } finally {
            // Metric "chat.publish": how long the live-delivery call took, split by success/failure.
            timing.stop(Timer.builder("chat.publish")
                    .description("Time to publish a saved event to the real-time delivery service")
                    .tag("outcome", outcome)
                    .publishPercentileHistogram()
                    .register(metrics));
            MDC.clear();
        }
    }
}
