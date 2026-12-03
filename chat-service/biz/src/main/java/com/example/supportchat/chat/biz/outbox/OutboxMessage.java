package com.example.supportchat.chat.biz.outbox;

import com.example.supportchat.chat.protocol.event.EventResponse;
import java.util.UUID;

/** What consumers receive on the Kafka topic (as JSON). Key = channelId, so one channel's events stay in order. */
public record OutboxMessage(Long channelId, UUID conversationId, EventResponse event) {
}
