package com.example.batch.batch.config;

import java.util.List;

import javax.sql.DataSource;

import com.example.batch.batch.listener.FeedJobListener;
import com.example.batch.batch.listener.FeedStepListener;
import com.example.batch.config.FeedProperties;
import com.example.batch.domain.OutboxMessage;
import com.example.batch.domain.Payment;
import com.example.batch.domain.PaymentStatus;
import com.example.batch.repository.PaymentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.batch.infrastructure.item.data.RepositoryItemReader;
import org.springframework.batch.infrastructure.item.data.builder.RepositoryItemReaderBuilder;
import org.springframework.batch.infrastructure.item.database.JdbcBatchItemWriter;
import org.springframework.batch.infrastructure.item.database.builder.JdbcBatchItemWriterBuilder;
import org.springframework.batch.infrastructure.item.support.CompositeItemWriter;
import org.springframework.batch.infrastructure.item.support.builder.CompositeItemWriterBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * JOB 2 - {@code outboxJob}: read NEW payments with Spring Data, write outbox rows with plain JDBC
 * (batched), then flip the payments to SENT in a tasklet.
 *
 * <p><b>LEARN - classic paging trap:</b> a paged reader runs "page 0, page 1, page 2 ..." as separate
 * queries. If the writer changes the very column the reader filters on (NEW -> SENT), rows vanish
 * between pages and some are never read. That is why the status flip is a SEPARATE step after the
 * read/write step. Alternatives: cursor reader, or always read page 0.
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
public class OutboxJobConfig {

    @Bean
    public RepositoryItemReader<Payment> newPaymentReader(PaymentRepository repository, FeedProperties props) {
        return new RepositoryItemReaderBuilder<Payment>()
                .name("newPaymentReader")
                .repository(repository)
                .methodName("findByStatus")
                .arguments(List.of(PaymentStatus.NEW))
                .sort(Sort.by(Sort.Order.asc("paymentRef"))) // paging NEEDS a stable sort
                .pageSize(props.chunkSize())                     // keep pageSize == chunk size
                .build();
    }

    @Bean
    public ItemProcessor<Payment, OutboxMessage> outboxProcessor() {
        return p -> new OutboxMessage(p.getPaymentRef(), String.format(
                "{\"ref\":\"%s\",\"customer\":\"%s\",\"amount\":%s,\"currency\":\"%s\"}",
                p.getPaymentRef(), p.getCustomerName(), p.getAmount().toPlainString(), p.getCurrency()));
    }

    /** Batched INSERT via JDBC: one round trip per chunk instead of one per row. */
    @Bean
    public JdbcBatchItemWriter<OutboxMessage> outboxJdbcWriter(@Qualifier("feedDataSource") DataSource feedDataSource) {
        return new JdbcBatchItemWriterBuilder<OutboxMessage>()
                .dataSource(feedDataSource)
                .sql("INSERT INTO payment_outbox (payment_ref, payload) VALUES (:paymentRef, :payload)")
                .beanMapped()
                .assertUpdates(true) // fail if a statement affects 0 rows
                .build();
    }

    /** Fan-out: every chunk goes to BOTH delegates in the same transaction. */
    @Bean
    public CompositeItemWriter<OutboxMessage> outboxCompositeWriter(JdbcBatchItemWriter<OutboxMessage> outboxJdbcWriter) {
        ItemWriter<OutboxMessage> auditWriter =
                chunk -> chunk.getItems().forEach(m -> log.info("AUDIT outbox -> {}", m.getPaymentRef()));
        List<ItemWriter<? super OutboxMessage>> delegates = List.of(outboxJdbcWriter, auditWriter);
        return new CompositeItemWriterBuilder<OutboxMessage>().delegates(delegates).build();
    }

    @Bean
    public Step publishOutboxStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                                  FeedProperties props,
                                  RepositoryItemReader<Payment> newPaymentReader,
                                  ItemProcessor<Payment, OutboxMessage> outboxProcessor,
                                  CompositeItemWriter<OutboxMessage> outboxCompositeWriter,
                                  FeedStepListener stepListener) {
        return new StepBuilder("publishOutboxStep", jobRepository)
                .<Payment, OutboxMessage>chunk(props.chunkSize()).transactionManager(transactionManager)
                .reader(newPaymentReader)
                .processor(outboxProcessor)
                .writer(outboxCompositeWriter)
                .listener(stepListener)
                .build();
    }

    @Bean
    public Step markSentStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                             @Qualifier("feedDataSource") DataSource feedDataSource) {
        JdbcTemplate jdbc = new JdbcTemplate(feedDataSource);
        Tasklet markSent = (contribution, chunkContext) -> {
            int rows = jdbc.update("UPDATE payments SET status = 'SENT' WHERE status = 'NEW'");
            log.info("Marked {} payments as SENT", rows);
            return RepeatStatus.FINISHED;
        };
        return new StepBuilder("markSentStep", jobRepository).tasklet(markSent, transactionManager).build();
    }

    @Bean
    public Job outboxJob(JobRepository jobRepository, Step publishOutboxStep, Step markSentStep,
                         FeedJobListener jobListener) {
        return new JobBuilder("outboxJob", jobRepository)
                .listener(jobListener)
                .start(publishOutboxStep)
                .next(markSentStep)
                .build();
    }
}
