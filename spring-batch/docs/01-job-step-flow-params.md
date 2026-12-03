# 01 - Jobs, Steps, Flow, Parameters, and Scopes

## Start with the concept: a job is a durable workflow

A batch job is a named workflow that performs a finite body of work. It is not simply a method that loops over rows: a real batch run may last longer than an HTTP request or process, may fail halfway through, and may need to resume without repeating already committed work. Spring Batch separates the workflow definition from each logical run and from each attempt to execute that run.

The definition is assembled from steps. A step is a boundary for work and status; it can perform one task or repeatedly process items. The job repository records executions and restart state so the framework and operators can tell what happened. Keeping these roles separate makes runs observable and gives restarts a stable identity.

```text
Job definition
  JobInstance = job name + identifying parameters (one logical input/run)
    JobExecution = one attempt; a restart creates another execution
      StepExecution = one attempt at a step; contains counts and status
      ExecutionContext = persisted key/value state used to resume work
```

The repository is the durable record behind this model. In this JDBC lab it stores the records in `BATCH_*` tables. A status API or log is not a substitute: it may be transient or incomplete, while repository metadata is the framework's history and restart basis.

The repository tracks job instances, job executions, step executions, parameters, and execution contexts. The execution context is the persisted key/value state used by restartable components; readers and writers that implement `ItemStream` participate in its open, update, and close lifecycle.

## Identity decides whether to restart or start new work

Think of a `JobInstance` as the framework's key for a logical unit of work. For a file-import job, a natural identity might include the file name and its content version. Launching the same job with the same identifying parameters means “this same logical work”; if it failed, the new execution is a restart. If it already completed, Batch normally refuses to run it again. A new identifying parameter means a new instance and therefore new work.

Non-identifying parameters describe an attempt but do not distinguish the instance. For example, a correlation label can be useful for diagnostics without changing the identity. Adding a timestamp as an identifying parameter makes every launch new, but also prevents Batch from treating a later attempt as a restart of the prior instance. Choose identity based on business meaning, not merely to suppress duplicate-instance errors.

```java
JobParameters parameters = new JobParametersBuilder()
        .addString("fileName", "payments.csv")              // identifying by default
        .addString("triggeredBy", "api", false)             // descriptive only
        .toJobParameters();
```

| Existing execution for same job + identifying parameters | Typical outcome |
|---|---|
| Completed | Refuse duplicate execution of completed instance |
| Failed or stopped | Create a new execution for the same instance; restart |
| Currently running | Refuse a concurrent execution of the same instance |
| No matching instance | Create a new instance and execution |
| Different identifying parameters | Create a different instance |

Supported parameter values include strings, numbers, dates, and date-times; custom types require a registered converter. Identifying parameters should describe the logical business input, while non-identifying parameters can carry attempt metadata such as who triggered the run.

That is why your work project puts a timestamp in the job name/params: it makes every run "new" (re-runnable) but also **gives up automatic restart** - a design trade-off, not a bug. Know which one you want.

Use a tasklet when a step represents one bounded action, such as moving a file or issuing one database operation. Use a chunk-oriented step when the unit of work is a stream of items; chunk behavior is explained in [02](02-chunk-processing-and-io.md). A step gives the job a meaningful execution boundary and records its status and counts.

In this lab, `stageFileStep` moves the input into a working directory, `loadPaymentsStep` imports records, and a final step archives or rejects the staged file. The outbox job first publishes rows and then marks them sent. That division makes the flow and the recovery behavior easier to reason about than one large method.

| Step style | Best for | Transaction boundary | Lab example |
|---|---|---|---|
| Tasklet | One bounded action, such as moving a file or issuing a database operation | A tasklet execution | File staging/archival |
| Chunk-oriented | Repeated read-process-write work over many items | One transaction per chunk | Payment loading and outbox publishing |

```java
new StepBuilder("stageFileStep", jobRepository)
        .tasklet(stageFileTasklet, transactionManager)
        .build();

new StepBuilder("loadPaymentsStep", jobRepository)
        .<Input, Output>chunk(100)
        .transactionManager(transactionManager)
        .reader(reader).processor(processor).writer(writer)
        .build();
```

Each step has a transaction manager appropriate to the resources it changes. When an application has more than one manager, select it deliberately rather than relying on an ambiguous default.

## Flow is the job's response to step outcomes

A workflow can be linear or conditional. Conditional transitions are useful when the next action depends on the preceding step's outcome, such as moving a failed input to a quarantine directory. In Spring Batch, transitions usually match an `ExitStatus` code. A transition that runs a cleanup step after a failure does not automatically mean the overall job should fail; the flow must express that outcome.

`BatchStatus` is the framework's execution state. `ExitStatus` is a code used for flow decisions and can be customized. The lab sets `COMPLETED WITH SKIPS` so an operator can distinguish a clean completion from a completion that dropped invalid items.

