package com.example.supportchat.chat.protocol.event;

import java.util.List;

public record EventPage(
        List<EventResponse> events,
        Long nextBefore,
        boolean hasMore
) {
}
