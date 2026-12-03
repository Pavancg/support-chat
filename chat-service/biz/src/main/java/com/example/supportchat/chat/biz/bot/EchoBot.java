package com.example.supportchat.chat.biz.bot;

import com.example.supportchat.chat.extension.BotProvider;
import org.springframework.stereotype.Component;

/** The simplest possible bot: repeats the customer's message. A stand-in until an AI-backed bot replaces it. */
@Component
public class EchoBot implements BotProvider {

    public static final String NAME = "echo";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String reply(String message) {
        return "Echo: " + message;
    }
}
