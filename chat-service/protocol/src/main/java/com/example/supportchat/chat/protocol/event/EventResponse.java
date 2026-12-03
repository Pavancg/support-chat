package com.example.supportchat.chat.protocol.event;

import com.example.supportchat.chat.protocol.channel.RoleType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record EventResponse(
        Long id,
        UUID eventId,
        Long channelId,
        long sequence,
        EventType type,
        String senderId,
        RoleType senderRole,
        Map<String, Object> payload,
        Instant createdAt
) {
}
