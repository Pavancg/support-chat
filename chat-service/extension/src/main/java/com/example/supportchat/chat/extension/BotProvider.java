package com.example.supportchat.chat.extension;

/**
 * Plug-in point for bots. Later steps add implementations
 * (echo bot first, an AI-backed bot after that).
 */
public interface BotProvider {

    /** Unique name of this bot. */
    String name();

    /** Produce a reply to a customer message. */
    String reply(String message);
}
