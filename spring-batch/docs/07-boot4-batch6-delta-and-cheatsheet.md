# 07 - Boot 4 and Batch 6: Version Notes and Reference

## Start with the concept: framework versions change the shape of the APIs

Why this note: most code you will read at work is Boot 3 / Batch 5. Tutorials online are mostly Boot 3. You are learning on Boot 4.2, so know the delta.

This lab targets Spring Boot 4.2.0 and Spring Batch 6.1.0, with Java 21. Verify the project's version catalog and resolved Gradle dependencies if the build changes; do not treat this note as a substitute for official migration guides.

## Conceptual differences to keep in mind

### Batch metadata and repository choice

Batch 6 offers repository configurations beyond the JDBC setup familiar from earlier versions, including resourceless operation for cases that do not need durable history or restartability. A repository choice is a behavior choice: resourceless metadata cannot provide the same history and recovery characteristics as a JDBC repository. This lab uses a JDBC repository and versioned metadata schema.

### Launch and exploration APIs

Batch 6 centers operational job actions around `JobOperator`; APIs and packages have evolved from older `JobLauncher`-centric examples. Consult the current API for launch, stop, restart, and recovery semantics. Do not assume a method with a familiar name has identical behavior across major versions.

### Item APIs and package organization

Batch 6 reorganized item and repeat infrastructure packages. When an older tutorial import cannot be resolved, search the current release documentation and dependency Javadocs rather than adding an old artifact or copying packages blindly.

### Boot starters and JSON integration

Boot 4 splits more functionality into focused technology starters and has updated its Jackson integration. Test support is also more modular. Use the starter and mapper APIs that match the resolved Boot version.

## Migration comparison tables

Confirm package names and behavior against the exact resolved dependency versions; this table is a navigation aid, not a substitute for migration guides.

| Topic | Batch 5 examples | Batch 6 direction in this project |
|---|---|---|
| Item APIs | `org.springframework.batch.item.*` | `org.springframework.batch.infrastructure.item.*` |
| Repeat APIs | `org.springframework.batch.repeat.*` | `org.springframework.batch.infrastructure.repeat.*` |
| Launching | `JobLauncher.run(job, params)` | `JobOperator.start(job, params)` |
| Repository | JDBC-centric configuration | JDBC or resourceless choices; select deliberately |
| Retry | Often Spring Retry | Spring Framework core retry APIs |
| Listeners | Older `ChunkContext` callback examples | Check current `Chunk` callback signatures |

| Topic | Boot 3 examples | Boot 4 direction |
|---|---|---|
| Web starter | `spring-boot-starter-web` | `spring-boot-starter-webmvc` |
| Batch JDBC starter | `spring-boot-starter-batch` | `spring-boot-starter-batch-jdbc` |
| Flyway | `flyway-core` with Boot auto-configuration | Focused Flyway starter; this lab configures Flyway beans directly |
| JSON | Jackson 2 `com.fasterxml.jackson.databind` | Jackson 3 `tools.jackson.*` integration |
| Auto-configuration | Broad auto-config module | More technology-specific modules |
| Test slices | Common test starter | Technology-specific test starters may be needed |

## Daily builder and launch patterns

```java
new JobBuilder("job", jobRepository).start(firstStep).next(secondStep).build();
new StepBuilder("chunk", jobRepository).<Input, Output>chunk(100)
        .transactionManager(transactionManager).reader(reader).processor(processor).writer(writer).build();
new StepBuilder("tasklet", jobRepository).tasklet(tasklet, transactionManager).build();
.faultTolerant().skip(BadRecordException.class).skipLimit(10).retryPolicy(retryPolicy);
jobOperator.start(job, new JobParametersBuilder().addString("fileName", "payments.csv").toJobParameters());
```

## Quick reference: the execution concepts

```text
JobInstance = job name + identifying parameters
JobExecution = one attempt at that instance
StepExecution = one attempt at a step
ExecutionContext = persisted restart state

Chunk = read/process a bounded group, write accepted outputs, commit
Filter = return null because the item is not part of this output
Skip = reject a bad item under a configured policy
Retry = re-attempt a likely transient failure
Restart = new execution continuing the same logical instance
```

## Quick reference: common builder shapes

```java
new JobBuilder("job", jobRepository)
        .start(firstStep)
        .next(secondStep)
        .build();

new StepBuilder("chunkStep", jobRepository)
        .<Input, Output>chunk(100)
        .transactionManager(transactionManager)
        .reader(reader)
        .processor(processor)
        .writer(writer)
        .build();

new StepBuilder("taskletStep", jobRepository)
        .tasklet(tasklet, transactionManager)
        .build();

new JobParametersBuilder()
        .addString("fileName", "payments.csv")
        .toJobParameters();
```

The lab uses `JobOperator.start(job, parameters)` and a step-scoped reader for late-bound job parameters. Builder details and overloads can change; compile against the actual Batch version.

## Common symptoms and the concept behind them

## Self-check quiz (answer aloud, then check the notes)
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

Diagnose the actual execution and logs before changing configuration. Similar symptoms can have different causes depending on whether the failing component is the reader, processor, writer, repository, or external database.

## Metadata migrations and production reminders

The lab sets Batch schema initialization to `never` and applies vendor-specific Batch metadata migrations through Flyway. Upgrade the metadata schema with a reviewed forward migration that matches the Batch release and database vendor. Do not edit an applied migration or rely on `CREATE TABLE IF NOT EXISTS` to change existing tables.

Before production use, review database privileges, job identity, idempotency, rejected-record retention, security of trigger endpoints, management endpoint exposure, connection-pool capacity, graceful shutdown, and metadata retention. A successful demonstration run is not evidence that these operational decisions are complete.

## Official references

- [Spring Batch reference](https://docs.spring.io/spring-batch/reference/)
- [Spring Boot reference](https://docs.spring.io/spring-boot/)
- [Flyway documentation](https://documentation.red-gate.com/flyway)
- The migration guide and release notes matching the exact Spring Batch and Spring Boot versions used by the build.
