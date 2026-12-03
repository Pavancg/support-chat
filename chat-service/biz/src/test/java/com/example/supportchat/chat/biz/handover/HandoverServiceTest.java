package com.example.supportchat.chat.biz.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.supportchat.chat.biz.Channel.ChannelService;
import com.example.supportchat.chat.biz.common.Caller;
import com.example.supportchat.chat.biz.error.DomainException;
import com.example.supportchat.chat.biz.error.ErrorCode;
import com.example.supportchat.chat.biz.event.ChannelEventRecorder;
import com.example.supportchat.chat.biz.rbac.ChannelPermissions;
import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.repository.ChannelMemberRepository;
import com.example.supportchat.chat.data.repository.ChannelRepository;
import com.example.supportchat.chat.protocol.channel.ChannelResponse;
import com.example.supportchat.chat.protocol.channel.ChannelStatus;
import com.example.supportchat.chat.protocol.channel.CreateChannelRequest;
import com.example.supportchat.chat.protocol.channel.RoleType;
import com.example.supportchat.chat.protocol.event.EventType;
import com.example.supportchat.chat.protocol.handover.HandoverRequest;
import com.example.supportchat.chat.protocol.handover.HandoverResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class HandoverServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-11T08:00:00Z");
    private static final Caller ASSISTANT = new Caller("assistant-service", Set.of(Caller.SERVICE));
    private static final UUID CONV = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");

    @Mock
    ChannelRepository channelRepository;

    @Mock
    ChannelMemberRepository memberRepository;

    @Mock
    ChannelService channelService;

    @Mock
    ChannelEventRecorder recorder;

    HandoverService service;

    @BeforeEach
    void setUp() {
        service = new HandoverService(channelRepository, channelService, recorder,
                new ChannelPermissions(memberRepository), Clock.fixed(NOW, ZoneOffset.UTC),
                TransactionOperations.withoutTransaction());
    }

    @Test
    void onlyServicesMayHandOver() {
        assertThatThrownBy(() -> service.accept(new Caller("cust-1"), request()))
                .isInstanceOf(DomainException.class)
                .extracting(e -> ((DomainException) e).getCode())
                .isEqualTo(ErrorCode.INVALID_PERMISSION);
        verifyNoInteractions(channelService, recorder);
    }

    @Test
    void firstHandoverCreatesChannelWithCustomerAndRecordsEvent() {
        ChannelEntity channel = new ChannelEntity();
        when(channelRepository.findByConversationId(CONV)).thenReturn(Optional.empty());
        when(channelService.create(eq(ASSISTANT), any())).thenReturn(new ChannelResponse(
                7L, CONV, "store-support-chat", ChannelStatus.ACTIVE, Map.of(), "assistant-service", NOW, null));
        when(channelRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(channel));

        HandoverResponse response = service.accept(ASSISTANT, request());

        assertThat(response).isEqualTo(new HandoverResponse(CONV, 7L, HandoverResponse.COMPLETED, true));

        ArgumentCaptor<CreateChannelRequest> created = ArgumentCaptor.forClass(CreateChannelRequest.class);
        verify(channelService).create(eq(ASSISTANT), created.capture());
        assertThat(created.getValue().conversationId()).isEqualTo(CONV);
        assertThat(created.getValue().experienceId()).isEqualTo("store-support-chat");
        assertThat(created.getValue().initialMembers()).singleElement()
                .satisfies(m -> {
                    assertThat(m.participantId()).isEqualTo("cust-1");
                    assertThat(m.role()).isEqualTo(RoleType.CUSTOMER);
                });

        verify(recorder).record(eq(channel), eq(EventType.HANDOVER_REQUESTED), eq("assistant-service"),
                anyInt(), any(), eq(NOW));
    }

    @Test
    void repeatedHandoverReturnsTheSameChannelWithoutCreatingAnother() {
        ChannelEntity existing = org.mockito.Mockito.mock(ChannelEntity.class);
        when(existing.getId()).thenReturn(7L);
        when(channelRepository.findByConversationId(CONV)).thenReturn(Optional.of(existing));

        HandoverResponse response = service.accept(ASSISTANT, request());

        assertThat(response).isEqualTo(new HandoverResponse(CONV, 7L, HandoverResponse.COMPLETED, false));
        verifyNoInteractions(channelService, recorder);
    }

    @Test
    void lostRaceReturnsTheChannelTheOtherRequestCreated() {
        // Our lookup finds nothing, but by the time we insert, another request has created the channel.
        ChannelEntity winner = org.mockito.Mockito.mock(ChannelEntity.class);
        when(winner.getId()).thenReturn(7L);
        when(channelRepository.findByConversationId(CONV)).thenReturn(Optional.empty(), Optional.of(winner));
        when(channelService.create(eq(ASSISTANT), any())).thenThrow(
                new DomainException(ErrorCode.CONVERSATION_ALREADY_EXISTS, "already exists"));

        HandoverResponse response = service.accept(ASSISTANT, request());

        assertThat(response).isEqualTo(new HandoverResponse(CONV, 7L, HandoverResponse.COMPLETED, false));
        verifyNoInteractions(recorder);
    }

    @Test
    void otherErrorsAreNotSwallowed() {
        when(channelRepository.findByConversationId(CONV)).thenReturn(Optional.empty());
        when(channelService.create(eq(ASSISTANT), any())).thenThrow(
                new DomainException(ErrorCode.MEMBER_ALREADY_EXISTS, "boom"));

        assertThatThrownBy(() -> service.accept(ASSISTANT, request()))
                .isInstanceOf(DomainException.class)
                .extracting(e -> ((DomainException) e).getCode())
                .isEqualTo(ErrorCode.MEMBER_ALREADY_EXISTS);
    }

    private static HandoverRequest request() {
        return new HandoverRequest(CONV, "store-support-chat", "cust-1", "Customer asked for a support agent");
    }
}
