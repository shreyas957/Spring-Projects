# 03 - Fault Tolerance, Listeners, Transactions, Async, Scaling, Operations

## 1. Three tools, three meanings
| Tool | Question it answers | Effect |
|---|---|---|
| **Filter** (`return null`) | "This item is fine but not for us" | not an error; counted in `filterCount` |
| **Skip** | "This item is bad; carry on without it" | item dropped, `skipCount++`, `SkipListener` called, step continues (until `skipLimit`) |
| **Retry** | "This failed, maybe temporarily; try again" | same item re-attempted, then escalates to skip or failure |
| (**Restart**) | "The whole run died; continue later" | new JobExecution of the same JobInstance, resumes from the last commit |

```java
.faultTolerant()
.skip(FlatFileParseException.class).skipLimit(10)         // or .skipPolicy(...)
.retryPolicy(RetryPolicy.builder().maxRetries(3).includes(Set.of(TransientDataAccessException.class)).build())
.noRollback(ValidationException.class)                    // do not roll back chunk for this exception
```
- `skipPolicy` returning `true` = "keep going". A custom policy keyed on a control-file exception is a work-project example, not part of this lab. Built-in policies include `LimitCheckingExceptionHierarchySkipPolicy`, `AlwaysSkipItemSkipPolicy`, and `NeverSkipItemSkipPolicy`.
- Exceeding `skipLimit` => `SkipLimitExceededException` => step FAILED.
- Batch 6 retry = **Spring Framework 7 core retry** (`org.springframework.core.retry.RetryPolicy`), not the old Spring Retry library. Backoff / delay is part of the policy.

## 2. Skips and rollbacks in detail (important, often misunderstood)
- **Read skip**: item is simply not produced; no rollback.
- **Process skip**: the item is dropped; depending on implementation the chunk may be re-processed. => processors must be idempotent.
- **Write skip / scan mode**: the writer gets a whole chunk, so on failure the chunk is **rolled back and re-attempted one item per transaction** ("scan") to find the culprit. `processorNonTransactional()` caches processor output during scanning when processing is expensive and safe to reuse. Expect extra transactions and extra `rollbackCount` after a write failure.
- A skip never silently loses data: it is recorded in `skipCount` and reported to `SkipListener`. **You** must persist rejects (file/table) if the business needs them.

## 3. Listener catalogue (which one for what)
| Listener | Hooks | Typical use |
|---|---|---|
| `JobExecutionListener` | `beforeJob`, `afterJob` | notifications, run registry, cleanup (runs even on FAILED) |
| `StepExecutionListener` | `beforeStep`, `afterStep` (can **change ExitStatus**) | counters, control-total checks, "completed with skips" |
| `ChunkListener` | `beforeChunk(Chunk)`, `afterChunk(Chunk)`, `onChunkError` | per-chunk progress/metrics |
| `ItemReadListener` | before/after/`onReadError` | log raw failures |
| `ItemProcessListener` | before/after/`onProcessError` | log item + error |
| `ItemWriteListener` | before/after/`onWriteError` | audit |
| `SkipListener` | `onSkipInRead/Process/Write` | write rejects (lab `FeedSkipListener`) |

Register with `.listener(...)` on the job/step builder, or annotate methods (`@BeforeStep`, `@AfterChunk`...). Your map mentions `@AfterStep`; your `ControlFileListener.afterStep` is `@Transactional` with a named transaction manager: listener code runs **outside** the chunk transaction, so it needs its own.
Counters across steps: put them in the **ExecutionContext** (`stepExecution.getExecutionContext().putLong(...)`) - it is persisted at each commit; use `JobExecution`'s context to share between steps (promote with `ExecutionContextPromotionListener`). The lab's `FeedStepListener` demonstrates exit-status/count handling.

## 4. Transactions and multiple transaction managers
- Every step is bound to **one** `PlatformTransactionManager`. Reader, processor, writer and the repository's metadata updates all take part in it (metadata uses the Job repository's own transaction handling).
- Rule: the step's manager must manage the datasource **your writer uses**. Otherwise writes happen "outside" the chunk transaction and are **not rolled back**.
- With two managers, give the step the right one explicitly (`.transactionManager(tm)`), and use `@Transactional("name")` / `transactionManager = "..."` elsewhere. `@EnableTransactionManagement` activates `@Transactional` processing (Boot does it for you; you see it in older code).
- `@Transactional` on a listener / service called from a step: propagation `REQUIRED` joins the chunk transaction **only if it is the same manager**; a different manager starts an independent transaction (lab `CustomerLookupService`).
- Self-invocation (`this.method()`) bypasses the proxy: `@Transactional` and `@Async` silently do nothing.

