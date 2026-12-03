package com.example.supportchat.assistant.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Stand-in for an AI front-door service. Later: calls an LLM and hands off to chat-service. */
@RestController
public class PingController {

    @GetMapping("/v1/ping")
    public Map<String, String> ping() {
        return Map.of("service", "assistant-service", "status", "UP");
    }
}
