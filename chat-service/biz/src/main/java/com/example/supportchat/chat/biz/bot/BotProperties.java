package com.example.supportchat.chat.biz.bot;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Which experiences have a bot: experienceId -> bot name (see BotProvider.name()).
 * Experiences that are not listed never get bot replies.
 */
@ConfigurationProperties(prefix = "chat.bots")
public record BotProperties(Map<String, String> experiences) {

    public BotProperties {
        experiences = experiences == null ? Map.of() : Map.copyOf(experiences);
    }
}
