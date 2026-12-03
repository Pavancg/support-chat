package com.example.supportchat.chat.biz.broker.delivery;

import com.example.supportchat.chat.biz.broker.MessageBroker;
import org.springframework.boot.autoconfigure.elasticsearch.ElasticsearchProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(DeliveryProperties.class)
public class DeliveryConfig {



    @Bean
    MessageBroker messageBroker(DeliveryProperties props){
   var settings = ClientHttpRequestFactorySettings.DEFAULTS
           .withConnectTimeout(props.connectionTimeout())
           .withReadTimeout(props.readTimeout());

        RestClient client = RestClient.builder()
                .baseUrl(props.baseUrl())
                .requestFactory(ClientHttpRequestFactories.get(settings))
                .build();

        return new DeliveryMessageBroker(client);
    }
}
