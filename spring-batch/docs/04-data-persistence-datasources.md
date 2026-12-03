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
- `spring.jpa.hibernate.ddl-auto=none` in this lab: Hibernate does not change the schema; Flyway creates the application tables. `validate` can be useful as an additional schema check. Use `update` and `create-drop` only for disposable experiments.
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

### If both datasources need JPA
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
- Prefix: `spring.batch.jdbc.table-prefix` changes the default `BATCH_` table prefix. If you choose a custom prefix, create the matching metadata schema; this lab uses the default prefix.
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
- **baseline-on-migrate**: when a database already has objects but no Flyway history table, Flyway can record a baseline and apply later migrations. A migration at or below the baseline version is not applied. Choose the baseline deliberately. This lab sets the feed baseline to version `0` so its `V1` migration runs; Docker creates an empty customer database for its own migration.
- The lab uses `flyway-core` and manually configured Flyway beans because it has two databases. Both migrations run during application startup, so the configured database user needs DDL rights. Production deployments can run migrations as a separate deployment step.
- Boot 4 provides Flyway auto-configuration through `spring-boot-starter-flyway`. This lab configures Flyway directly. PostgreSQL support is provided by the separate `flyway-database-postgresql` artifact.
- Rollback strategy: Flyway community has no automatic undo - write a new forward migration.

## 8. Schema and search path
- For a schema other than PostgreSQL's default, configure the JDBC URL, Hibernate, and Flyway consistently:
  - PostgreSQL: `jdbc:postgresql://host/db?currentSchema=feed` sets the connection's `search_path` => unqualified `payments` resolves to `feed.payments`.
  - Hibernate: `spring.jpa.properties.hibernate.default_schema=feed` prefixes generated SQL.
  - Flyway: `.schemas("feed").defaultSchema("feed")` so its history table lives there too.
- Mismatch symptoms: "relation does not exist" at runtime although migration "succeeded" (it created tables in `public`).
- Prefer explicit schema config in **all three** places.

## Exercises
1. Run with `--spring.profiles.active=postgres` (docker compose) and compare `flyway_schema_history` and the `BATCH_*` tables.
2. Put the lab's tables into a schema `feed` using `currentSchema`, `default_schema` and Flyway `schemas`.
3. Make `Payment` use an IDENTITY id and observe (SQL logging) that inserts are no longer batched; switch to a sequence.
4. Write a **failing** Flyway script, run it, then fix with `flyway repair` (or a new version) - learn the recovery path before production teaches you.
5. Convert the customer side to JPA with its own EntityManagerFactory using section 3's pattern.
