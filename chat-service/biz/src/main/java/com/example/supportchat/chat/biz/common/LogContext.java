package com.example.supportchat.chat.biz.common;

import com.example.supportchat.chat.data.channel.ChannelEntity;
import java.util.UUID;
import org.slf4j.MDC;

/** Puts correlation ids into the logging context (MDC) so every log line carries them. */
public final class LogContext {

    public static final String CONVERSATION_ID = "conversationId";
    public static final String CHANNEL_ID = "channelId";
    public static final String EVENT_ID = "eventId";

    private LogContext() {
    }

    public static void channel(ChannelEntity channel) {
        MDC.put(CHANNEL_ID, String.valueOf(channel.getId()));
        MDC.put(CONVERSATION_ID, String.valueOf(channel.getConversationId()));
    }

    public static void event(UUID eventId) {
        MDC.put(EVENT_ID, String.valueOf(eventId));
    }
}
