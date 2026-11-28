package com.example.batch.config;

import java.util.concurrent.Executor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Thread pool used by {@code @Async("batchTaskExecutor")}.
 *
 * <p><b>LEARN:</b> a bounded pool + bounded queue protects the app from "100 jobs started at once".
 * Exceptions thrown inside an {@code @Async void} method do NOT reach the caller: log them there.
 */
@Configuration(proxyBeanMethods = false)
public class AsyncConfig {

    @Bean(name = "batchTaskExecutor")
    public Executor batchTaskExecutor() {
        ThreadPoolTaskExecutor ex = new ThreadPoolTaskExecutor();
        ex.setCorePoolSize(2);
        ex.setMaxPoolSize(4);
        ex.setQueueCapacity(10);
        ex.setThreadNamePrefix("batch-");
        ex.initialize();
        return ex;
    }
}
