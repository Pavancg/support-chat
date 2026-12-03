package com.example.supportchat.chat.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PingController {

    @GetMapping("/v1/ping")
    public Map<String, String> ping() {
        return Map.of("service", "chat-service", "status", "UP");
    }
}
