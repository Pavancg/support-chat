package com.example.supportchat.assistant.chatservice;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Calls chat-service's handover API as the SERVICE "assistant-service". */
@Component
public class ChatServiceClient {

    public record HandoverResult(UUID conversationId, Long channelId, String status, boolean created) {
    }

    private final RestClient client;
    private final ServiceTokenFactory tokens;

    public ChatServiceClient(@Value("${chat-service.base-url}") String baseUrl,
                        @Value("${chat-service.connect-timeout:2s}") Duration connectTimeout,
                        @Value("${chat-service.read-timeout:5s}") Duration readTimeout,
                        ServiceTokenFactory tokens) {
        // Without timeouts a hung chat-service would hold this request (and the customer) for a very long time.
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(connectTimeout);
        requests.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(requests).build();
        this.tokens = tokens;
    }

    public HandoverResult handover(UUID conversationId, String experienceId, String customerId, String reason) {
        Map<String, Object> body = new HashMap<>();
        body.put("conversationId", conversationId);
        body.put("experienceId", experienceId);
        body.put("customerId", customerId);
        if (reason != null && !reason.isBlank()) {
            body.put("reason", reason);
        }
        return client.post()
                .uri("/v1/handovers")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.create())
                .header("X-Conversation-Id", conversationId.toString())
                .body(body)
                .retrieve()
                .body(HandoverResult.class);
    }
}
