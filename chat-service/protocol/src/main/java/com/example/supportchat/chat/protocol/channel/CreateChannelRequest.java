package com.example.supportchat.chat.protocol.channel;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record CreateChannelRequest(
        @NotBlank @Size(max = 100) String experienceId,
        Map<String, Object> attributes,
        @Valid @Size(max = 20)List<AddMemberRequest> initialMembers,
        UUID conversationId   // optional: the caller may supply it, otherwise chat-service generates one
        ) {
}
