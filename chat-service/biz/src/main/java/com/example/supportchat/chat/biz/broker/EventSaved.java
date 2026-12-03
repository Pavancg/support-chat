package com.example.supportchat.chat.biz.broker;

import com.example.supportchat.chat.protocol.event.EventResponse;

import java.util.UUID;

public record EventSaved(Long channelId, UUID conversationId, EventResponse event) {
}
