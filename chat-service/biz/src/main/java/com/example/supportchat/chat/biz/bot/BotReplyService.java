package com.example.supportchat.chat.biz.bot;

import com.example.supportchat.chat.biz.event.ChannelEventRecorder;
import com.example.supportchat.chat.data.channel.ChannelEntity;
import com.example.supportchat.chat.data.repository.ChannelMemberRepository;
import com.example.supportchat.chat.data.repository.ChannelRepository;
import com.example.supportchat.chat.extension.BotProvider;
import com.example.supportchat.chat.protocol.channel.ChannelStatus;
import com.example.supportchat.chat.protocol.channel.MemberStatus;
import com.example.supportchat.chat.protocol.channel.RoleType;
import com.example.supportchat.chat.protocol.event.EventResponse;
import com.example.supportchat.chat.protocol.event.EventType;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The routing rule and the bot's write path.
 * Rule: the bot answers only in an ACTIVE channel of a bot experience while no agent is in the chat.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BotReplyService {

    public static final String BOT_SENDER_PREFIX = "bot:";

    private final ChannelRepository channels;
    private final ChannelMemberRepository members;
    private final ChannelEventRecorder recorder;
    private final BotProperties properties;
    private final List<BotProvider> providers;
    private final Clock clock;

    /** Quick check without a lock: which bot (if any) should answer in this channel right now? */
    @Transactional(readOnly = true)
    public Optional<BotProvider> botFor(Long channelId) {
        return channels.findById(channelId)
                .filter(channel -> channel.getStatus() == ChannelStatus.ACTIVE)
                .flatMap(channel -> provider(channel.getExperienceId()))
                .filter(bot -> !agentPresent(channelId));
    }

    /**
     * Saves the bot's reply as a MESSAGE from "bot:<name>" with the ASSISTANT role.
     * Takes the channel lock and checks the rule again, because an agent may have joined
     * (or the channel may have ended) while the bot was producing its answer.
     */
    @Transactional
    public Optional<EventResponse> saveReply(Long channelId, BotProvider bot, String text, UUID inReplyTo) {
        ChannelEntity channel = channels.findByIdForUpdate(channelId).orElse(null);
        if (channel == null || channel.getStatus() != ChannelStatus.ACTIVE) {
            log.info("bot reply dropped: channel is no longer active");
            return Optional.empty();
        }
        if (agentPresent(channelId)) {
            log.info("bot reply dropped: an agent joined meanwhile");
            return Optional.empty();
        }
        return Optional.of(recorder.record(channel, EventType.MESSAGE, BOT_SENDER_PREFIX + bot.name(),
                RoleType.ASSISTANT.id(), Map.of("text", text, "inReplyTo", inReplyTo.toString()),
                Instant.now(clock)));
    }

    private boolean agentPresent(Long channelId) {
        return members.existsByChannelIdAndRoleIdAndStatus(channelId, RoleType.AGENT.id(), MemberStatus.JOINED);
    }

    private Optional<BotProvider> provider(String experienceId) {
        String botName = properties.experiences().get(experienceId);
        if (botName == null) {
            return Optional.empty();
        }
        Optional<BotProvider> bot = providers.stream().filter(p -> p.name().equals(botName)).findFirst();
        if (bot.isEmpty()) {
            log.warn("experience {} is configured for bot '{}' but no such bot exists", experienceId, botName);
        }
        return bot;
    }
}
