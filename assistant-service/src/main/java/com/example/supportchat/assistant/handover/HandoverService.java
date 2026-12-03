package com.example.supportchat.assistant.handover;

import com.example.supportchat.assistant.conversation.Conversation;
import com.example.supportchat.assistant.conversation.ConversationStore;
import com.example.supportchat.assistant.chatservice.ChatServiceClient;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Hands a bot conversation over to a human agent in chat-service.
 * One place for this logic, used by the handover endpoint, the tool the model can call, and the retry job.
 *
 * The order matters:
 *   1. Record the intent first: the conversation becomes HANDOVER_PENDING (the bot stops answering).
 *   2. Call chat-service, with timeouts and a few retries for errors that may pass (timeout, connection refused, 5xx).
 *   3. Only after chat-service confirms does the conversation become HANDED_OVER.
 * If chat-service cannot be reached, the conversation stays HANDOVER_PENDING and PendingHandoverRetrier tries again later.
 * Every attempt sends the same conversationId, and chat-service returns the same channel for it, so retries are safe:
 * even when an attempt timed out after chat-service had already created the channel.
 */
@Service
public class HandoverService {

    private static final Logger log = LoggerFactory.getLogger(HandoverService.class);

    /** The handover could not be completed now (chat-service refused it or could not be reached). */
    public static class HandoverFailedException extends RuntimeException {
        public HandoverFailedException(String message) {
            super(message);
        }
    }

    private final ConversationStore store;
    private final ChatServiceClient chatService;
    private final String experienceId;
    private final int maxAttempts;
    private final Duration backoff;

    public HandoverService(ConversationStore store, ChatServiceClient chatService,
                           @Value("${assistant.experience-id}") String experienceId,
                           @Value("${assistant.handover.max-attempts:3}") int maxAttempts,
                           @Value("${assistant.handover.backoff:300ms}") Duration backoff) {
        this.store = store;
        this.chatService = chatService;
        this.experienceId = experienceId;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.backoff = backoff;
    }

    /** Returns the conversation in its HANDED_OVER state. Safe to repeat. */
    public Conversation handover(UUID conversationId, String reason) {
        Conversation conversation = store.find(conversationId)
                .orElseThrow(() -> new HandoverFailedException("No conversation " + conversationId));
        if (conversation.status() == Conversation.Status.HANDED_OVER) {
            return conversation;
        }
        if (conversation.status() == Conversation.Status.BOT) {
            // 1. Record the intent before calling chat-service, so it is not lost if this service fails mid-call.
            store.markHandoverPending(conversationId);
            log.info("conv={} handover pending", conversationId);
        }

        // 2. Ask chat-service, retrying errors that may pass.
        ChatServiceClient.HandoverResult result = callChatService(conversationId, conversation.customerId(), reason);

        // 3. chat-service confirmed: only now is the customer told they are connected.
        Conversation handedOver = store.markHandedOver(conversationId, result.channelId());
        log.info("conv={} handover {} -> chat-service channel {}", conversationId, result.status(), result.channelId());
        return handedOver;
    }

    private ChatServiceClient.HandoverResult callChatService(UUID conversationId, String customerId, String reason) {
        Duration wait = backoff;
        for (int attempt = 1; ; attempt++) {
            RestClientException failure;
            try {
                return chatService.handover(conversationId, experienceId, customerId, reason);
            } catch (RestClientResponseException e) {
                if (!e.getStatusCode().is5xxServerError()) {
                    // 4xx (for example 403): asking again would get the same answer, so do not retry.
                    log.warn("conv={} handover REJECTED by chat-service: {} {}", conversationId, e.getStatusCode(),
                            e.getResponseBodyAsString());
                    throw new HandoverFailedException("chat-service rejected the handover (" + e.getStatusCode() + ")");
                }
                failure = e;
            } catch (RestClientException e) {
                failure = e;   // timeout or connection refused: may work on the next attempt
            }
            if (attempt >= maxAttempts) {
                log.warn("conv={} handover FAILED after {} attempts, stays pending: {}",
                        conversationId, attempt, failure.toString());
                throw new HandoverFailedException(
                        "chat-service could not be reached. The handover stays pending and will be retried.");
            }
            log.warn("conv={} handover attempt {} of {} failed ({}), retrying in {}",
                    conversationId, attempt, maxAttempts, failure.getClass().getSimpleName(), wait);
            sleep(wait);
            wait = wait.multipliedBy(2);   // back off: give a struggling chat-service more time each attempt
        }
    }

    private static void sleep(Duration wait) {
        try {
            Thread.sleep(wait.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HandoverFailedException("Interrupted while waiting to retry the handover");
        }
    }
}
