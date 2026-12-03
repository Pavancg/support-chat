package com.example.supportchat.chat.biz.broker.delivery;

import com.example.supportchat.chat.biz.broker.MessageBroker;
import com.example.supportchat.chat.protocol.event.EventResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.UUID;

@Slf4j
public class DeliveryMessageBroker implements MessageBroker {

    public static final String CONVERSATION_HEADER = "X-Conversation-Id";

    private final RestClient client;

    public DeliveryMessageBroker(RestClient client){
        this.client = client;
    }

    public record PublishRequest(Long channelId, UUID conversationId, EventResponse event){}

    @Override
    public void publish(Long channelId, UUID conversationId, EventResponse event) {
        client.post()
                .uri("/publish")
                .contentType(MediaType.APPLICATION_JSON)
                .header(CONVERSATION_HEADER, String.valueOf(conversationId))
                .body(new PublishRequest(channelId, conversationId, event))
                .retrieve()
                .toBodilessEntity();
        log.debug("published channel {} sequence {} type {}", channelId, event.sequence(), event.type());
    }
}
