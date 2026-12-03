package com.example.supportchat.delivery;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Stand-in for a managed real-time delivery layer. Later: holds client connections and fans messages out. */
@RestController
public class PingController {

    @GetMapping("/v1/ping")
    public Map<String, String> ping() {
        return Map.of("service", "delivery-service", "status", "UP");
    }
}
