package com.example.batch.batch.config;

import java.nio.file.Files;

import com.example.batch.config.FeedProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the inbox/process/success/fail folders at startup.
 *
 * <p><b>LEARN:</b> an {@link ApplicationRunner} runs once, after the context is fully started -
 * the right place for start-up chores (not {@code @PostConstruct}, which runs too early).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FolderInitializer implements ApplicationRunner {

    private final FeedProperties props;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        for (var dir : new java.nio.file.Path[] {props.inbox(), props.process(), props.success(), props.fail()}) {
            Files.createDirectories(dir);
        }
        log.info("Feed folders ready under {}", props.inbox().toAbsolutePath().getParent());
    }
}
