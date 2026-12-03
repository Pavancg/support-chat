package com.example.supportchat.chat.protocol.channel;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ChannelResponse(
        Long id,
        UUID conversationId,
        String experienceId,
        ChannelStatus status,
        Map<String, Object> attributes,
        String createdBy,
        Instant createdAt,
        Instant endedAt
) {
}
