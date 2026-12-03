package com.example.supportchat.chat.protocol.event;

import jakarta.validation.constraints.NotNull;

import java.util.Map;
import java.util.UUID;

public record CreateEventRequest (
        @NotNull UUID eventId,
        @NotNull EventType type,
        @NotNull Map<String, Object> payload
        ){}
