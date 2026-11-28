package com.example.batchlab;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;

import com.example.batch.BatchLabApplication;
import com.example.batch.domain.PaymentStatus;
import com.example.batch.repository.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.sql.DataSource;

/**
 * End-to-end test of both jobs against in-memory H2 and a temp folder.
 * One test method on purpose: the second job depends on the data of the first.
 */
@SpringBootTest(classes = BatchLabApplication.class, properties = "spring.batch.job.enabled=false")
class PaymentLoadJobIT {

    private static final String FILE = "payments-20261129.csv";
    private static final Path TMP = createTmp();

    private static Path createTmp() {
        try {
            return Files.createTempDirectory("batchlab");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void folders(DynamicPropertyRegistry r) {
        for (String d : new String[] {"inbox", "process", "success", "fail"}) {
            r.add("lab.feed." + d, () -> TMP.resolve(d).toString());
        }
    }

    @Autowired JobOperator jobOperator;
    @Autowired @Qualifier("paymentLoadJob") Job paymentLoadJob;
    @Autowired @Qualifier("outboxJob") Job outboxJob;
    @Autowired PaymentRepository payments;
    @Autowired @Qualifier("feedDataSource") DataSource feedDataSource;

    private JobParameters params(String key) {
        return new JobParametersBuilder().addString("fileName", key)
                .addLocalDateTime("runAt", LocalDateTime.now()).toJobParameters();
    }

    @Test
    void loadThenPublish() throws Exception {
        Files.createDirectories(TMP.resolve("inbox"));
        Files.copy(Path.of("sample-data", FILE), TMP.resolve("inbox").resolve(FILE),
                StandardCopyOption.REPLACE_EXISTING);

        // ---- job 1
        JobExecution load = jobOperator.start(paymentLoadJob, params(FILE));
        assertThat(load.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        var step = load.getStepExecutions().stream()
                .filter(s -> s.getStepName().equals("loadPaymentsStep")).findFirst().orElseThrow();
        assertThat(step.getWriteCount()).isEqualTo(5);   // PAY-0001,2,3,9,10
        assertThat(step.getFilterCount()).isEqualTo(1);  // PAY-0007 (currency XYZ)
        assertThat(step.getSkipCount()).isEqualTo(4);    // 0004 parse, 0005 negative, 0006 unknown cust, 0008 bad date
        assertThat(payments.count()).isEqualTo(5);
        assertThat(Files.exists(TMP.resolve("success").resolve(FILE))).isTrue();

        // ---- job 2
        JobExecution out = jobOperator.start(outboxJob, params("outbox"));
        assertThat(out.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        Integer outbox = new JdbcTemplate(feedDataSource).queryForObject("SELECT COUNT(*) FROM payment_outbox", Integer.class);
        assertThat(outbox).isEqualTo(5);
        assertThat(payments.countByStatus(PaymentStatus.SENT)).isEqualTo(5);
    }
}
