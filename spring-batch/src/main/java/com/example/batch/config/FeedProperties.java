package com.example.batch.config;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Type-safe configuration bound from {@code lab.feed.*} (relaxed binding: {@code chunk-size},
 * {@code chunkSize} and {@code CHUNK_SIZE} env var all work).
 *
 * <p><b>LEARN:</b> records + {@code @ConfigurationProperties} = immutable constructor binding.
 *
 * @param inbox     where new files arrive
 * @param process   where a file lives while it is being processed
 * @param success   where fully processed files are archived
 * @param fail      where files of failed runs are parked
 * @param chunkSize items per transaction in the chunk step
 * @param skipLimit max skippable errors before the step fails
 */
@ConfigurationProperties(prefix = "lab.feed")
public record FeedProperties(
        Path inbox,
        Path process,
        Path success,
        Path fail,
        @DefaultValue("3") int chunkSize,
        @DefaultValue("10") int skipLimit) {
}
