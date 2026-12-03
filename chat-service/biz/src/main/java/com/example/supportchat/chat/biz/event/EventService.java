package com.example.supportchat.chat.biz.event;

import static com.example.supportchat.chat.biz.error.ErrorCode.CHANNEL_NOT_ACTIVE;
import static com.example.supportchat.chat.biz.error.ErrorCode.CHANNEL_NOT_FOUND;
import static com.example.supportchat.chat.biz.error.ErrorCode.INVALID_EVENT;
import static com.example.supportchat.chat.biz.error.ErrorCode.NOT_A_MEMBER;

import com.example.supportchat.chat.biz.broker.EventSaved;
import com.example.supportchat.chat.biz.common.Caller;
import com.example.supportchat.chat.biz.common.LogContext;
import com.example.supportchat.chat.biz.error.DomainException;
import com.example.supportchat.chat.biz.rbac.ChannelPermissions;
import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.channel.ChannelMemberEntity;
import com.example.supportchat.chat.data.repository.ChannelMemberRepository;
import com.example.supportchat.chat.data.repository.ChannelRepository;

import com.example.supportchat.chat.data.event.ChannelEventEntity;
import com.example.supportchat.chat.data.event.ChannelEventRepository;
import com.example.supportchat.chat.protocol.channel.ChannelStatus;
import com.example.supportchat.chat.protocol.channel.MemberStatus;
import com.example.supportchat.chat.protocol.event.CreateEventRequest;
import com.example.supportchat.chat.protocol.event.EventPage;
import com.example.supportchat.chat.protocol.event.EventResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.example.supportchat.chat.protocol.event.EventType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ChannelRepository channels;
    private final ChannelMemberRepository members;
    private final ChannelEventRepository events;
    private final Clock clock;

    private final ApplicationEventPublisher applicationEvents;
    private final ChannelPermissions permissions;

    @Transactional
    public AppendResult append(Caller caller, Long channelId, CreateEventRequest request) {
        LogContext.event(request.eventId());

        // 1. Clients may only send user-sendable event types
        if (!request.type().isUserSendable()) {
            throw new DomainException(INVALID_EVENT, "Clients may not send " + request.type());
        }

        // 1b. A MESSAGE must carry non-blank text within the size limit
        if (request.type() == EventType.MESSAGE) {
            Object text = request.payload().get("text");
            if (!(text instanceof String s) || s.isBlank()) {
                throw new DomainException(INVALID_EVENT, "MESSAGE requires a non-blank payload.text");
            }
            if (s.length() > 4000) {
                throw new DomainException(INVALID_EVENT, "Message text exceeds 4000 characters");
            }
        }

        // 2. Idempotency: same (channelId, eventId) returns the stored result
        Optional<ChannelEventEntity> existing =
                events.findByChannelIdAndEventId(channelId, request.eventId());
        if (existing.isPresent()) {
            permissions.requireCanRead(caller, channelId);   // a replay must not leak a message to non-members
            return new AppendResult(EventMapper.toResponse(existing.get()), false);
        }

        // 3. Lock the channel row so concurrent sends are serialized (safe max+1 sequence)
        ChannelEntity channel = channels.findByIdForUpdate(channelId)
                .orElseThrow(() -> new DomainException(CHANNEL_NOT_FOUND,
                        "Channel %d not found".formatted(channelId)));
        if (channel.getStatus() != ChannelStatus.ACTIVE) {
            throw new DomainException(CHANNEL_NOT_ACTIVE,
                    "Channel %d is %s".formatted(channelId, channel.getStatus()));
        }
        LogContext.channel(channel);
        log.info("received {} from {}", request.type(), caller.userId());

        // 4. Sender must be an active member whose role may post (OBSERVER may not)
        ChannelMemberEntity sender = permissions.requireCanSend(caller, channelId);

        // 4b. Re-check after the lock and the permission check: a retry with the same eventId may have committed while we waited
        Optional<ChannelEventEntity> committedMeanwhile =
                events.findByChannelIdAndEventId(channelId, request.eventId());
        if (committedMeanwhile.isPresent()) {
            log.info("duplicate eventId resolved after lock, returning stored sequence={}",
                    committedMeanwhile.get().getSequence());
            return new AppendResult(EventMapper.toResponse(committedMeanwhile.get()), false);
        }


        // 5. Non-persistent events (for example typing) are returned without saving
        if (!request.type().isPersistent()) {
            EventResponse transientEvent = EventMapper.transientEvent(channelId, sender, request, Instant.now(clock));
            applicationEvents.publishEvent(new EventSaved(channelId, channel.getConversationId(), transientEvent));
            return new AppendResult(transientEvent, false);
        }

        // 6. Persist with the next sequence number
        ChannelEventEntity event = new ChannelEventEntity();
        event.setEventId(request.eventId());
        event.setChannelId(channelId);
        event.setSequence(events.findMaxSequence(channelId) + 1);
        event.setType(request.type());
        event.setSenderId(sender.getParticipantId());
        event.setSenderRoleId(sender.getRoleId());
        event.setPayload(request.payload());
        event.setCreatedAt(Instant.now(clock));
        EventResponse response = EventMapper.toResponse(events.save(event));
        log.info("saved sequence={}", response.sequence());
        applicationEvents.publishEvent(new EventSaved(channelId, channel.getConversationId(), response));
        return new AppendResult(response, true);
    }

    @Transactional(readOnly = true)
    public EventPage history(Caller caller, Long channelId, Long before, int limit) {
        if (!channels.existsById(channelId)) {
            throw new DomainException(CHANNEL_NOT_FOUND,
                    "Channel %d not found".formatted(channelId));
        }
        permissions.requireCanRead(caller, channelId);
        int size = Math.min(Math.max(limit, 1), MAX_PAGE_SIZE);
        // fetch one extra row to know whether another page exists
        List<ChannelEventEntity> rows = events.findPageBefore(channelId, before, size + 1);

        boolean hasMore = rows.size() > size;
        List<ChannelEventEntity> page = hasMore ? rows.subList(0, size) : rows;
        Long nextBefore = hasMore ? page.get(page.size() - 1).getSequence() : null;

        return new EventPage(
                page.stream().map(EventMapper::toResponse).toList(), nextBefore, hasMore);
    }

    public record AppendResult(EventResponse event, boolean created){}
}
