package com.example.supportchat.assistant.handover;

import com.example.supportchat.assistant.conversation.Conversation;
import com.example.supportchat.assistant.conversation.ConversationStore;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Finishes handovers that got stuck in HANDOVER_PENDING (chat-service was down, or this service restarted mid-call),
 * so the customer is connected even if they never tap "talk to an agent" again.
 * Safe to run on several instances at once: chat-service returns the same channel for the same conversationId.
 */
@Component
public class PendingHandoverRetrier {

    private static final Logger log = LoggerFactory.getLogger(PendingHandoverRetrier.class);

    private final ConversationStore store;
    private final HandoverService handovers;
    private final Duration stuckAfter;

    public PendingHandoverRetrier(ConversationStore store, HandoverService handovers,
                                  @Value("${assistant.handover.stuck-after:30s}") Duration stuckAfter) {
        this.store = store;
        this.handovers = handovers;
        this.stuckAfter = stuckAfter;
    }

    @Scheduled(initialDelayString = "${assistant.handover.retry-every-ms:30000}",
               fixedDelayString = "${assistant.handover.retry-every-ms:30000}")
    public void retryPendingHandovers() {
        // Leave very recent ones alone: their first attempt may still be running.
        List<Conversation> stuck = store.findPendingHandovers(Instant.now().minus(stuckAfter));
        for (Conversation conversation : stuck) {
            try {
                handovers.handover(conversation.id(), "Retry of a handover that did not complete");
                log.info("conv={} pending handover completed by the retry job", conversation.id());
            } catch (RuntimeException e) {
                // One failing conversation must not stop the others; it is tried again next round.
                log.warn("conv={} pending handover still failing: {}", conversation.id(), e.getMessage());
            }
        }
    }
}
