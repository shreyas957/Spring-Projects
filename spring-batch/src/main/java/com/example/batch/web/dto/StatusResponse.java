package com.example.batch.web.dto;

import java.util.List;

/** Snapshot of a JobExecution and its steps. */
public record StatusResponse(String jobName, Long executionId, String status, String exitCode,
                             List<StepInfo> steps) {

    public record StepInfo(String name, String status, long read, long filtered, long written, long skipped) {
    }
}
