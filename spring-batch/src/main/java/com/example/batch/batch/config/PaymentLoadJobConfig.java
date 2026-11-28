package com.example.batch.batch.config;

import java.time.format.DateTimeParseException;
import java.util.Set;


import com.example.batch.batch.listener.FeedJobListener;
import com.example.batch.batch.listener.FeedSkipListener;
import com.example.batch.batch.listener.FeedStepListener;
import com.example.batch.batch.processor.PaymentProcessor;
import com.example.batch.batch.tasklet.FileMoveTasklet;
import com.example.batch.config.FeedProperties;
import com.example.batch.domain.Payment;
import com.example.batch.domain.PaymentCsvRow;
import com.example.batch.exception.PaymentValidationException;
import com.example.batch.exception.UnknownCustomerException;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.infrastructure.item.database.JpaItemWriter;
import org.springframework.batch.infrastructure.item.database.builder.JpaItemWriterBuilder;
import org.springframework.batch.infrastructure.item.file.FlatFileItemReader;
import org.springframework.batch.infrastructure.item.file.FlatFileParseException;
import org.springframework.batch.infrastructure.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * JOB 1 - {@code paymentLoadJob}: file -> validate/enrich -> database.
 *
 * <pre>
 *  stageFileStep (inbox -> process)
 *        |
 *  loadPaymentsStep (chunk: read CSV, process, write JPA)
 *        |-- FAILED -----------> failFileStep (process -> fail)  -> job FAILED
 *        |-- anything else ----> successFileStep (process -> success) -> job COMPLETED
 * </pre>
 *
 * <p><b>LEARN:</b> beans marked {@code @StepScope} are created when the step starts, which lets them read
 * {@code #{jobParameters['fileName']}} ("late binding"). They are proxies, so always declare the
 * most specific return type (e.g. {@code FlatFileItemReader}, not {@code ItemReader}) so Spring Batch can
 * still detect the {@code ItemStream} and save restart state.
 */
@Configuration(proxyBeanMethods = false)
public class PaymentLoadJobConfig {

    // ---------------------------------------------------------------- READER / WRITER

    /** Delimited CSV reader. Late-bound: the file name comes from the JobParameters. */
    @Bean
    @StepScope
    public FlatFileItemReader<PaymentCsvRow> paymentReader(
            FeedProperties props,
            @Value("#{jobParameters['fileName']}") String fileName) {
        return new FlatFileItemReaderBuilder<PaymentCsvRow>()
                .name("paymentReader")                       // REQUIRED for restart state keys
                .resource(new FileSystemResource(props.process().resolve(fileName)))
                .linesToSkip(1)                              // header line
                .delimited().delimiter(",")
                .names("paymentRef", "customerId", "amount", "currency", "valueDate")
                .targetType(PaymentCsvRow.class)             // BeanWrapperFieldSetMapper under the hood
                .strict(true)                                // missing file => step fails
                .build();
    }

    /** {@code usePersist(true)}: INSERT instead of merge (no SELECT per row). */
    @Bean
    public JpaItemWriter<Payment> paymentWriter(EntityManagerFactory entityManagerFactory) {
        return new JpaItemWriterBuilder<Payment>()
                .entityManagerFactory(entityManagerFactory)
                .usePersist(true)
                .build();
    }

    // ---------------------------------------------------------------- TASKLETS (file handling)

    @Bean
    @StepScope
    public Tasklet stageFileTasklet(FeedProperties p, @Value("#{jobParameters['fileName']}") String f) {
        return new FileMoveTasklet(p.inbox(), p.process(), f);
    }

    @Bean
    @StepScope
    public Tasklet successFileTasklet(FeedProperties p, @Value("#{jobParameters['fileName']}") String f) {
        return new FileMoveTasklet(p.process(), p.success(), f);
    }

    @Bean
    @StepScope
    public Tasklet failFileTasklet(FeedProperties p, @Value("#{jobParameters['fileName']}") String f) {
        return new FileMoveTasklet(p.process(), p.fail(), f);
    }

    // ---------------------------------------------------------------- STEPS

    @Bean
    public Step stageFileStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                              @Qualifier("stageFileTasklet") Tasklet stageFileTasklet) {
        return new StepBuilder("stageFileStep", jobRepository).tasklet(stageFileTasklet, transactionManager).build();
    }

    @Bean
    public Step successFileStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                                @Qualifier("successFileTasklet") Tasklet successFileTasklet) {
        return new StepBuilder("successFileStep", jobRepository).tasklet(successFileTasklet, transactionManager).build();
    }

    @Bean
    public Step failFileStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                             @Qualifier("failFileTasklet") Tasklet failFileTasklet) {
        return new StepBuilder("failFileStep", jobRepository).tasklet(failFileTasklet, transactionManager).build();
    }

    /**
     * The chunk-oriented heart of the job.
     *
     * <p><b>LEARN:</b> per chunk of N items: read N (one by one) -> process N (one by one) -> write N
     * (once) -> COMMIT. A failure rolls back only the current chunk; earlier chunks stay committed.
     *
     * <p>Fault tolerance: the listed exceptions are skipped (up to {@code skipLimit}); transient DB errors
     * are retried 3 times before the step gives up.
     */
    @Bean
    public Step loadPaymentsStep(JobRepository jobRepository,
                                 PlatformTransactionManager transactionManager,
                                 FeedProperties props,
                                 FlatFileItemReader<PaymentCsvRow> paymentReader,
                                 PaymentProcessor paymentProcessor,
                                 JpaItemWriter<Payment> paymentWriter,
                                 FeedStepListener stepListener,
                                 FeedSkipListener skipListener) {
        RetryPolicy retryPolicy = RetryPolicy.builder()
                .maxRetries(3)
                .includes(Set.of(TransientDataAccessException.class))
                .build();

        return new StepBuilder("loadPaymentsStep", jobRepository)
                .<PaymentCsvRow, Payment>chunk(props.chunkSize()).transactionManager(transactionManager)
                .reader(paymentReader)
                .processor(paymentProcessor)
                .writer(paymentWriter)
                .faultTolerant()
                .skip(FlatFileParseException.class)        // malformed line (bad number ...)
                .skip(PaymentValidationException.class)    // bean validation failed
                .skip(UnknownCustomerException.class)      // lookup failed
                .skip(DateTimeParseException.class)        // bad date format
                .skipLimit(props.skipLimit())
                .retryPolicy(retryPolicy)
                .listener(skipListener)
                .listener(stepListener)
                .build();
    }

    // ---------------------------------------------------------------- JOB (flow control)

    @Bean
    public Job paymentLoadJob(JobRepository jobRepository,
                              Step stageFileStep, Step loadPaymentsStep,
                              Step failFileStep, Step successFileStep,
                              FeedJobListener jobListener) {
        return new JobBuilder("paymentLoadJob", jobRepository)
                .listener(jobListener)
                .start(stageFileStep)
                .next(loadPaymentsStep)
                .on("FAILED").to(failFileStep).on("*").fail()   // park the file, then mark job FAILED
                .from(loadPaymentsStep).on("*").to(successFileStep) // COMPLETED / COMPLETED WITH SKIPS
                .end()
                .build();
    }
}
