package com.example.supportchat.chat.data.event;

import com.example.supportchat.chat.protocol.event.EventType;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "channel_event",
uniqueConstraints = {
        @UniqueConstraint(name = "uk_channel_event_id", columnNames = {"channel_id", "event_id"}),
        @UniqueConstraint(name = "uk_channel_event_seq", columnNames = {"channel_id","sequence"})
})
@Getter
@Setter
public class ChannelEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Setter(AccessLevel.NONE)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "channel_id", nullable = false)
    private long channelId;

    @Column(nullable = false)
    private long sequence;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EventType type;

    @Column(name = "sender_id", nullable = false, length = 100)
    private String senderId;

    @Column(name = "sender_role_id", nullable = false)
    private int senderRoleId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payload;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
