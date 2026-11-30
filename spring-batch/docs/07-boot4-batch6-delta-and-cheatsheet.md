# 07 - Boot 4 and Batch 6: Version Notes and Reference

## Start with the concept: framework versions change the shape of the APIs

A tutorial is only useful when its assumptions match the dependencies in the application. Spring Boot manages compatible Spring Framework, Spring Batch, persistence, web, and JSON libraries. A major upgrade can move packages, remove deprecated APIs, split starters, and change default infrastructure. First identify the actual resolved versions, then use migration documentation for that release rather than relying on an old code snippet.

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

| Symptom | Likely explanation |
|---|---|
| Completed instance cannot run again | Same job and identifying parameters already completed |
| Execution is already running | Another execution of that same instance is active |
| Step scope is not active | A job/step-scoped value was accessed outside its execution |
| Restart repeats or skips records | Reader name/state, stable input, or restart boundary is wrong |
| A paging reader misses records | The query result shifted while offset paging was in progress |
| A second data source causes ambiguous injection | Bean selection and transaction ownership are not explicit |
| Connection borrow times out | Pool capacity, long-held connections, or database availability needs investigation |
| `@Async` or `@Transactional` appears ineffective | Proxy boundary was bypassed, configuration is missing, or call is self-invocation |
| Job does not run at application startup | Startup launching is disabled; an explicit trigger is required |
| Status lookup disappears after restart | The lab's status map is in memory; Batch metadata remains separate |

Diagnose the actual execution and logs before changing configuration. Similar symptoms can have different causes depending on whether the failing component is the reader, processor, writer, repository, or external database.

## Metadata migrations and production reminders

The lab sets Batch schema initialization to `never` and applies vendor-specific Batch metadata migrations through Flyway. Upgrade the metadata schema with a reviewed forward migration that matches the Batch release and database vendor. Do not edit an applied migration or rely on `CREATE TABLE IF NOT EXISTS` to change existing tables.

Before production use, review database privileges, job identity, idempotency, rejected-record retention, security of trigger endpoints, management endpoint exposure, connection-pool capacity, graceful shutdown, and metadata retention. A successful demonstration run is not evidence that these operational decisions are complete.

## Self-check

1. What business input should define one `JobInstance`?
2. What is persisted when a chunk commits?
3. What is the difference between filtering and skipping?
4. Why must a restart see stable input?
5. How can paging interact badly with writes that change the query predicate?
6. Which transaction manager controls a step's writer?
7. Why is the lab's status registry not durable job history?
8. Which migration and API docs should you consult before upgrading Batch?

## Official references

- [Spring Batch reference](https://docs.spring.io/spring-batch/reference/)
- [Spring Boot reference](https://docs.spring.io/spring-boot/)
- [Flyway documentation](https://documentation.red-gate.com/flyway)
- The migration guide and release notes matching the exact Spring Batch and Spring Boot versions used by the build.
