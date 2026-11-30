# 01 - Spring Batch Core: Job, Step, Flow, Parameters, Scopes

## 1. What Spring Batch is (and is not)
A framework for **bulk, restartable, transactional** processing: read lots of records, process, write, with metadata that remembers what happened. It is **not a scheduler** (it does not decide *when* to run) and not a message processor.

## 2. The domain model (memorise this picture)

```
Job  (a definition: name + steps)               <- your @Bean
 +-- JobInstance      = job name + IDENTIFYING parameters      (logical run: "load file X")
      +-- JobExecution     = one attempt to run that instance  (a restart creates a new one)
           +-- StepExecution   = one attempt of one step; holds read/write/skip counts
                +-- ExecutionContext = key/values saved at each commit (restart state)
```

- **JobRepository** stores all of the above in `BATCH_*` tables (JDBC) or nowhere (resourceless, Batch 6 default).
- **JobOperator** (Batch 6) is the high-level operations API for starting, stopping, restarting and abandoning jobs. `JobLauncher` remains the lower-level launch API; use the Batch 6 APIs shown by the lab rather than assuming the two interfaces are interchangeable.
- Tables: `BATCH_JOB_INSTANCE`, `BATCH_JOB_EXECUTION`, `BATCH_JOB_EXECUTION_PARAMS`, `BATCH_JOB_EXECUTION_CONTEXT`, `BATCH_STEP_EXECUTION`, `BATCH_STEP_EXECUTION_CONTEXT` + sequences.

Lab: start the app, run the load, then look at these tables (H2 console is off by default; use the `postgres` profile + any SQL client, or read via `GET /api/jobs/status`).

## 3. Job identity and parameters (the #1 source of confusion)

```java
new JobParametersBuilder()
    .addString("fileName", "payments-20261129.csv")      // identifying (default)
    .addLocalDateTime("runAt", LocalDateTime.now())      // identifying, makes every run unique
    .addString("triggeredBy", "api", false)              // NON-identifying: not part of identity
    .toJobParameters();
```

| Situation | Result |
|---|---|
| Same job + same identifying params, previous run **COMPLETED** | `JobInstanceAlreadyCompleteException` - Batch refuses to redo finished work |
| Same job + same identifying params, previous run **FAILED/STOPPED** | New *JobExecution* of the **same JobInstance** = **restart**, continues where it stopped |
| Same job + different identifying params | New JobInstance |
| Only non-identifying params differ | Still the same JobInstance |

That is why your work project puts a timestamp in the job name/params: it makes every run "new" (re-runnable) but also **gives up automatic restart** - a design trade-off, not a bug. Know which one you want.

Supported parameter types include String, Long, Double, Date/LocalDate/LocalDateTime and custom types (via a converter).

## 4. Two kinds of step

| | Tasklet step | Chunk-oriented step |
|---|---|---|
| Use for | one action: move a file, call a procedure, run SQL | read-process-write over many items |
| Transaction | one per `execute()` call | one per chunk |
| Lab | `FileMoveTasklet`, `markSentStep` | `loadPaymentsStep`, `publishOutboxStep` |

```java
// Tasklet
new StepBuilder("markSentStep", jobRepository).tasklet(tasklet, transactionManager).build();
// Chunk
new StepBuilder("loadPaymentsStep", jobRepository)
    .<In, Out>chunk(100).transactionManager(transactionManager)
    .reader(r).processor(p).writer(w).build();
```
Batch 6: the transaction manager is now optional (a sensible default is used) - but with **two** transaction managers in the context you must say which one.

## 5. Flow control (conditional transitions)

```java
new JobBuilder("paymentLoadJob", jobRepository)
    .start(stageFileStep)
    .next(loadPaymentsStep)
    .on("FAILED").to(failFileStep).on("*").fail()        // if load failed: park file, then fail the job
    .from(loadPaymentsStep).on("*").to(successFileStep)  // everything else: archive
    .end().build();
```
- Transitions match on the step's **ExitStatus code** (a string), `*` = any chars, `?` = one char.
- **BatchStatus** (framework enum): STARTING, STARTED, COMPLETED, FAILED, STOPPED, ABANDONED...
- **ExitStatus** (string you may customise): COMPLETED, FAILED, STOPPED, NOOP, or your own like `COMPLETED WITH SKIPS` (set in `FeedStepListener.afterStep`).
- End a flow with `.end()` (COMPLETED), `.fail()` (FAILED), `.stopAndRestart(step)` (STOPPED, restart at step).
- Gotcha: if you route `FAILED` to another step and that step succeeds, the **job** ends COMPLETED unless you add `.fail()` as above.
- Other building blocks: `JobExecutionDecider` (programmatic branching), `Flow` + `split()` (parallel flows).

