package com.example.supportchat.chat.data.repository;

import com.example.supportchat.chat.data.channel.ChannelMemberEntity;
import com.example.supportchat.chat.protocol.channel.MemberStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChannelMemberRepository extends JpaRepository<ChannelMemberEntity, Long> {


    List<ChannelMemberEntity> findByChannelIdOrderByJoinedAtAsc(Long channelId);

    Optional<ChannelMemberEntity> findByChannelIdAndParticipantId(Long channelId,String participantId);

    boolean existsByChannelIdAndRoleIdAndStatus(Long channelId, int roleId, MemberStatus status);
}
