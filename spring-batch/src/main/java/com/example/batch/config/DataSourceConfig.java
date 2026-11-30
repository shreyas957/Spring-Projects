package com.example.batch.config;

import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.orm.jpa.JpaTransactionManager;

/**
 * Two databases, two connection pools, two transaction managers, two Flyway runs.
 *
 * <ul>
 *   <li><b>feed</b> (primary): JPA entities + Spring Batch metadata tables + outbox.</li>
 *   <li><b>customer</b>: read-only reference data accessed with plain JDBC.</li>
 * </ul>
 *
 * <p><b>LEARN:</b> as soon as you declare your own {@link DataSource}, Boot's auto-configured one
 * backs off. With more than one you MUST mark one {@code @Primary}, otherwise every
 * by-type injection (JPA, Spring Batch, Flyway ...) becomes ambiguous.
 *
 * <p>The primary transaction manager is deliberately named {@code transactionManager}:
 * Spring Data repositories look for that bean name by default.
 */
@Configuration(proxyBeanMethods = false)
public class DataSourceConfig {

    /** Hikari pool bound from {@code lab.datasource.feed.*} (note: Hikari uses {@code jdbc-url}). */
    @Bean
    @Primary
    @ConfigurationProperties("lab.datasource.feed")
    public HikariDataSource feedDataSource() {
        return DataSourceBuilder.create().type(HikariDataSource.class).build();
    }

    @Bean
    @ConfigurationProperties("lab.datasource.customer")
    public HikariDataSource customerDataSource() {
        return DataSourceBuilder.create().type(HikariDataSource.class).build();
    }

    /**
     * JPA transaction manager for the primary datasource. Because the EntityManagerFactory is built
     * on {@code feedDataSource}, plain JDBC code on the same datasource (e.g. JdbcBatchItemWriter)
     * joins the SAME transaction.
     */
    @Bean(name = "transactionManager")
    @Primary
    public JpaTransactionManager transactionManager(EntityManagerFactory entityManagerFactory) {
        return new JpaTransactionManager(entityManagerFactory);
    }

    /** Separate transaction manager for the customer DB. Select it by name with @Transactional. */
    @Bean
    public DataSourceTransactionManager customerTransactionManager(
            @Qualifier("customerDataSource") DataSource customerDataSource) {
        return new DataSourceTransactionManager(customerDataSource);
    }

    @Bean
    public JdbcTemplate customerJdbcTemplate(@Qualifier("customerDataSource") DataSource customerDataSource) {
        return new JdbcTemplate(customerDataSource);
    }

    /** Flyway for the feed DB, runs {@code migrate()} when the bean is created. */
    @Bean(initMethod = "migrate")
    public Flyway feedFlyway(
            @Qualifier("feedDataSource") DataSource ds,
            @Value("${lab.batch.metadata-migration-location}") String batchMetadataLocation) {
        return Flyway.configure().dataSource(ds)
                .locations("classpath:db/migration/feed", batchMetadataLocation)
                .load();
    }

    @Bean(initMethod = "migrate")
    public Flyway customerFlyway(@Qualifier("customerDataSource") DataSource ds) {
        return Flyway.configure().dataSource(ds).locations("classpath:db/migration/customer")
                .load();
    }
}
