package com.example.supportchat.chat.protocol.channel;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AddMemberRequest(
        @NotBlank @Size(max = 100) String participantId,
        @NotNull RoleType role
) {
}
