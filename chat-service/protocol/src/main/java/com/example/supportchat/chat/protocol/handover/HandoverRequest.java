package com.example.supportchat.chat.protocol.handover;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Sent by the AI service when a conversation should continue with a human agent. */
public record HandoverRequest(
        @NotNull UUID conversationId,
        @NotBlank @Size(max = 100) String experienceId,
        @NotBlank @Size(max = 100) String customerId,
        @Size(max = 500) String reason      // optional: why the bot is handing over
) {
}
