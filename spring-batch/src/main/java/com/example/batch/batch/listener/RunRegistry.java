package com.example.batch.batch.listener;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/** Remembers the latest JobExecution id per "run key" so the status endpoint can find it. */
@Component
public class RunRegistry {

    private final Map<String, Long> latest = new ConcurrentHashMap<>();

    public void register(String key, Long executionId) {
        latest.put(key, executionId);
    }

    public Optional<Long> find(String key) {
        return Optional.ofNullable(latest.get(key));
    }
}
