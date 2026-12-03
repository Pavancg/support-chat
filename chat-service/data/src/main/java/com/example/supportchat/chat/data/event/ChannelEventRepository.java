package com.example.supportchat.chat.data.event;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChannelEventRepository extends JpaRepository<ChannelEventEntity, Long> {

    Optional<ChannelEventEntity> findByChannelIdAndEventId(Long channelId, UUID eventId);

    @Query("select coalesce(max(e.sequence), 0) from ChannelEventEntity e where e.channelId = :channelId")
    long findMaxSequence(@Param("channelId") Long channelId);

    @Query("""
            select e from ChannelEventEntity e
            where e.channelId = :channelId
              and (:before is null or e.sequence < :before)
            order by e.sequence desc
            limit :limit
            """)
    List<ChannelEventEntity> findPageBefore(
            @Param("channelId") Long channelId,
            @Param("before") Long before,
            @Param("limit") int limit);
}