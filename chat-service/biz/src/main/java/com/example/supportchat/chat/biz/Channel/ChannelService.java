package com.example.supportchat.chat.biz.Channel;

import com.example.supportchat.chat.biz.common.Caller;
import com.example.supportchat.chat.biz.common.LogContext;
import com.example.supportchat.chat.biz.error.DomainException;
import com.example.supportchat.chat.biz.error.ErrorCode;
import com.example.supportchat.chat.biz.event.ChannelEventRecorder;
import com.example.supportchat.chat.biz.rbac.ChannelPermissions;
import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.channel.ChannelMemberEntity;
import com.example.supportchat.chat.data.repository.ChannelRepository;
import com.example.supportchat.chat.protocol.channel.AddMemberRequest;
import com.example.supportchat.chat.protocol.channel.ChannelResponse;
import com.example.supportchat.chat.protocol.channel.ChannelStatus;
import com.example.supportchat.chat.protocol.channel.CreateChannelRequest;
import com.example.supportchat.chat.protocol.channel.MemberStatus;
import com.example.supportchat.chat.protocol.channel.RoleType;
import com.example.supportchat.chat.protocol.event.EventType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChannelService {

    private final ChannelRepository channelRepository;
    private final MemberShipService memberShipService;
    private final Clock clock;
    private final ChannelEventRecorder recorder;
    private final ChannelPermissions permissions;

    @Transactional
    public ChannelResponse create(Caller caller, CreateChannelRequest request) {
        permissions.requireService(caller, "create channels");
        Instant now = Instant.now(clock);

        // The caller (e.g. the AI service) may supply the conversationId; otherwise chat-service generates one.
        UUID conversationId = request.conversationId() != null ? request.conversationId() : UUID.randomUUID();
        if (channelRepository.existsByConversationId(conversationId)) {
            throw conversationExists(conversationId);
        }

        ChannelEntity channel = new ChannelEntity();
        channel.setConversationId(conversationId);
        channel.setExperienceId(request.experienceId());
        channel.setStatus(ChannelStatus.ACTIVE);
        channel.setAttributes(request.attributes() == null ? new HashMap<>() : new HashMap<>(request.attributes()));
        channel.setCreatedBy(caller.userId());
        channel.setCreatedAt(now);
        channel.setUpdateAt(now);

        try {
            channel = channelRepository.saveAndFlush(channel);
        } catch (DataIntegrityViolationException race) {   // two creates with the same id at the same moment
            throw conversationExists(conversationId);
        }
        LogContext.channel(channel);
        log.info("channel created experience={} by={}", channel.getExperienceId(), caller.userId());

        if (request.initialMembers() != null) {
            for (AddMemberRequest member : request.initialMembers()) {
                memberShipService.addMember(caller, channel.getId(), member);
            }
        }
        return ChannelMapper.toResponse(channel);
    }

    @Transactional(readOnly = true)
    public ChannelResponse get(Caller caller, Long channelId) {
        ChannelEntity channel = require(channelId);
        permissions.requireCanRead(caller, channelId);
        LogContext.channel(channel);
        return ChannelMapper.toResponse(channel);
    }

    @Transactional(readOnly = true)
    public ChannelResponse getByConversation(Caller caller, UUID conversationId) {
        ChannelEntity channel = channelRepository.findByConversationId(conversationId)
                .orElseThrow(() -> new DomainException(ErrorCode.CHANNEL_NOT_FOUND,
                        "No channel for conversation %s".formatted(conversationId)));
        permissions.requireCanRead(caller, channel.getId());
        LogContext.channel(channel);
        return ChannelMapper.toResponse(channel);
    }

    @Transactional(readOnly = true)
    public List<ChannelResponse> findByExperience(Caller caller, String experienceId, ChannelStatus channelStatus){
        permissions.requireService(caller, "list channels");
        return channelRepository.findByExperienceIdAndStatusOrderByCreatedAtDesc(experienceId, channelStatus).stream()
                .map(ChannelMapper::toResponse)
                .toList();
    }

    /** Ends an active channel and records CHANNEL_ENDED. Locks the channel like every other event writer. */
    @Transactional
    public ChannelResponse end(Caller caller, Long channelId){
        ChannelEntity channel = channelRepository.findByIdForUpdate(channelId)
                .orElseThrow(() -> new DomainException(ErrorCode.CHANNEL_NOT_FOUND,
                        "Channel %d not found".formatted(channelId)));
        Optional<ChannelMemberEntity> endedBy = permissions.requireCanEnd(caller, channelId);
        if (channel.getStatus() != ChannelStatus.ACTIVE) {
            throw new DomainException(ErrorCode.CHANNEL_NOT_ACTIVE,
                    "Channel %d is %s".formatted(channelId, channel.getStatus()));
        }
        LogContext.channel(channel);
        Instant now = Instant.now(clock);

        // A service is not a channel member, so it has no channel role: its events are recorded as ADMIN.
        int roleId = endedBy.map(ChannelMemberEntity::getRoleId).orElse(RoleType.ADMIN.id());
        String roleName = endedBy.map(m -> RoleType.fromId(m.getRoleId()).name()).orElse(Caller.SERVICE);

        // The customer's "End chat" button: the customer leaves first, then the chat ends.
        if (endedBy.isPresent() && roleId == RoleType.CUSTOMER.id()) {
            ChannelMemberEntity customer = endedBy.get();
            customer.setStatus(MemberStatus.LEFT);
            customer.setLeftAt(now);
            recorder.record(channel, EventType.MEMBER_LEFT, customer.getParticipantId(), roleId,
                    Map.of("participantId", customer.getParticipantId(), "role", roleName), now);
        }

        channel.setStatus(ChannelStatus.ENDED);
        channel.setEndedAt(now);
        channel.setUpdateAt(now);
        recorder.record(channel, EventType.CHANNEL_ENDED, caller.userId(), roleId,
                Map.of("endedBy", caller.userId(), "endedByRole", roleName), now);
        log.info("channel ended by={} role={}", caller.userId(), roleName);
        return ChannelMapper.toResponse(channel);
    }

    private static DomainException conversationExists(UUID conversationId) {
        return new DomainException(ErrorCode.CONVERSATION_ALREADY_EXISTS,
                "Conversation %s already has a channel".formatted(conversationId));
    }

    private ChannelEntity require(Long channelId) {
        return channelRepository.findById(channelId).orElseThrow(()-> new DomainException(ErrorCode.CHANNEL_NOT_FOUND,"Channel %d not found".formatted(channelId)));
    }

    ChannelEntity requireActive(Long channelId){
        ChannelEntity channel = require(channelId);
        if(channel.getStatus() != ChannelStatus.ACTIVE){
            throw new DomainException(ErrorCode.CHANNEL_NOT_ACTIVE, "Channel %d is %s".formatted(channelId, channel.getStatus()));
        }
        return  channel;
    }

}
