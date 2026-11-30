# 07 - What Changed in Boot 4 / Spring Batch 6, Cheat Sheet, Gotchas, Quiz

Why this note: most code you will read at work is Boot 3 / Batch 5. Tutorials online are mostly Boot 3. You are learning on Boot 4.2, so know the delta.

## 1. Versions in this lab
The build resolves Spring Boot 4.2.0 and Spring Batch 6.1.0 -> Spring Framework 7, Spring Data 4, Hibernate 7, Jakarta EE 11 baseline, Jackson 3, JSpecify nullability. Java 17+ is required; the project uses Java 21.

## 2. Spring Batch 5 -> 6 cheat table

| Topic | Batch 5 | Batch 6 |
|---|---|---|
| Item classes | `org.springframework.batch.item.*` | `org.springframework.batch.infrastructure.item.*` (all `infrastructure` module) |
| Repeat classes | `org.springframework.batch.repeat.*` | `org.springframework.batch.infrastructure.repeat.*` |
| `Job`, `JobExecution`... | `org.springframework.batch.core` | `...core.job` |
| `Step`, `StepExecution`, `StepContribution` | `...core` | `...core.step` |
| Listeners | `...core` | `...core.listener` |
| `JobParameters*` | `...core` | `...core.job.parameters` |
| Launching | `JobLauncher.run(job, params)` | `JobOperator.start(job, params)` (JobLauncher deprecated) |
| Reading history | `JobExplorer` | merged into `JobRepository` |
| `@EnableBatchProcessing` | JDBC-centric (`dataSourceRef`) | generic; JDBC via `@EnableJdbcJobRepository`, Mongo via `@EnableMongoJobRepository` |
| `DefaultBatchConfiguration` | JDBC + in-memory DB | **resourceless** repository (no DB needed) |
| Job registry | needed `JobRegistrySmartInitializingSingleton` | `MapJobRegistry` auto-populates (optional) |
| Chunk step | legacy `SimpleStepBuilder` | new implementation, stable; `chunk(n)` then `.transactionManager(tm)` (tm optional) |
| Retry | Spring Retry library | Spring Framework 7 core retry (`RetryPolicy.builder()`) |
| Concurrency | queue-less | bounded queue between producer and consumers |
| Command line | `CommandLineJobRunner` | `CommandLineJobOperator` |
| Ops | - | graceful stop propagation, `JobOperator.recover`, JFR events |
| `ChunkListener` | `beforeChunk(ChunkContext)` | `beforeChunk(Chunk)`, `afterChunk(Chunk)`, `onChunkError(Exception, Chunk)` (ChunkContext versions deprecated) |

If your IDE says "cannot resolve `org.springframework.batch.item.ItemReader`": that is the package move - search `infrastructure.item`.

## 3. Boot 3 -> 4 cheat table

| Topic | Boot 3 | Boot 4 |
|---|---|---|
| Web starter | `spring-boot-starter-web` | `spring-boot-starter-webmvc` |
| Batch starter | `spring-boot-starter-batch` (JDBC) | `spring-boot-starter-batch-jdbc` (JDBC repo); `spring-boot-starter-batch` = resourceless |
| Flyway | `flyway-core` auto-config | `spring-boot-starter-flyway` |
| Test slices | all in `spring-boot-starter-test` | per-technology test starters (e.g. webmvc-test) and moved packages |
| JSON | Jackson 2 (`com.fasterxml.jackson.databind`) | Jackson 3 (`tools.jackson...`) |
| Null-safety | Spring `@Nullable` | JSpecify `@Nullable` |
| Auto-config jar | one `spring-boot-autoconfigure` | many `spring-boot-<tech>` modules |
| Deprecated 3.x APIs | present | removed |

## 4. Spring Batch commands you will type daily (cheat sheet)
```java
new JobBuilder("job", repo).start(a).next(b).build();                       // linear
.start(a).on("FAILED").to(x).from(a).on("*").to(b).end()                    // conditional
new StepBuilder("s", repo).<I,O>chunk(100).transactionManager(tm).reader(r).processor(p).writer(w).build();
new StepBuilder("t", repo).tasklet(tasklet, tm).build();
.faultTolerant().skip(X.class).skipLimit(10).retryPolicy(policy)
.taskExecutor(exec)                                                         // multi-threaded step
jobOperator.start(job, new JobParametersBuilder().addString("k","v").toJobParameters());
@StepScope + @Value("#{jobParameters['k']}")                                // late binding
```

