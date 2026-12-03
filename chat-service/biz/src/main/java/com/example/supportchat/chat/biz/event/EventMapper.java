package com.example.supportchat.chat.biz.event;

import com.example.supportchat.chat.data.channel.ChannelMemberEntity;
import com.example.supportchat.chat.data.event.ChannelEventEntity;
import com.example.supportchat.chat.protocol.channel.RoleType;
import com.example.supportchat.chat.protocol.event.CreateEventRequest;
import com.example.supportchat.chat.protocol.event.EventResponse;

import java.time.Instant;
import java.util.Map;

public final class EventMapper {

    private EventMapper() {
    }

   public static EventResponse toResponse(ChannelEventEntity e) {
        return new EventResponse(
                e.getId(),
                e.getEventId(),
                e.getChannelId(),
                e.getSequence(),
                e.getType(),
                e.getSenderId(),
                RoleType.fromId(e.getSenderRoleId()),
                Map.copyOf(e.getPayload()),
                e.getCreatedAt());
    }

    static EventResponse transientEvent(Long channelId, ChannelMemberEntity sender, CreateEventRequest request, Instant at) {
        return new EventResponse(
                null,
                request.eventId(),
                channelId,
                0L,
                request.type(),
                sender.getParticipantId(),
                RoleType.fromId(sender.getRoleId()),
                Map.copyOf(request.payload()),
                at);
    }
}
