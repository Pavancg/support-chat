package com.example.supportchat.chat.biz.event;

import com.example.supportchat.chat.biz.broker.EventSaved;
import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.event.ChannelEventEntity;
import com.example.supportchat.chat.data.event.ChannelEventRepository;
import com.example.supportchat.chat.protocol.event.EventResponse;
import com.example.supportchat.chat.protocol.event.EventType;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Writes system events (member joined/left, channel ended): next sequence, save, publish after commit.
 * The caller MUST already hold the channel lock (findByIdForUpdate) in the current transaction,
 * otherwise two writers could pick the same sequence number.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChannelEventRecorder {

    private final ChannelEventRepository events;
    private final ApplicationEventPublisher applicationEvents;

    public EventResponse record(ChannelEntity channel, EventType type, String senderId, int senderRoleId,
                                Map<String, Object> payload, Instant at) {
        ChannelEventEntity e = new ChannelEventEntity();
        e.setEventId(UUID.randomUUID());
        e.setChannelId(channel.getId());
        e.setSequence(events.findMaxSequence(channel.getId()) + 1);
        e.setType(type);
        e.setSenderId(senderId);
        e.setSenderRoleId(senderRoleId);
        e.setPayload(payload);
        e.setCreatedAt(at);
        EventResponse response = EventMapper.toResponse(events.save(e));
        log.info("recorded {} sender={} sequence={}", type, senderId, response.sequence());
        applicationEvents.publishEvent(new EventSaved(channel.getId(), channel.getConversationId(), response));
        return response;
    }
}
