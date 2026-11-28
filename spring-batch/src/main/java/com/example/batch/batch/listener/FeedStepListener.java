package com.example.batch.batch.listener;

import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.listener.StepExecutionListener;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.stereotype.Component;

/**
 * Step-level listener.
 *
 * <p><b>LEARN - BatchStatus vs ExitStatus:</b> {@code BatchStatus} is an enum owned by the framework
 * (COMPLETED, FAILED, STOPPED ...). {@code ExitStatus} is a free-form string you may customise in
 * {@code afterStep}; job flows branch on it ({@code .on("COMPLETED WITH SKIPS")}).
 */
@Slf4j
@Component
public class FeedStepListener implements StepExecutionListener {

    public static final String COMPLETED_WITH_SKIPS = "COMPLETED WITH SKIPS";

    @Override
    public void beforeStep(StepExecution stepExecution) {
        log.info("STEP START {}", stepExecution.getStepName());
    }

    @Override
    public ExitStatus afterStep(StepExecution se) {
        log.info("STEP END   {} read={} filtered={} written={} skipped={} commits={} rollbacks={}",
                se.getStepName(), se.getReadCount(), se.getFilterCount(), se.getWriteCount(),
                se.getSkipCount(), se.getCommitCount(), se.getRollbackCount());
        if (ExitStatus.COMPLETED.getExitCode().equals(se.getExitStatus().getExitCode()) && se.getSkipCount() > 0) {
            return new ExitStatus(COMPLETED_WITH_SKIPS);
        }
        return se.getExitStatus(); // keep unchanged
    }
}
