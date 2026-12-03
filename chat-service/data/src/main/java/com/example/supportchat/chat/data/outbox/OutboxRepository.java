package com.example.supportchat.chat.data.outbox;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<OutboxEntity, Long> {

    /**
     * The oldest unpublished rows, locked until the caller's transaction ends.
     * SKIP LOCKED: rows another chat-service instance is already publishing are skipped, not waited for,
     * so several instances can run the publisher without sending the same row twice at the same time.
     */
    @Query(value = """
            select * from event_outbox
            where published_at is null
            order by id
            limit :limit
            for update skip locked
            """, nativeQuery = true)
    List<OutboxEntity> lockNextBatch(@Param("limit") int limit);

    long countByPublishedAtIsNull();

    @Modifying
    @Query("delete from OutboxEntity o where o.publishedAt < :before")
    int deletePublishedBefore(@Param("before") Instant before);
}
