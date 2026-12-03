package com.example.supportchat.chat.protocol.handover;

import java.util.UUID;

/** chat-service's answer to a handover: it now owns the conversation, in this channel. */
public record HandoverResponse(
        UUID conversationId,
        Long channelId,
        String status,       // always "COMPLETED" when the call succeeds
        boolean created      // false when this conversation had already been handed over (a retry)
) {
    public static final String COMPLETED = "COMPLETED";
}
