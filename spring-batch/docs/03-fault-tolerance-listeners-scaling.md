# 03 - Fault Tolerance, Transactions, Listeners, Scaling, and Operations

## Start with the concept: failures have different meanings

A production batch job must distinguish expected bad data from temporary infrastructure trouble and from a condition that makes continuing unsafe. Treating every exception the same either stops too often or silently loses records. Spring Batch provides different mechanisms because each has a different recovery meaning:

| Mechanism | Meaning | Example |
|---|---|---|
| Filter | The item is valid but not part of this output | Ignore a supported-but-unwanted currency |
| Skip | This item is invalid; continue with later items | Malformed CSV row |
| Retry | The failure may be temporary; try the operation again | Transient database error |
| Restart | The execution stopped; resume the same logical work later | Process crash after several committed chunks |

These policies should be narrow and explicit. A broad “skip all exceptions” policy can turn a broken job into a successful-looking run with missing data. Record rejected items when the business needs to investigate or replay them.

## How rollback and skip interact

Reads and processing happen item by item, but writers receive a whole chunk. If a writer fails, the framework may need to roll back the chunk and inspect/retry items individually (“scan mode”) to identify a skippable record. That can mean additional processing and transactions. Processors should therefore be repeatable and side-effect-free, and writers should enforce idempotency where repeated writes are possible.

A skip limit bounds tolerated bad input. Exceeding it fails the step instead of continuing indefinitely. Skip counts and listener callbacks make the outcome visible, but they do not automatically preserve rejected business data.

Read skips discard an item that could not be produced, while process skips reject an item after it was read. A write skip is more involved because the writer receives a chunk: rollback and item-level scanning may be needed to identify the failing output. In every case, persist rejected input separately when it must be investigated or replayed; a skip count is not a reject store.

```java
.faultTolerant()
.skip(FlatFileParseException.class)
.skip(PaymentValidationException.class)
.skipLimit(10)
.retryPolicy(retryPolicy)
```
- `skipPolicy` returning `true` = "keep going" (your project uses a custom policy keyed on `ControlFileSkipException`). Built-in: `LimitCheckingExceptionHierarchySkipPolicy`, `AlwaysSkipItemSkipPolicy`, `NeverSkipItemSkipPolicy`.
- Exceeding `skipLimit` => `SkipLimitExceededException` => step FAILED.
- Batch 6 retry = **Spring Framework 7 core retry** (`org.springframework.core.retry.RetryPolicy`), not the old Spring Retry library. Backoff / delay is part of the policy.

Listener code may execute outside the chunk transaction, depending on the hook. If it must persist state, give it an explicit transaction and manager rather than assuming it participates in the chunk. Use `ExecutionContext` for state that must be restored on restart. The step context is appropriate for state local to a step; a job context can share selected state across steps.

## 3. Listener catalogue (which one for what)
| Listener | Hooks | Typical use |
|---|---|---|
| `JobExecutionListener` | `beforeJob`, `afterJob` | notifications, run registry, cleanup (runs even on FAILED) |
| `StepExecutionListener` | `beforeStep`, `afterStep` (can **change ExitStatus**) | counters, control-total checks, "completed with skips" |
| `ChunkListener` | `beforeChunk(Chunk)`, `afterChunk(Chunk)`, `onChunkError` | per-chunk progress/metrics (your `ChunkTrackingListener`) |
| `ItemReadListener` | before/after/`onReadError` | log raw failures |
| `ItemProcessListener` | before/after/`onProcessError` | log item + error |
| `ItemWriteListener` | before/after/`onWriteError` | audit |
| `SkipListener` | `onSkipInRead/Process/Write` | write rejects (lab `FeedSkipListener`) |

Register with `.listener(...)` on the job/step builder, or annotate methods (`@BeforeStep`, `@AfterChunk`...). Your map mentions `@AfterStep`; your `ControlFileListener.afterStep` is `@Transactional` with a named transaction manager: listener code runs **outside** the chunk transaction, so it needs its own.
Counters across steps: put them in the **ExecutionContext** (`stepExecution.getExecutionContext().putLong(...)`) - it is persisted at each commit; use `JobExecution`'s context to share between steps (promote with `ExecutionContextPromotionListener`).

`@Async` moves a call onto a configured executor; it does not make the job itself transactional or guarantee that the caller receives its eventual result. Exceptions from an `@Async void` method cannot be returned to the HTTP caller, so they must be logged and surfaced through durable execution status. Thread-local values such as MDC, security context, and transaction context do not automatically cross to the worker thread.

The lab's trigger service launches jobs asynchronously, but chunk processing itself is not automatically parallel. Scaling a step introduces concurrency and affects readers, writers, transaction capacity, ordering, and restartability. Never add threads before measuring the bottleneck and checking the components' thread-safety.

## Scaling options

1. **Multi-threaded step:** process chunks concurrently when reader/writer behavior permits. Stateful readers require careful synchronization and often lose straightforward restart semantics.
2. **Parallel flows or steps:** run independent branches at the same time.
3. **Partitioning:** split the input into disjoint ranges, each with its own execution context and worker step. This can preserve restart boundaries per partition.
4. **Remote chunking:** send work to remote workers over messaging; adds operational complexity and is justified only when the workload and architecture warrant it.

First optimize query plans, indexes, chunk size, and external calls. Then select a scaling pattern based on measured constraints.

For a multi-threaded step, verify the reader and writer's concurrency and restart guarantees before enabling it. For example, a stateful flat-file reader is not made safe for concurrent calls merely by adding an executor; synchronization can serialize access but does not automatically preserve the semantics you need. `saveState(false)` avoids shared checkpoint state in some designs but also gives up reader restart state, so use it only as part of an explicit recovery plan.

## Operations: idempotency, stop, schedule, and monitor

Restartability does not mean every external side effect is automatically safe to repeat. Idempotency means that processing the same logical input again does not create an incorrect duplicate outcome. Common techniques include unique business keys, processed-file records, moving files out of the inbox, and idempotent upserts. The lab's unique payment reference and file lifecycle illustrate two such boundaries.

Spring Batch runs jobs; a scheduler decides when to start them. Use a scheduler or orchestrator and consider distributed coordination when multiple application instances can trigger the same business work. The repository prevents simultaneous execution of the same job instance, but distinct instances can still collide on shared input or business data.

Stopping a job should be graceful: request a stop, allow the current chunk to finish where possible, and verify that the resulting execution is restartable. Monitor execution status, counts, duration, failures, and metadata growth. Batch metadata needs a retention policy in long-lived installations.

Batch 6's `JobOperator` provides operational methods for starting and managing executions; consult the exact release API for stop, restart, and recovery behavior. A completed step is not normally rerun on restart unless its configuration explicitly allows it. Micrometer metrics and, where supported, framework events complement logs and repository history; none replace retaining enough execution metadata to diagnose a specific run.

The lab's status API stores a run-key mapping in memory, so a process restart loses that lookup. The JDBC job repository retains executions. A production status endpoint should resolve from a durable execution identifier or repository query.

## Where to look and what to try

- `PaymentLoadJobConfig.loadPaymentsStep`: skip/retry policy and listeners.
- `FeedSkipListener`, `FeedStepListener`, `FeedJobListener`: lifecycle hooks.
- `AsyncConfig`, `JobTriggerService`: executor and async launch.
- `FileMoveTasklet`: staged-file lifecycle.

Exercises: lower the skip limit; test a non-skippable exception; trigger a writer failure and inspect rollback behavior; store a restartable counter in an execution context; and reason through duplicate launches with two application instances.
