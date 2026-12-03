package com.example.supportchat.chat.data.repository;

import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.protocol.channel.ChannelStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChannelRepository extends JpaRepository<ChannelEntity, Long> {

    List<ChannelEntity> findByExperienceIdAndStatusOrderByCreatedAtDesc(String experienceId, ChannelStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ChannelEntity c where c.id = :id")
    Optional<ChannelEntity> findByIdForUpdate(@Param("id")Long id);

    Optional<ChannelEntity> findByConversationId(UUID conversationId);

    boolean existsByConversationId(UUID conversationId);
}
