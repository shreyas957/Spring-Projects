# 04 - Spring Data JPA, Hibernate, Multiple Datasources, Hikari, Flyway

## 1. Layers (what talks to what)
```
Spring Data repository  ->  JPA (EntityManager)  ->  Hibernate 7  ->  JDBC  ->  HikariCP pool  ->  database
JdbcTemplate / JdbcBatchItemWriter ---------------------------------> JDBC (same pool if same DataSource)
```
Boot 4: Hibernate 7, Jakarta Persistence 3.2, Spring Data 4. Imports are `jakarta.persistence.*` (never `javax`).

## 2. Entities and the persistence context
- `@Entity` + `@Id`; `@Enumerated(EnumType.STRING)` (never ORDINAL); `@Column(name=...)` to match your schema.
- An entity is **managed** inside a transaction: changes are detected and flushed at commit (dirty checking).
- `persist(e)` = INSERT a new entity. `merge(e)` = "SELECT, then INSERT or UPDATE" (returns a copy). `JpaItemWriter.usePersist(true)` = persist. `repository.save()` calls `persist` if the entity is new, else `merge`; an **assigned id** makes Spring Data think "not new" unless you implement `Persistable` or have a `@Version` - hence the extra SELECT you may notice.
- `spring.jpa.hibernate.ddl-auto=none` (this lab): Hibernate never touches the schema; **Flyway migrations are the single source of truth**. Other values (`update`, `create-drop`) are for throwaway demos only. `validate` is a good safety net in test/UAT.
- `spring.jpa.open-in-view=false`: no session kept open through the web layer (avoids hidden lazy loading and held connections).
- Auditing: `@EnableJpaAuditing` + `@EntityListeners(AuditingEntityListener.class)` + `@CreatedDate/@LastModifiedDate` (+ `@CreatedBy` needs an `AuditorAware` bean).
- Batch inserts: `hibernate.jdbc.batch_size=50`, `hibernate.order_inserts=true`. **IDENTITY ids disable insert batching**; use sequences (`allocationSize`) or assigned ids (lab).

## 3. Multiple datasources: the pattern
Lab (simplified): **primary = JPA + batch metadata**, secondary = JDBC only.

