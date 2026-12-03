package com.example.supportchat.chat.biz.broker;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class PublishConfig {

    /**
     * Live-delivery calls run here, never on the request thread.
     * Why: an after-commit listener still holds the request's database connection. Doing an HTTP call there
     * kept each connection busy for longer and the pool of 10 ran out under load (measured in the stress test).
     *
     * Eight threads are always available. Up to 2,000 publishes may wait in the queue; only when the queue
     * is full do extra threads start (up to 16). Beyond that, publishes are rejected and counted instead of
     * piling up without limit. The event itself is already saved, so clients still get it from history.
     */
    @Bean
    ThreadPoolTaskExecutor publishExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("publish-");
        executor.setCorePoolSize(8);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(2000);
        // On shutdown, give queued publishes a few seconds to go out before the application stops.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        return executor;
    }
}
