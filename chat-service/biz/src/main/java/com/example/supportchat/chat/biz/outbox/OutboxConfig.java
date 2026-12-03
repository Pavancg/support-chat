package com.example.supportchat.chat.biz.outbox;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling   // runs OutboxPublisher
public class OutboxConfig {

    /**
     * Created on startup if it does not exist. 3 partitions: events of different channels can be consumed
     * in parallel, while each channel (the message key) always maps to one partition and stays in order.
     */
    @Bean
    @ConditionalOnProperty(name = "chat.outbox.enabled", havingValue = "true", matchIfMissing = true)
    NewTopic chatEventsTopic(@Value("${chat.outbox.topic:supportchat.chat-events}") String topic,
                             @Value("${chat.outbox.partitions:3}") int partitions) {
        return TopicBuilder.name(topic).partitions(partitions).replicas(1).build();
    }
}
