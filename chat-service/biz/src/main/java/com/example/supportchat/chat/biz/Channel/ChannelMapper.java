package com.example.supportchat.chat.biz.Channel;

import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.channel.ChannelMemberEntity;
import com.example.supportchat.chat.protocol.channel.ChannelResponse;
import com.example.supportchat.chat.protocol.channel.MemberResponse;
import com.example.supportchat.chat.protocol.channel.RoleType;

import java.util.Map;

final class ChannelMapper {

    private ChannelMapper(){}


    static ChannelResponse toResponse(ChannelEntity e){
        return new ChannelResponse(
                e.getId(),
                e.getConversationId(),
                e.getExperienceId(),
                e.getStatus(),
                Map.copyOf(e.getAttributes()),
                e.getCreatedBy(),
                e.getCreatedAt(),
                e.getEndedAt()
        );

    }

    static MemberResponse toResponse(ChannelMemberEntity memberEntity){
        return new MemberResponse(
                memberEntity.getId(),
                memberEntity.getChannelId(),
                memberEntity.getParticipantId(),
                RoleType.fromId(memberEntity.getRoleId()),
                memberEntity.getStatus(),
                memberEntity.getJoinedAt(),
                memberEntity.getLeftAt()
        );
    }
}
