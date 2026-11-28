package com.example.batch.batch.listener;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.stereotype.Component;

/**
 * Job-level listener: runs once before the first step and once after the last.
 *
 * <p><b>LEARN:</b> {@code afterJob} runs even when the job FAILED - ideal for notifications and
 * cleanup. Here {@code beforeJob} also records the execution id for the status API.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FeedJobListener implements JobExecutionListener {

    private final RunRegistry registry;

    @Override
    public void beforeJob(JobExecution jobExecution) {
        String key = jobExecution.getJobParameters().getString("fileName");
        if (key != null) {
            registry.register(key, jobExecution.getId());
        }
        log.info("JOB START id={} params={}", jobExecution.getId(), jobExecution.getJobParameters());
    }

    @Override
    public void afterJob(JobExecution jobExecution) {
        log.info("JOB END   id={} status={} exit={}", jobExecution.getId(),
                jobExecution.getStatus(), jobExecution.getExitStatus().getExitCode());
    }
}
