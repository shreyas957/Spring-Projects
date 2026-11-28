package com.example.batch;

import com.example.batch.config.FeedProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Entry point of the Spring Batch learning lab.
 *
 * <p><b>LEARN:</b>
 * <ul>
 *   <li>{@code @SpringBootApplication} = {@code @Configuration} + {@code @EnableAutoConfiguration}
 *       + {@code @ComponentScan} (scans this package and below).</li>
 *   <li>{@code @ConfigurationPropertiesScan} registers {@code @ConfigurationProperties} classes
 *       such as {@link FeedProperties}.</li>
 *   <li>{@code @EnableAsync} lets {@code @Async} methods run on a thread pool
 *       (used to launch batch jobs without blocking the HTTP thread).</li>
 * </ul>
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableAsync
public class BatchLabApplication {

    public static void main(String[] args) {
        SpringApplication.run(BatchLabApplication.class, args);
    }
}
