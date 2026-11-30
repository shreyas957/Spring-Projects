# 04 - Persistence, Data Sources, Connection Pools, and Migrations

## Start with the concept: each layer has a separate responsibility

An application does not “talk to the database” through one mechanism. A repository provides a domain-oriented API; JPA manages entities and persistence context; Hibernate translates JPA operations into SQL; JDBC executes SQL; and a connection pool lends database connections to those operations. Spring Batch also needs durable storage for its own execution metadata. Understanding which layer owns a write is essential when diagnosing transaction boundaries, query behavior, and schema changes.

```text
Spring Data repository -> JPA EntityManager -> Hibernate -> JDBC -> HikariCP -> database
JdbcTemplate / batch JDBC writer ---------------------------> JDBC -> same DataSource
Spring Batch JobRepository -------------------------------> JDBC -> metadata tables
```

In the lab, the feed database holds payments and Batch metadata. A second data source provides customer lookup data. This separation is useful for learning, but it does not mean operations across those databases are automatically atomic.

## JPA entities and the persistence context

Within a JPA transaction, loaded and persisted entities are managed. Hibernate tracks changes to managed objects and flushes SQL as needed, usually at transaction commit. `persist` is intended for a new entity; `merge` copies state into a managed entity and can involve a lookup. Spring Data's `save` chooses based on whether it considers the entity new, so assigned identifiers can affect that decision.

Treat JPA entities as persistence objects, not as API payloads. Lazy relationships and persistence-specific details make them poor external contracts. Use explicit DTOs at application boundaries and keep schema ownership clear.

```java
@Entity
class Payment {
    @Id
    private String paymentRef;
    // mapped fields
}
```

The lab disables Hibernate schema mutation and uses Flyway for schema evolution. This keeps DDL reviewable and repeatable. Hibernate `validate` can check that mappings agree with a schema; `update` and `create-drop` are generally for throwaway development rather than production migration strategy.

## Data sources and transaction managers must line up

A `DataSource` describes how to connect to one database. A transaction manager coordinates transactional work against resources it manages. With multiple databases, configure and name each data source and its manager deliberately; `@Primary` only resolves an ambiguous injection default, it does not combine transactions.

For each step, the transaction manager should control the data source used by the business writer. If a chunk updates one database through a manager for another, a rollback may not undo the write. A step writing to two databases is not automatically one atomic transaction. Common designs use an outbox, a second step, idempotent retries, or compensating actions.

For two independent JPA persistence units, each needs its own entity manager factory, transaction manager, and repository package. Repository package assignments must not overlap. Every injection and transaction boundary should identify the intended persistence unit.

```java
@EnableJpaRepositories(
        basePackages = "com.acme.feed.repository",
        entityManagerFactoryRef = "feedEntityManagerFactory",
        transactionManagerRef = "feedTransactionManager")
class FeedDbConfig {
    // DataSource, EntityManagerFactory, and transaction manager for this database.
}
```

## Spring Batch metadata is separate business data

The job repository records job instances, executions, step executions, and execution contexts. That metadata is needed for history and restart; it is not the same thing as payments or outbox records. A JDBC repository needs a database schema compatible with the exact Spring Batch version and database vendor in use.

Boot 4's JDBC Batch starter configures a JDBC repository when the relevant infrastructure is available; with multiple data sources, make the intended Batch data source explicit using the supported primary/`@BatchDataSource` configuration. Batch 6 also has resourceless repository options, useful when persistence and restart history are not required. Do not select a resourceless repository for a job expected to be recoverable after process failure.

The lab uses vendor-specific Flyway migrations for the Batch metadata tables and disables automatic schema initialization. When Spring Batch is upgraded, compare the released schema to the deployed schema and add a forward migration; changing an already-applied migration is not a safe upgrade.

## JDBC batch writing and JPA can coexist, with care

`JdbcBatchItemWriter` sends multiple parameterized statements to JDBC as a batch, which can reduce per-row overhead. `JpaItemWriter` works through an entity manager. Both can participate in a chunk transaction when configured with the matching resources and transaction manager. A `JpaTransactionManager` can expose the underlying connection for JDBC access to the same data source through Spring's connection utilities; this does not extend to an unrelated data source.

The lab uses JPA for payment rows and JDBC for outbox rows. The outbox writer's data source is the feed source, matching the transaction manager used by that step.

## HikariCP is a bounded resource, not a throughput switch

A connection pool limits simultaneous database connections and reuses them. Increasing the maximum pool size can increase load on the database rather than improve throughput. A cursor reader may hold a connection for much of a step; concurrent workers also consume connections. Size the pool with the database's capacity, job concurrency, and other application traffic in mind.

| Setting | Meaning | Operational consideration |
|---|---|---|
| `maximum-pool-size` | Upper bound on open pool connections | Include concurrent step work and non-batch application traffic |
| `minimum-idle` | Connections kept ready while idle | Defaults and pool behavior depend on Hikari configuration |
| `connection-timeout` | Maximum wait to borrow a connection | Timeouts often indicate pool exhaustion or a stalled database |
| `max-lifetime` | Maximum connection age | Keep below relevant database/network connection limits |
| `leak-detection-threshold` | Log a warning for long-held connections | Set high enough to avoid treating legitimate long operations as leaks |
| `auto-commit` | Default JDBC connection commit mode | Coordinate with the transaction configuration |

Use metrics and database observations to tune the pool; do not infer a leak from one long-running batch transaction.

## Flyway gives schema changes a history

Versioned migration files are applied in order and recorded with checksums. Treat an applied migration as immutable: make a new forward migration for later changes. Repeatable migrations are intended for objects that Flyway can reapply when their contents change. Rollback is typically handled by a reviewed forward migration rather than an automatic undo.

`baselineOnMigrate` is for adopting an existing non-empty schema without history. It records a baseline and allows later migrations to run; choosing the wrong baseline can skip needed setup. Verify the actual schema before baselining.

The lab manually configures Flyway because it has multiple databases and locations. Its migrations run during application startup, which means the lab database account requires DDL privileges. Production deployments should normally run reviewed migrations as a deployment step using a migration principal, and run application instances with a least-privilege runtime principal.

## Schema qualification and search path

A schema is a namespace inside a database. JDBC connection defaults, ORM-generated SQL, and migration locations can each affect where unqualified table names resolve. If they disagree, a migration can succeed while the application later reports a missing relation. Keep the intended schema consistent across connection configuration, ORM configuration, and migrations; confirm with the database rather than assuming a setting affected every layer.

## Where to look and what to try

- `DataSourceConfig`: the lab's data sources, transaction managers, and Flyway beans.
- `JpaConfig`: JPA auditing configuration.
- `application*.properties`: database-specific URLs and pool settings.
- `db/migration`: application and Batch metadata schemas.
- `OutboxJobConfig`: JPA paging, JDBC batch writer, and a later status-update step.

Exercises: compare H2 and PostgreSQL migration history; trace which manager controls each writer; add a forward migration in a disposable database; and compare JPA and JDBC batch behavior with SQL logging enabled.