```java
new JobBuilder("paymentLoadJob", jobRepository)
        .start(stageFileStep)
        .next(loadPaymentsStep)
        .on("FAILED").to(failFileStep).on("*").fail()
        .from(loadPaymentsStep).on("*").to(successFileStep)
        .end()
        .build();
```

Use a `JobExecutionDecider` for programmatic decisions; use `Flow` and split flows only when the work genuinely has branches or independent paths. Parallel flows should not share mutable state or resources carelessly.

## Scopes solve the per-run configuration problem

Most Spring beans are singletons: one instance is shared for the lifetime of the application. That is right for stateless services, but dangerous for a reader that holds a file handle or needs a different filename on every run. `@StepScope` and `@JobScope` delay creation until the relevant execution exists, allowing parameters and execution context to be injected at runtime.

```java
@Bean
@StepScope
FlatFileItemReader<PaymentCsvRow> paymentReader(
        FeedProperties properties,
        @Value("#{jobParameters['fileName']}") String fileName) {
    // Build the reader for this execution's input.
}
```
Rules:
1. `@Value("#{jobParameters[...]}")` and `#{stepExecutionContext[...]}` **only work in step/job-scoped beans** (otherwise: "Unsatisfied dependency / cannot resolve").
2. Scoped beans are **proxies** created lazily. Return the **most specific type** (`FlatFileItemReader`, not `ItemReader`) or Batch may not detect it is an `ItemStream` and will not open/close/save it.
3. Per-run state (counters, file handles) belongs in step-scoped beans - singletons would leak state between runs and threads. That is why your project's `ChunkTrackingListener` is `@StepScope`.

## Launching and the lab's choices

Spring Batch does not decide when a job should run. An API, scheduler, command-line process, or orchestrator chooses when to call the launch API. The lab uses `JobOperator` and an `@Async` service so the HTTP request can return while the job runs. Async execution moves the work to another thread; the original request does not wait for the job result, and thread-local state such as security context and logging context is not automatically copied.

```java
jobOperator.start(job, parameters);
```

Spring Boot can also launch a configured job at application startup. For a service triggered explicitly by an API or scheduler, startup launching is usually disabled to avoid an unintended run on every process start. Concurrent execution of the same instance is protected by repository coordination; different instances may still compete for files, database capacity, or shared business records.

## Validate parameters and decide what `startNextInstance` means

A `JobParametersValidator` can reject missing or malformed inputs before any step runs. Use it for required parameters and business-format checks, such as requiring a CSV filename. A `JobParametersIncrementer` can produce parameters for `startNextInstance`; it is not a substitute for choosing meaningful identifying parameters. Verify incrementer behavior against the Batch 6 API when upgrading or migrating older launch code.

The lab's trigger service adds an identifying `runAt` timestamp, so each API request creates a new instance even when the filename is unchanged. This makes deliberate reprocessing possible, but a failed run cannot be restarted as the same instance unless its original identifying parameters are reused. The timestamp is a business/recovery trade-off, not merely a way to avoid a duplicate-instance error.

## 9. Infrastructure configuration in Batch 6 / Boot 4
- Boot auto-configures the JDBC job repository when it finds a `DataSource` + `PlatformTransactionManager` (`spring-boot-starter-batch-jdbc`).
- Manual alternative: `@EnableBatchProcessing` (common attributes) + `@EnableJdbcJobRepository(dataSourceRef=..., transactionManagerRef=..., tablePrefix=...)`. Declaring `@EnableBatchProcessing` makes Boot's batch auto-config back off.
- With several datasources, mark the batch one `@Primary` (lab) or annotate it `@BatchDataSource` (Boot).
- Table prefix: `spring.batch.jdbc.table-prefix=T_RBP_BATCH_` (as in your project). The tables must already exist with that prefix; Boot's initializer only creates `BATCH_*`, so teams create prefixed tables in Flyway.
- Schema init: `spring.batch.jdbc.initialize-schema=always|embedded|never`. Production: `never` + Flyway.

- `PaymentLoadJobConfig`: steps, transitions, scoped readers/tasklets, fault-tolerant step.
- `OutboxJobConfig`: separate steps for publishing and status updates.
- `JobTriggerService`: asynchronous launch and identifying parameters.
- `JobRepository`: durable metadata and the framework's execution coordination.

## Where to look and what to try

- `PaymentLoadJobConfig` and `OutboxJobConfig`: steps, transitions, scoped components, and the separation between publishing and status updates.
- `JobTriggerService`: asynchronous launch and the identifying parameters used by this lab.
- `JobRepository`: durable metadata and execution coordination.

Exercises: inspect job/step metadata; compare reruns with the same and different identifying parameters; add a `JobParametersValidator` requiring a `.csv` filename; then add a decider that routes to an alert tasklet when the skip count exceeds a threshold.