## 5. Common errors and what they mean
| Symptom | Cause | Fix |
|---|---|---|
| `JobInstanceAlreadyCompleteException` | same identifying params as a COMPLETED run | add a unique param or intentionally don't re-run |
| `JobExecutionAlreadyRunningException` | same instance still running | wait / stop / `recover` |
| `Scope 'step' is not active` | using `jobParameters[...]` in a non-scoped bean | add `@StepScope`, or the bean is injected outside a step |
| Reader reads nothing on restart / duplicates | missing reader `name` or `saveState` misuse | set a unique `name` |
| `The state of the ItemStream was not opened` | `@StepScope` bean declared with interface return type | return the concrete type or register `.stream(reader)` |
| Rows silently missing with paged reader | writer changes the filter column | separate step / cursor reader |
| "No qualifying bean ... expected single matching bean, found 2" | 2 datasources / tx managers without `@Primary` | mark primary, add `@Qualifier` |
| `Connection is not available, request timed out` | Hikari pool exhausted (cursor reader, threads, leaks) | size pool, find leak (`leak-detection-threshold`) |
| `relation "x" does not exist` | schema/search_path mismatch | see 04 section 8 |
| `@Async`/`@Transactional` "does nothing" | self-invocation or missing `@Enable...` | call through another bean |
| Chunk retried forever / counters weird | processor with side effects under fault tolerance | make it idempotent |
| Job never starts | `spring.batch.job.enabled=false` and nothing launches it | trigger via API/scheduler |

## 6. Production metadata schema
The lab sets `spring.batch.jdbc.initialize-schema=never`. Its feed Flyway history owns the Batch metadata DDL: V1 creates the feed tables and V2 creates the Spring Batch 6.1 schema using vendor-specific H2/PostgreSQL scripts. In production, run reviewed, versioned migrations before application instances start, and use a migration principal separate from the runtime database account. When upgrading Spring Batch, compare the release's schema and migration scripts to the deployed schema and add a forward migration; never treat `CREATE TABLE IF NOT EXISTS` as an upgrade mechanism.

## 7. Self-check quiz (answer aloud, then check the notes)
1. What is the difference between a JobInstance and a JobExecution? When does a restart happen?
2. What is committed together in one chunk? What happens to earlier chunks if chunk 5 fails?
3. Filter vs skip vs retry - one sentence each.
4. Why must a reader have a `name`? Why `@StepScope` and the concrete return type?
5. What is "scan mode"? When does it appear?
6. Why does a paged reader miss rows when the writer changes the filter column?
7. Two datasources: which three things must be consistent per datasource? What is NOT atomic?
8. What does `baselineOnMigrate` do and what is its risk?
9. Which property source wins: env var, `application.properties`, `--arg`?
10. Why is `jasypt.encryptor.password` in plaintext a problem, and what are 2 better options?
11. Why expose `health` but not `shutdown`?
12. What does Spring Security auto-config do, and what are you responsible for when it is excluded?
13. What changed from `JobLauncher` to `JobOperator`, and from `JobExplorer`?
14. Where is the Boot version of your work project defined?

## 8. Official references (read these after the notes)
- Spring Batch reference: https://docs.spring.io/spring-batch/reference/ (chapters: Job, Step, Chunk-oriented processing, ItemReader/Writer, Scaling and Parallel Processing, Unit Testing)
- Spring Batch 6.0 migration guide (GitHub wiki of spring-projects/spring-batch)
- Spring Boot reference: https://docs.spring.io/spring-boot/ (Batch, Externalized Config, Actuator, Data) and the Boot 4.0 / 4.1 / 4.2 migration & release notes on the Spring Boot GitHub wiki
- Flyway docs: https://documentation.red-gate.com/flyway ; HikariCP README on GitHub
