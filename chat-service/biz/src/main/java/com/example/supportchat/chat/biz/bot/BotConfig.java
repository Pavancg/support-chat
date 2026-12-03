package com.example.supportchat.chat.biz.bot;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableConfigurationProperties(BotProperties.class)
public class BotConfig {

    /**
     * Bot replies run here, never on the request thread, so a slow bot cannot slow down or fail a customer's send.
     * Two threads are always available; the queue holds 100 waiting replies; beyond that, replies are rejected
     * (and logged) instead of piling up without limit.
     */
    @Bean
    ThreadPoolTaskExecutor botExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("bot-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        return executor;
    }
}