1. Two `DataSource` beans bound from `lab.datasource.*` (Hikari needs `jdbc-url`, not `url`).
2. **`@Primary`** on one. Everything injected "by type" gets it.
3. A `transactionManager` for each; **name the primary `transactionManager`** (Spring Data's default) and mark it `@Primary`.
4. Disambiguate with `@Qualifier("customerDataSource")`.
5. One Flyway per datasource with its own `locations`.

### If BOTH datasources need JPA (what your `FeedDBConfiguration` / `CustomerDBConfiguration` do)
Each configuration class defines `DataSource`, `LocalContainerEntityManagerFactoryBean`, `JpaTransactionManager`, and carries:
```java
@Configuration
@EnableJpaRepositories(
    basePackages = "com.acme.feed.repository",       // WHICH repositories belong to this DB
    entityManagerFactoryRef = "feedEntityManagerFactory",
    transactionManagerRef  = "feedTransactionManager")
class FeedDbConfig {
    @Bean @Primary
    LocalContainerEntityManagerFactoryBean feedEntityManagerFactory(
            EntityManagerFactoryBuilder builder, @Qualifier("feedDataSource") DataSource ds) {
        return builder.dataSource(ds).packages("com.acme.feed.domain")  // WHICH entities
                      .persistenceUnit("feed").build();
    }
    @Bean @Primary
    PlatformTransactionManager feedTransactionManager(@Qualifier("feedEntityManagerFactory") EntityManagerFactory emf) {
        return new JpaTransactionManager(emf);
    }
}
```
The "second" configuration is identical without `@Primary`. Rules: `basePackages` of the two must **not overlap**; every `@Transactional`/step must name the right manager; `@Qualifier` anywhere you inject a non-primary bean. (Check where `EntityManagerFactoryBuilder` lives in Boot 4's modular auto-configure jars - packages moved; let the IDE import it.)

**No distributed transaction**: a step uses ONE manager. Writing to two databases in one chunk is *not* atomic. Design for it: write to one DB, publish to the other via outbox/idempotent steps, or use a second step.

## 4. Spring Batch's JDBC repository
- Needs a DataSource (+ tx manager) - Boot's `BatchJdbcAutoConfiguration` uses the **primary** one or the one annotated `@BatchDataSource`.
- Prefix: `spring.batch.jdbc.table-prefix=T_RBP_BATCH_` => tables `T_RBP_BATCH_JOB_INSTANCE`, ... (you must create them; copy Batch's `schema-<db>.sql` into a Flyway script with the prefix).
- Isolation level for creating executions (`isolationLevelForCreate`, default SERIALIZABLE in Batch 5; check Batch 6 docs) matters on PostgreSQL when jobs launch concurrently.
- In-memory / no persistence: Batch 6 default `ResourcelessJobRepository` (no restart, no history) - fine for tests.

## 5. Plain JDBC writing
`JdbcBatchItemWriter` (see 02): the `DataSource` you give it must be the one the step's transaction manager manages. Lab: `feedDataSource` + `JpaTransactionManager` => JDBC and JPA writes in the same transaction (Spring's `JpaTransactionManager` exposes the JDBC connection to `DataSourceUtils`).

## 6. HikariCP tuning (your `application.properties` has `leakDetectionThreshold`, `maximumPoolSize`, `auto-commit=false`)
| Property | Meaning | Guidance |
|---|---|---|
| `maximum-pool-size` | max connections | not "big = fast": ~ (cores*2)+spindles; a batch with N parallel threads needs >= N + 1-2 for metadata |
| `minimum-idle` | idle connections kept | default = max (fixed pool) |
| `connection-timeout` | how long to wait for a connection (30 s) | `SQLTransientConnectionException: ... Connection is not available` means pool exhausted |
| `max-lifetime` | recycle connections | keep < DB/firewall idle timeout |
| `leak-detection-threshold` | log stack trace if a connection is held longer | in batch set above your longest chunk (lab 20 s) |
| `auto-commit` | default per connection | `false` + Hibernate `provider_disables_autocommit=true` avoids a "set autocommit" round trip |
| `pool-name` | shows in logs/metrics | name them (`feed-pool`) |

A **cursor reader** holds a connection for the whole step; a **multi-threaded step** holds one per thread: size the pool for it.

## 7. Flyway
- Versioned scripts `V1__name.sql`, `V2__...` (run once, in order, checksum-protected; **never edit an applied script**), repeatable `R__name.sql`.
- Tracks state in `flyway_schema_history`.
- **baseline-on-migrate**: when a database has tables but no history table, Flyway normally refuses to migrate a non-empty schema. `baselineOnMigrate=true` records a baseline (default version 1) and migrates only newer scripts; scripts at or below the baseline are skipped. The lab does not auto-baseline: explicitly baseline an existing database only after verifying its schema and choosing the matching version.
- This project uses plain `flyway-core` and manually configured Flyway beans because it has two databases. In the feed database, V1 creates application tables and V2 creates Batch metadata using the official Spring Batch 6.1 H2 or PostgreSQL DDL. `spring.batch.jdbc.initialize-schema=never` prevents Boot from competing with those migrations. The H2/PostgreSQL location is selected in `application*.properties`.
- These Flyway beans run at application startup, so the lab database user needs DDL rights. In production, run the same reviewed versioned migrations as a deployment step using a migration principal; keep DDL privileges away from the runtime user and ensure migrations finish before app instances start.
- On a Spring Batch upgrade, compare the new release's schema and migration scripts with the deployed schema and add a forward Flyway migration. Do not edit an applied migration or assume `CREATE TABLE IF NOT EXISTS` upgrades an existing table; the lab's initial V2 only adopts the legacy initializer-created tables or creates a fresh schema.
- Boot 4: Flyway auto-configuration lives in `spring-boot-starter-flyway`; this project does not use it. PostgreSQL support is the separate artifact `flyway-database-postgresql`.
- Rollback strategy: Flyway community has no automatic undo - write a new forward migration.

## 8. Schema and search path
- Your notes: `currentSchema` in the JDBC URL + `default_schema` in Hibernate.
  - PostgreSQL: `jdbc:postgresql://host/db?currentSchema=feed` sets the connection's `search_path` => unqualified `payments` resolves to `feed.payments`.
  - Hibernate: `spring.jpa.properties.hibernate.default_schema=feed` prefixes generated SQL.
  - Flyway: `.schemas("feed").defaultSchema("feed")` so its history table lives there too.
- Mismatch symptoms: "relation does not exist" at runtime although migration "succeeded" (it created tables in `public`).
- Prefer explicit schema config in **all three** places.

## Exercises
1. Run with `--spring.profiles.active=postgres` (docker compose) and compare `flyway_schema_history` and the `BATCH_*` tables.
2. Put the lab's tables into a schema `feed` using `currentSchema`, `default_schema` and Flyway `schemas`; also ensure the Batch metadata migration targets that schema.
3. Make `Payment` use an IDENTITY id and observe (SQL logging) that inserts are no longer batched; switch to a sequence.
4. Write a **failing** Flyway script, run it, then fix with `flyway repair` (or a new version) - learn the recovery path before production teaches you.
5. Convert the customer side to JPA with its own EntityManagerFactory using section 3's pattern.
