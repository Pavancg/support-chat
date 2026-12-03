package com.example.supportchat.chat.biz.handover;

import com.example.supportchat.chat.biz.Channel.ChannelService;
import com.example.supportchat.chat.biz.common.Caller;
import com.example.supportchat.chat.biz.common.LogContext;
import com.example.supportchat.chat.biz.error.DomainException;
import com.example.supportchat.chat.biz.error.ErrorCode;
import com.example.supportchat.chat.biz.event.ChannelEventRecorder;
import com.example.supportchat.chat.biz.rbac.ChannelPermissions;
import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.repository.ChannelRepository;
import com.example.supportchat.chat.protocol.channel.AddMemberRequest;
import com.example.supportchat.chat.protocol.channel.ChannelResponse;
import com.example.supportchat.chat.protocol.channel.CreateChannelRequest;
import com.example.supportchat.chat.protocol.channel.RoleType;
import com.example.supportchat.chat.protocol.event.EventType;
import com.example.supportchat.chat.protocol.handover.HandoverRequest;
import com.example.supportchat.chat.protocol.handover.HandoverResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * AI-to-human handover: the AI service asks chat-service to take over a conversation.
 * chat-service opens a channel for that conversationId with the customer in it, and answers "COMPLETED".
 * After that the customer and the agent talk to chat-service directly; the AI service is not involved again.
 * The bot's earlier conversation is NOT copied here: it stays with the AI service.
 *
 * Safe to retry, even when two requests for the same conversation arrive at the same moment:
 *   - a later retry finds the channel and gets it back (200 instead of 201);
 *   - when two requests race, the database's unique constraint on conversation_id lets only one insert win.
 *     The loser's transaction is then broken (PostgreSQL rejects every further query in it), so it is rolled
 *     back, and the winner's channel is read in a NEW transaction and returned. The caller never sees a 409.
 * That is why this class runs its transactions itself instead of using @Transactional on accept().
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HandoverService {

    private final ChannelRepository channelRepository;
    private final ChannelService channelService;
    private final ChannelEventRecorder recorder;
    private final ChannelPermissions permissions;
    private final Clock clock;
    private final TransactionOperations transactions;

    public HandoverResponse accept(Caller caller, HandoverRequest request) {
        permissions.requireService(caller, "hand over conversations");
        try {
            return transactions.execute(status -> acceptInTransaction(caller, request));
        } catch (DomainException e) {
            if (e.getCode() != ErrorCode.CONVERSATION_ALREADY_EXISTS) {
                throw e;
            }
            // Lost a race: another request created the channel between our lookup and our insert.
            // Our transaction has been rolled back; read the winner's channel in a fresh one.
            log.info("handover race lost: returning the channel the other request created");
            return transactions.execute(status -> repeated(request.conversationId()))
                    .orElseThrow(() -> e);
        }
    }

    private HandoverResponse acceptInTransaction(Caller caller, HandoverRequest request) {
        // Fast path for retries: the same conversationId always maps to the same channel.
        Optional<HandoverResponse> existing = repeated(request.conversationId());
        if (existing.isPresent()) {
            return existing.get();
        }

        ChannelResponse created = channelService.create(caller, new CreateChannelRequest(
                request.experienceId(),
                Map.of("source", "handover"),
                List.of(new AddMemberRequest(request.customerId(), RoleType.CUSTOMER)),
                request.conversationId()));

        // Record the handover in the conversation history (holds the channel lock, like every event writer).
        ChannelEntity channel = channelRepository.findByIdForUpdate(created.id()).orElseThrow();
        Map<String, Object> payload = new HashMap<>();
        payload.put("customerId", request.customerId());
        payload.put("requestedBy", caller.userId());
        if (request.reason() != null && !request.reason().isBlank()) {
            payload.put("reason", request.reason());
        }
        recorder.record(channel, EventType.HANDOVER_REQUESTED, caller.userId(), RoleType.ASSISTANT.id(),
                payload, Instant.now(clock));

        log.info("handover completed customer={} by={}", request.customerId(), caller.userId());
        return new HandoverResponse(request.conversationId(), created.id(), HandoverResponse.COMPLETED, true);
    }

    /** The answer for a conversation that already has a channel: same channel, created = false. */
    private Optional<HandoverResponse> repeated(UUID conversationId) {
        return channelRepository.findByConversationId(conversationId).map(channel -> {
            LogContext.channel(channel);
            log.info("handover repeated: conversation already has a channel");
            return new HandoverResponse(conversationId, channel.getId(), HandoverResponse.COMPLETED, false);
        });
    }
}
