package com.example.supportchat.chat.biz.broker.delivery;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "chat.delivery")
public record DeliveryProperties(
        String baseUrl,
        Duration connectionTimeout,
        Duration readTimeout
) {

    public DeliveryProperties{
        if(connectionTimeout == null) connectionTimeout = Duration.ofSeconds(1);
        if(readTimeout == null) readTimeout = Duration.ofSeconds(2);
    }
}
