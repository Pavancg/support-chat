package com.example.supportchat.chat.protocol.channel;

import java.time.Instant;

public record MemberResponse(
        Long id,
        Long channelId,
        String participantId,
        RoleType role,
        MemberStatus status,
        Instant joinedAt,
        Instant leftAt
) {
}
