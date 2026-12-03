package com.musictransfer.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Configures background execution for matching and playlist transfer orchestration.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "transferTaskExecutor")
    public TaskExecutor transferTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(6);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("transfer-worker-");
        executor.initialize();
        return executor;
    }
}
