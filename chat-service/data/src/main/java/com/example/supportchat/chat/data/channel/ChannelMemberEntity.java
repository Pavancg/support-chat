package com.example.supportchat.chat.data.channel;


import com.example.supportchat.chat.protocol.channel.MemberStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;


@Entity
@Table(name = "channel_member",
 uniqueConstraints = @UniqueConstraint(name = "uk_channel_member", columnNames = {"channel_id", "participant_id"}))

@Getter
@Setter
public class ChannelMemberEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Setter(AccessLevel.NONE)
    private Long id;

    @Column(name = "channel_id", nullable = false)
    private Long channelId;

    @Column(name = "participant_id", nullable = false, length = 100)
    private String participantId;

    @Column(name = "role_id", nullable = false)
    private int roleId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberStatus status;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "left_at")
    private Instant leftAt;

    @Version
    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private long version;
}
