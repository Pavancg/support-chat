package com.example.supportchat.chat.biz.Channel;

import com.example.supportchat.chat.biz.common.Caller;
import com.example.supportchat.chat.biz.common.LogContext;
import com.example.supportchat.chat.biz.error.DomainException;
import com.example.supportchat.chat.biz.error.ErrorCode;
import com.example.supportchat.chat.biz.event.ChannelEventRecorder;
import com.example.supportchat.chat.biz.rbac.ChannelPermissions;
import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.channel.ChannelMemberEntity;
import com.example.supportchat.chat.data.repository.ChannelMemberRepository;
import com.example.supportchat.chat.data.repository.ChannelRepository;
import com.example.supportchat.chat.protocol.channel.*;
import com.example.supportchat.chat.protocol.event.EventType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MemberShipService {

    private final ChannelMemberRepository memberRepository;
    private final ChannelRepository channelRepository;
    private final Clock clock;
    private final ChannelEventRecorder recorder;
    private final ChannelPermissions permissions;

    @Transactional
    public MemberResponse addMember(Caller caller, Long channelId, AddMemberRequest request) {
        // 1. Lock the channel row: joins and message sends on this channel now run one at a time
        ChannelEntity channel = channelRepository.findByIdForUpdate(channelId)
                .orElseThrow(() -> new DomainException(ErrorCode.CHANNEL_NOT_FOUND,
                        "Channel %d not found".formatted(channelId)));
        permissions.requireCanManageMembers(caller, channelId);

        if (channel.getStatus() != ChannelStatus.ACTIVE) {
            throw new DomainException(ErrorCode.CHANNEL_NOT_ACTIVE,
                    "Channel %d is %s".formatted(channelId, channel.getStatus()));
        }
        LogContext.channel(channel);
        Instant now = Instant.now(clock);

        Optional<ChannelMemberEntity> existing =
                memberRepository.findByChannelIdAndParticipantId(channelId, request.participantId());
        if (existing.isPresent()) {
            ChannelMemberEntity member = existing.get();
            if (member.getStatus() == MemberStatus.JOINED) {
                throw new DomainException(ErrorCode.MEMBER_ALREADY_EXISTS,
                        "Participant %s is already in channel %d".formatted(request.participantId(), channelId));
            }
            member.setRoleId(request.role().id());
            member.setStatus(MemberStatus.JOINED);
            member.setJoinedAt(now);
            member.setLeftAt(null);
            recordJoined(channel, member, now);
            return ChannelMapper.toResponse(member);
        }

        ChannelMemberEntity member = new ChannelMemberEntity();
        member.setChannelId(channelId);
        member.setParticipantId(request.participantId());
        member.setRoleId(request.role().id());
        member.setStatus(MemberStatus.JOINED);
        member.setJoinedAt(now);

        // 2. Only the member insert can mean "already exists"; keep the event save outside the try
        ChannelMemberEntity saved;
        try {
            saved = memberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException race) {
            throw new DomainException(ErrorCode.MEMBER_ALREADY_EXISTS,
                    "Participant %s is already in channel %d".formatted(request.participantId(), channelId));
        }
        recordJoined(channel, saved, now);
        return ChannelMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> list(Caller caller, Long channelId){
        if(!channelRepository.existsById(channelId)){
            throw new DomainException(ErrorCode.CHANNEL_NOT_FOUND, "Channel %d not found".formatted(channelId));
        }
        permissions.requireCanRead(caller, channelId);
        return memberRepository.findByChannelIdOrderByJoinedAtAsc(channelId).stream().map(ChannelMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public boolean hasActiveMember(Long channelId, RoleType role){
        return memberRepository.existsByChannelIdAndRoleIdAndStatus(channelId, role.id(), MemberStatus.JOINED);
    }


    /** A member leaves the channel. Idempotent: leaving twice returns the member without a new event. */
    @Transactional
    public MemberResponse leave(Caller caller, Long channelId, String participantId) {
        ChannelEntity channel = channelRepository.findByIdForUpdate(channelId)
                .orElseThrow(() -> new DomainException(ErrorCode.CHANNEL_NOT_FOUND,
                        "Channel %d not found".formatted(channelId)));
        permissions.requireCanLeave(caller, participantId);
        if (channel.getStatus() != ChannelStatus.ACTIVE) {
            throw new DomainException(ErrorCode.CHANNEL_NOT_ACTIVE,
                    "Channel %d is %s".formatted(channelId, channel.getStatus()));
        }
        LogContext.channel(channel);

        ChannelMemberEntity member = memberRepository.findByChannelIdAndParticipantId(channelId, participantId)
                .orElseThrow(() -> new DomainException(ErrorCode.MEMBER_NOT_FOUND,
                        "Participant %s is not in channel %d".formatted(participantId, channelId)));

        if (member.getStatus() == MemberStatus.LEFT) {
            return ChannelMapper.toResponse(member);
        }

        Instant now = Instant.now(clock);
        member.setStatus(MemberStatus.LEFT);
        member.setLeftAt(now);
        recorder.record(channel, EventType.MEMBER_LEFT, participantId, member.getRoleId(), rolePayload(member), now);
        return ChannelMapper.toResponse(member);
    }

    private void recordJoined(ChannelEntity channel, ChannelMemberEntity member, Instant now) {
        recorder.record(channel, EventType.MEMBER_JOINED, member.getParticipantId(), member.getRoleId(),
                rolePayload(member), now);
    }

    private static Map<String, Object> rolePayload(ChannelMemberEntity member) {
        return Map.of("participantId", member.getParticipantId(),
                "role", RoleType.fromId(member.getRoleId()).name());
    }
}
