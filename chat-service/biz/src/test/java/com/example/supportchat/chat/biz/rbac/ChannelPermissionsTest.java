package com.example.supportchat.chat.biz.rbac;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.example.supportchat.chat.biz.common.Caller;
import com.example.supportchat.chat.biz.error.DomainException;
import com.example.supportchat.chat.biz.error.ErrorCode;
import com.example.supportchat.chat.data.channel.ChannelMemberEntity;
import com.example.supportchat.chat.data.repository.ChannelMemberRepository;
import com.example.supportchat.chat.protocol.channel.MemberStatus;
import com.example.supportchat.chat.protocol.channel.RoleType;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ChannelPermissionsTest {

    private static final Caller SERVICE = new Caller("assistant-service", Set.of(Caller.SERVICE));

    @Mock
    ChannelMemberRepository members;

    ChannelPermissions permissions;

    @BeforeEach
    void setUp() {
        permissions = new ChannelPermissions(members);
    }

    @Test
    void onlyServicesMayCreateChannels() {
        assertThatCode(() -> permissions.requireService(SERVICE, "create channels")).doesNotThrowAnyException();
        assertDenied(() -> permissions.requireService(new Caller("cust-1"), "create channels"), ErrorCode.INVALID_PERMISSION);
    }

    @Test
    void nonMemberCannotRead() {
        when(members.findByChannelIdAndParticipantId(1L, "stranger")).thenReturn(Optional.empty());
        assertDenied(() -> permissions.requireCanRead(new Caller("stranger"), 1L), ErrorCode.NOT_A_MEMBER);
    }

    @Test
    void memberWhoLeftLosesReadAccess() {
        stubMember("agent-9", RoleType.AGENT, MemberStatus.LEFT);
        assertDenied(() -> permissions.requireCanRead(new Caller("agent-9"), 1L), ErrorCode.NOT_A_MEMBER);
    }

    @Test
    void observerCanReadButNotSend() {
        stubMember("qa-1", RoleType.OBSERVER, MemberStatus.JOINED);
        assertThatCode(() -> permissions.requireCanRead(new Caller("qa-1"), 1L)).doesNotThrowAnyException();
        assertDenied(() -> permissions.requireCanSend(new Caller("qa-1"), 1L), ErrorCode.INVALID_PERMISSION);
    }

    @Test
    void customerAndAgentCanEndButObserverCannot() {
        stubMember("cust-1", RoleType.CUSTOMER, MemberStatus.JOINED);
        stubMember("agent-9", RoleType.AGENT, MemberStatus.JOINED);
        stubMember("qa-1", RoleType.OBSERVER, MemberStatus.JOINED);
        assertThatCode(() -> permissions.requireCanEnd(new Caller("cust-1"), 1L)).doesNotThrowAnyException();
        assertThatCode(() -> permissions.requireCanEnd(new Caller("agent-9"), 1L)).doesNotThrowAnyException();
        assertDenied(() -> permissions.requireCanEnd(new Caller("qa-1"), 1L), ErrorCode.INVALID_PERMISSION);
    }

    @Test
    void onlyAdminsOrServicesManageMembers() {
        stubMember("agent-9", RoleType.AGENT, MemberStatus.JOINED);
        assertDenied(() -> permissions.requireCanManageMembers(new Caller("agent-9"), 1L), ErrorCode.INVALID_PERMISSION);
        assertThatCode(() -> permissions.requireCanManageMembers(SERVICE, 1L)).doesNotThrowAnyException();
    }

    @Test
    void membersMayOnlyRemoveThemselves() {
        assertThatCode(() -> permissions.requireCanLeave(new Caller("cust-1"), "cust-1")).doesNotThrowAnyException();
        assertDenied(() -> permissions.requireCanLeave(new Caller("cust-1"), "agent-9"), ErrorCode.INVALID_PERMISSION);
        assertThatCode(() -> permissions.requireCanLeave(SERVICE, "agent-9")).doesNotThrowAnyException();
    }

    private void stubMember(String participantId, RoleType role, MemberStatus status) {
        ChannelMemberEntity m = new ChannelMemberEntity();
        m.setChannelId(1L);
        m.setParticipantId(participantId);
        m.setRoleId(role.id());
        m.setStatus(status);
        when(members.findByChannelIdAndParticipantId(1L, participantId)).thenReturn(Optional.of(m));
    }

    private static void assertDenied(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(DomainException.class)
                .extracting(e -> ((DomainException) e).getCode())
                .isEqualTo(expected);
    }
}
