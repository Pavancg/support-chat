package com.example.supportchat.chat.biz.Channel;

import com.example.supportchat.chat.biz.common.Caller;
import com.example.supportchat.chat.biz.error.DomainException;
import com.example.supportchat.chat.biz.error.ErrorCode;
import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.channel.ChannelMemberEntity;
import com.example.supportchat.chat.biz.event.ChannelEventRecorder;
import com.example.supportchat.chat.biz.rbac.ChannelPermissions;
import com.example.supportchat.chat.data.repository.ChannelMemberRepository;
import com.example.supportchat.chat.data.repository.ChannelRepository;
import com.example.supportchat.chat.protocol.channel.AddMemberRequest;
import com.example.supportchat.chat.protocol.channel.ChannelStatus;
import com.example.supportchat.chat.protocol.channel.MemberStatus;
import com.example.supportchat.chat.protocol.channel.RoleType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.example.supportchat.chat.protocol.event.EventType;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberShipServiceTest {


    private static final Instant now = Instant.parse("2026-10-27T10:00:00Z");
    private static final Caller SERVICE = new Caller("assistant-service", Set.of(Caller.SERVICE));

    @Mock
    ChannelRepository channelRepository;

    @Mock
    ChannelMemberRepository channelMemberRepository;

    @Mock
    ChannelEventRecorder recorder;

    MemberShipService service;

    @BeforeEach
    void setUp(){
        service = new MemberShipService(channelMemberRepository, channelRepository, Clock.fixed(now, ZoneOffset.UTC), recorder,
                new ChannelPermissions(channelMemberRepository));
    }

    @Test
    void rejectsJoinOnEndedChannel(){
        when(channelRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(channel(ChannelStatus.ENDED)));

        assertThatThrownBy(() ->service.addMember(SERVICE, 1L, new AddMemberRequest("agent-1", RoleType.AGENT)))
                .isInstanceOf(DomainException.class)
                .extracting(e -> ((DomainException) e).getCode())
                .isEqualTo(ErrorCode.CHANNEL_NOT_ACTIVE);

        verify(channelMemberRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsDuplicateJoinedMember(){
        when(channelRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(channel(ChannelStatus.ACTIVE)));

        when(channelMemberRepository.findByChannelIdAndParticipantId(1L, "agent-1"))
                .thenReturn(Optional.of(member((MemberStatus.JOINED))));

        assertThatThrownBy(() ->service.addMember(SERVICE, 1L, new AddMemberRequest("agent-1", RoleType.AGENT)))
                .isInstanceOf(DomainException.class)
                .extracting(e -> ((DomainException) e).getCode())
                .isEqualTo(ErrorCode.MEMBER_ALREADY_EXISTS);

    }

    @Test
    void rejoinReusesTheRow(){
        when(channelRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(channel(ChannelStatus.ACTIVE)));

        ChannelMemberEntity left = member(MemberStatus.LEFT);
        left.setLeftAt(Instant.now().minusSeconds(60));


        when(channelMemberRepository.findByChannelIdAndParticipantId(1L, "agent-1"))
                .thenReturn(Optional.of(left));
        var response = service.addMember(SERVICE, 1L, new AddMemberRequest("agent-1", RoleType.OBSERVER));

        assertThat(response.status()).isEqualTo(MemberStatus.JOINED);
        assertThat(response.role()).isEqualTo(RoleType.OBSERVER);
        assertThat(response.joinedAt()).isEqualTo(now);
        assertThat(response.leftAt()).isNull();

        verify(channelMemberRepository, never()).saveAndFlush(any());

    }

    @Test
    void leaveMarksMemberLeftAndRecordsEvent(){
        when(channelRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(channel(ChannelStatus.ACTIVE)));
        when(channelMemberRepository.findByChannelIdAndParticipantId(1L, "agent-1"))
                .thenReturn(Optional.of(member(MemberStatus.JOINED)));

        var response = service.leave(SERVICE, 1L, "agent-1");

        assertThat(response.status()).isEqualTo(MemberStatus.LEFT);
        assertThat(response.leftAt()).isEqualTo(now);
        verify(recorder).record(any(), eq(EventType.MEMBER_LEFT), eq("agent-1"), anyInt(), any(), eq(now));
    }

    @Test
    void leavingTwiceRecordsNoSecondEvent(){
        when(channelRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(channel(ChannelStatus.ACTIVE)));
        when(channelMemberRepository.findByChannelIdAndParticipantId(1L, "agent-1"))
                .thenReturn(Optional.of(member(MemberStatus.LEFT)));

        var response = service.leave(SERVICE, 1L, "agent-1");

        assertThat(response.status()).isEqualTo(MemberStatus.LEFT);
        verifyNoInteractions(recorder);
    }

    private static ChannelEntity channel(ChannelStatus status){
        ChannelEntity entity = new ChannelEntity();
        entity.setStatus(status);
        return entity;
    }

    private static ChannelMemberEntity member(MemberStatus status){
        ChannelMemberEntity m = new ChannelMemberEntity();
        m.setChannelId(1L);
        m.setParticipantId("agent-1");
        m.setRoleId(RoleType.AGENT.id());
        m.setStatus(status);
        m.setJoinedAt(Instant.now().minusSeconds(600));
        return m;
    }
}