## 5. Async execution and threads
- `@EnableAsync` + `@Async("pool")` => method runs on a pool thread, returns immediately. Provide a named, bounded pool (lab `AsyncConfig`).
- Inside `@Async void` nobody catches exceptions: always `try/catch + log` (lab `JobTriggerService.run`).
- Thread-bound state (MDC, `SecurityContext`, `TransactionSynchronization`) is **not** inherited. Copy MDC with a `TaskDecorator` if you want correlation IDs in batch logs.
- Never share mutable singleton state across job runs; use `@StepScope`.

## 6. Scaling out (know the vocabulary; use only when measured)
1. **Multi-threaded step**: `.taskExecutor(executor)` on the chunk step; readers must be thread-safe (paging readers are; `FlatFileItemReader` is not => `SynchronizedItemStreamReader`), set `saveState(false)`, you lose restartability. Simple, often enough.
2. **Parallel steps**: `Flow` + `.split(taskExecutor)` runs independent flows concurrently.
3. **Partitioning**: split the data into partitions (e.g. id ranges); a `Partitioner` creates one `ExecutionContext` per partition; each runs a worker step (local threads or remote). Restartable per partition.
4. **Remote chunking**: manager reads, workers process/write via messaging (Kafka/AMQP). Use only for CPU-heavy processing.
Order to try: fix chunk size/SQL -> multi-thread -> partition -> remote.

## 7. Operations
- **Idempotency**: running the same file twice must not double-insert. Techniques: unique business key + reject duplicates (lab: `payment_ref` primary key), "processed files" table, move files out of the inbox (lab), upsert (`INSERT ... ON CONFLICT`/`MERGE`).
- **Stop / graceful shutdown**: `jobOperator.stop(execution)` sets STOPPING; the step stops after the current chunk (Batch 6 also propagates interruption to running steps). `STOPPED` executions are restartable. Check how your app handles `SIGTERM` (`server.shutdown=graceful`, `spring.lifecycle.timeout-per-shutdown-phase`).
- **Restart**: `jobOperator.restart(execution)`; a step that is `COMPLETED` is not re-run unless `allowStartIfComplete(true)`; `startLimit(n)` caps attempts. Batch 6 adds `recover` for executions left in STARTED after a crash.
- **Scheduling**: Batch does not schedule. Options: `@Scheduled(cron=...)`, Quartz, Kubernetes CronJob, enterprise schedulers. Multiple app instances => use a distributed lock (ShedLock) or the repository's "already running" check, otherwise the job runs N times.
- **Monitoring**: Micrometer metrics are on by default (`spring.batch.job`, `spring.batch.step`, `spring.batch.item.read` ...) and visible via Actuator `/actuator/metrics`; Batch 6 adds **JFR events**. Log with a correlation key (job execution id).
- **Metadata growth**: `BATCH_*` tables grow forever; add a purge job/retention policy.

## Exercises
1. Lower `lab.feed.skip-limit` to 2: observe `SkipLimitExceededException`, FAILED step, file in `data/fail`. Then restart the job (new `JobExecution`) after fixing the file - what does the reader do?
2. Make `PaymentProcessor` throw `IllegalStateException` for one row: what changes? (Not skippable => step fails.)
3. Add a unique-key violation (two identical `paymentRef`s) and watch scan mode via `rollbackCount`.
4. Implement a `ChunkListener` that logs progress every chunk; keep a counter in the `ExecutionContext`.
5. Add `@Scheduled(cron = "0 */5 * * * *")` that launches `outboxJob`; then think what happens with 2 instances.

The lab's status API is intentionally small: it records a run key in an in-memory registry when `beforeJob` runs. Polling immediately after a 202 can therefore briefly return 404, and a process restart loses this lookup even though the JDBC JobRepository retains execution history. A production status endpoint should resolve by a persisted execution/instance identifier.
