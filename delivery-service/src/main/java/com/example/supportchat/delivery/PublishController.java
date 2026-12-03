package com.example.supportchat.delivery;


import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@RestController
public class PublishController {

    private static final Logger log = LoggerFactory.getLogger(PublishController.class);

    private final SimpMessagingTemplate messaging;


    public PublishController(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    public record PublishRequest(@NotNull Long channelId,
                                 UUID conversationId,
                                 @NotNull Map<String, Object> event){
    }


    @PostMapping("/publish")
    public void publish(@Valid @RequestBody PublishRequest request){
        String destination = "/topic/channel." + request.channelId();
        Map<String, Object> out = new HashMap<>(request.event());
        out.put("conversationId", request.conversationId());   // UIs receive the id too
        messaging.convertAndSend(destination, out);
        log.info("fan-out conv={} {} -> {}", request.conversationId(), request.event().get("type"), destination);
    }
}
