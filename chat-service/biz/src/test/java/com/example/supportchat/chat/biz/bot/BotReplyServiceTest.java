package com.example.supportchat.chat.biz.bot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.supportchat.chat.biz.event.ChannelEventRecorder;
import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.repository.ChannelMemberRepository;
import com.example.supportchat.chat.data.repository.ChannelRepository;
import com.example.supportchat.chat.protocol.channel.ChannelStatus;
import com.example.supportchat.chat.protocol.channel.MemberStatus;
import com.example.supportchat.chat.protocol.channel.RoleType;
import com.example.supportchat.chat.protocol.event.EventResponse;
import com.example.supportchat.chat.protocol.event.EventType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BotReplyServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-11T06:00:00Z");
    private static final UUID CUSTOMER_EVENT = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock
    ChannelRepository channels;

    @Mock
    ChannelMemberRepository members;

    @Mock
    ChannelEventRecorder recorder;

    EchoBot echo = new EchoBot();
    BotReplyService service;

    @BeforeEach
    void setUp() {
        service = new BotReplyService(channels, members, recorder,
                new BotProperties(Map.of("faq-chat", "echo")), List.of(echo),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void botAnswersInBotExperienceWithoutAgent() {
        when(channels.findById(1L)).thenReturn(Optional.of(channel("faq-chat", ChannelStatus.ACTIVE)));
        agentPresent(false);

        assertThat(service.botFor(1L)).containsSame(echo);
    }

    @Test
    void noBotOnceAnAgentIsInTheChat() {
        when(channels.findById(1L)).thenReturn(Optional.of(channel("faq-chat", ChannelStatus.ACTIVE)));
        agentPresent(true);

        assertThat(service.botFor(1L)).isEmpty();
    }

    @Test
    void noBotForExperienceWithoutOne() {
        when(channels.findById(1L)).thenReturn(Optional.of(channel("general-chat", ChannelStatus.ACTIVE)));

        assertThat(service.botFor(1L)).isEmpty();
    }

    @Test
    void noBotInEndedChannel() {
        when(channels.findById(1L)).thenReturn(Optional.of(channel("faq-chat", ChannelStatus.ENDED)));

        assertThat(service.botFor(1L)).isEmpty();
    }

    @Test
    void replyIsSavedAsAssistantMessage() {
        ChannelEntity channel = channel("faq-chat", ChannelStatus.ACTIVE);
        when(channels.findByIdForUpdate(1L)).thenReturn(Optional.of(channel));
        agentPresent(false);
        EventResponse saved = new EventResponse(10L, UUID.randomUUID(), 1L, 2L, EventType.MESSAGE,
                "bot:echo", RoleType.ASSISTANT, Map.of("text", "Echo: hi"), NOW);
        when(recorder.record(any(), any(), any(), anyInt(), any(), any())).thenReturn(saved);

        Optional<EventResponse> result = service.saveReply(1L, echo, "Echo: hi", CUSTOMER_EVENT);

        assertThat(result).contains(saved);
        verify(recorder).record(eq(channel), eq(EventType.MESSAGE), eq("bot:echo"),
                eq(RoleType.ASSISTANT.id()),
                eq(Map.of("text", "Echo: hi", "inReplyTo", CUSTOMER_EVENT.toString())), eq(NOW));
    }

    @Test
    void replyIsDroppedWhenAgentJoinedMeanwhile() {
        when(channels.findByIdForUpdate(1L)).thenReturn(Optional.of(channel("faq-chat", ChannelStatus.ACTIVE)));
        agentPresent(true);

        assertThat(service.saveReply(1L, echo, "Echo: hi", CUSTOMER_EVENT)).isEmpty();
        verifyNoInteractions(recorder);
    }

    private void agentPresent(boolean present) {
        when(members.existsByChannelIdAndRoleIdAndStatus(1L, RoleType.AGENT.id(), MemberStatus.JOINED))
                .thenReturn(present);
    }

    private static ChannelEntity channel(String experienceId, ChannelStatus status) {
        ChannelEntity channel = new ChannelEntity();
        channel.setExperienceId(experienceId);
        channel.setStatus(status);
        return channel;
    }
}
