package com.example.supportchat.chat.biz.rbac;

import com.example.supportchat.chat.biz.common.Caller;
import com.example.supportchat.chat.biz.error.DomainException;
import com.example.supportchat.chat.biz.error.ErrorCode;
import com.example.supportchat.chat.data.channel.ChannelMemberEntity;
import com.example.supportchat.chat.data.repository.ChannelMemberRepository;
import com.example.supportchat.chat.protocol.channel.MemberStatus;
import com.example.supportchat.chat.protocol.channel.RoleType;
import java.util.Arrays;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * All channel permission rules in one place.
 *
 * | Action                  | Allowed for                                          |
 * |-------------------------|------------------------------------------------------|
 * | Create / list channels  | SERVICE                                              |
 * | Add or remove members   | SERVICE, or an ADMIN member                          |
 * | Leave                   | the member themselves, or SERVICE                    |
 * | Send a message          | CUSTOMER, AGENT, ADMIN, ASSISTANT members           |
 * | Read history / members  | any active member (incl. OBSERVER), or SERVICE       |
 * | End a channel           | SERVICE, or an ADMIN / AGENT / CUSTOMER member      |
 *
 * Members who have LEFT lose all access. Failures are 403 (INVALID_PERMISSION or NOT_A_MEMBER).
 */
@Component
@RequiredArgsConstructor
public class ChannelPermissions {

    private final ChannelMemberRepository members;

    public void requireService(Caller caller, String action) {
        if (!caller.isService()) {
            throw forbidden(caller, action);
        }
    }

    public void requireCanManageMembers(Caller caller, Long channelId) {
        if (caller.isService()) {
            return;
        }
        requireMemberWithRole(caller, channelId, "manage members", RoleType.ADMIN);
    }

    public void requireCanLeave(Caller caller, String participantId) {
        if (caller.isService() || caller.userId().equals(participantId)) {
            return;
        }
        throw forbidden(caller, "remove another member");
    }

    public void requireCanRead(Caller caller, Long channelId) {
        if (caller.isService()) {
            return;
        }
        activeMember(caller, channelId);
    }

    /**
     * Who may end a chat: a SERVICE, or an ADMIN, AGENT or CUSTOMER member (the customer's "End chat" button).
     * Returns the member who is ending it, or empty when the caller is a service.
     */
    public Optional<ChannelMemberEntity> requireCanEnd(Caller caller, Long channelId) {
        if (caller.isService()) {
            return Optional.empty();
        }
        ChannelMemberEntity member = activeMember(caller, channelId);
        RoleType role = RoleType.fromId(member.getRoleId());
        if (role != RoleType.ADMIN && role != RoleType.AGENT && role != RoleType.CUSTOMER) {
            throw forbidden(caller, "end the channel");
        }
        return Optional.of(member);
    }

    /** The caller must be an active member whose role may post. Returns that member (the sender). */
    public ChannelMemberEntity requireCanSend(Caller caller, Long channelId) {
        ChannelMemberEntity member = activeMember(caller, channelId);
        if (RoleType.fromId(member.getRoleId()) == RoleType.OBSERVER) {
            throw forbidden(caller, "send messages as an OBSERVER");
        }
        return member;
    }

    private ChannelMemberEntity activeMember(Caller caller, Long channelId) {
        return members.findByChannelIdAndParticipantId(channelId, caller.userId())
                .filter(m -> m.getStatus() == MemberStatus.JOINED)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_A_MEMBER,
                        "%s is not an active member of channel %d".formatted(caller.userId(), channelId)));
    }

    private void requireMemberWithRole(Caller caller, Long channelId, String action, RoleType... allowed) {
        RoleType role = RoleType.fromId(activeMember(caller, channelId).getRoleId());
        if (!Arrays.asList(allowed).contains(role)) {
            throw forbidden(caller, action);
        }
    }

    private static DomainException forbidden(Caller caller, String action) {
        return new DomainException(ErrorCode.INVALID_PERMISSION,
                "%s is not allowed to %s".formatted(caller.userId(), action));
    }
}