## 6. Job parameters validation & incrementers
- `JobParametersValidator` (e.g. `DefaultJobParametersValidator(required, optional)`) rejects bad launches early: `.validator(...)` on the JobBuilder.
- `JobParametersIncrementer` (e.g. `RunIdIncrementer`) creates the "next" parameters for `startNextInstance`. Batch 6 changed how incrementers interact with `start(job, params)` - when you use one, test it explicitly.

## 7. Scopes and late binding

| Scope | Bean lives for | Typical use |
|---|---|---|
| singleton (default) | whole app | stateless helpers |
| `@JobScope` | one JobExecution | values shared by all steps of a job |
| `@StepScope` | one StepExecution | **readers/writers/tasklets** that need job parameters or hold per-run state |

```java
@Bean @StepScope
FlatFileItemReader<Row> reader(@Value("#{jobParameters['fileName']}") String fileName) {...}
```
Rules:
1. `@Value("#{jobParameters[...]}")` and `#{stepExecutionContext[...]}` **only work in step/job-scoped beans** (otherwise: "Unsatisfied dependency / cannot resolve").
2. Scoped beans are **proxies** created lazily. Return the **most specific type** (`FlatFileItemReader`, not `ItemReader`) or Batch may not detect it is an `ItemStream` and will not open/close/save it.
3. Per-run state (counters, file handles) belongs in step-scoped beans - singletons would leak state between runs and threads. In this lab, readers that bind job parameters are step-scoped; listeners should store restartable counters in the execution context.

## 8. Launching jobs
```java
JobExecution exec = jobOperator.start(job, jobParameters);   // Batch 6
```
- Spring Boot can run jobs **at startup** (`spring.batch.job.enabled=true`, `spring.batch.job.name=...`). In services we disable it and launch from REST/scheduler.
- **Async launching**: `@Async` on the service method (lab) or a `TaskExecutorJobOperator`. The HTTP thread returns at once (202); the job runs on a pool thread. Consequences: exceptions don't reach the caller (log them), the transaction context of the caller is not inherited, and thread-bound things (MDC, SecurityContext) must be propagated deliberately.
- Concurrent runs of the **same** JobInstance are blocked by the repository (`JobExecutionAlreadyRunningException`). Different instances can run in parallel - mind shared files and tables.

## 9. Infrastructure configuration in Batch 6 / Boot 4
- Boot auto-configures the JDBC job repository when it finds a `DataSource` + `PlatformTransactionManager` (`spring-boot-starter-batch-jdbc`).
- Manual alternative: `@EnableBatchProcessing` (common attributes) + `@EnableJdbcJobRepository(dataSourceRef=..., transactionManagerRef=..., tablePrefix=...)`. Declaring `@EnableBatchProcessing` makes Boot's batch auto-config back off.
- With several datasources, mark the batch one `@Primary` (lab) or annotate it `@BatchDataSource` (Boot).
- Table prefix: the lab uses the default `BATCH_` prefix. If you set `spring.batch.jdbc.table-prefix`, both the configured prefix and every metadata table/sequence in the versioned migration must match.
- Schema init: `spring.batch.jdbc.initialize-schema` supports `always`, `embedded` and `never`; the lab sets `never` and migrates metadata using the vendor-specific Flyway V2 script. Production should use reviewed migrations, not startup initialization.

## Exercises
1. Run the load twice with the **same** `fileName` but let the code add `runAt`. Then remove `runAt` and observe `JobInstanceAlreadyCompleteException` in the log.
2. Make `loadPaymentsStep` fail (delete the file after staging). Read `BATCH_STEP_EXECUTION` and the exit message; confirm the file went to `data/fail`.
3. Add a `JobParametersValidator` requiring `fileName` to end with `.csv`.
4. Add a `JobExecutionDecider` that routes to a "send alert" tasklet when `skipCount > 3`.
5. Inspect the H2 and PostgreSQL metadata migrations: compare them to the Spring Batch 6.1 schema scripts and explain how a Batch upgrade should be represented by a new Flyway migration.
