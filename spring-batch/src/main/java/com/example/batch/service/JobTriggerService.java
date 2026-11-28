package com.example.batch.service;

import java.time.LocalDateTime;

import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Starts batch jobs on a background thread.
 *
 * <p><b>LEARN:</b>
 * <ul>
 *   <li>Spring Batch 6: {@link JobOperator#start(Job, JobParameters)} replaces {@code JobLauncher.run}.</li>
 *   <li><b>Job identity</b> = job name + <i>identifying</i> parameters. Same name + same parameters as a
 *       COMPLETED run => {@code JobInstanceAlreadyCompleteException}. We add a {@code runAt} timestamp
 *       so every launch is a new JobInstance.</li>
 *   <li>{@code @Async} only works when called from ANOTHER bean (it is a proxy feature).</li>
 * </ul>
 */
@Slf4j
@Service
public class JobTriggerService {

    private final JobOperator jobOperator;
    private final Job paymentLoadJob;
    private final Job outboxJob;

    public JobTriggerService(JobOperator jobOperator,
                             @Qualifier("paymentLoadJob") Job paymentLoadJob,
                             @Qualifier("outboxJob") Job outboxJob) {
        this.jobOperator = jobOperator;
        this.paymentLoadJob = paymentLoadJob;
        this.outboxJob = outboxJob;
    }

    @Async("batchTaskExecutor")
    public void launchPaymentLoad(String fileName) {
        run(paymentLoadJob, fileName);
    }

    @Async("batchTaskExecutor")
    public void launchOutbox() {
        run(outboxJob, "outbox");
    }

    private void run(Job job, String key) {
        JobParameters params = new JobParametersBuilder()
                .addString("fileName", key)                 // identifying (default)
                .addLocalDateTime("runAt", LocalDateTime.now())
                .toJobParameters();
        try {
            jobOperator.start(job, params);                 // blocks this async thread until the job ends
        } catch (Exception e) {                             // nobody awaits an @Async void: log here
            log.error("Could not run job {} for {}", job.getName(), key, e);
        }
    }
}
