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

```java
.faultTolerant()
.skip(FlatFileParseException.class)
.skip(PaymentValidationException.class)
.skipLimit(10)
.retryPolicy(retryPolicy)
```

Batch 6 uses Spring Framework 7's core retry APIs rather than the older Spring Retry library for this configuration. Retry only exceptions that are plausibly transient; validation failures generally need correction, not another attempt.

## Chunk transactions define the rollback boundary

Each chunk runs under a step transaction manager. Business writes made through resources managed by that manager can roll back with the chunk. A transaction manager for another data source does not become part of that transaction just because both beans are in the same application. Multi-resource atomicity must be designed explicitly.

With two transaction managers, use the one associated with the step's writer and qualify any service-level `@Transactional` boundary. A call to a service with the same manager and `REQUIRED` propagation can join the chunk transaction; a different manager can commit independently. Self-invocation bypasses Spring's proxy, so `@Transactional` or `@Async` on a method called via `this` will not apply.

## Listeners observe lifecycle; they do not replace the pipeline

Listeners are hooks for cross-cutting work such as metrics, audit, control totals, and notifications. Choose the narrowest lifecycle:

| Listener | Useful for |
|---|---|
| `JobExecutionListener` | Run-level setup, final notification, registry updates |
| `StepExecutionListener` | Step counts, step-level checks, exit status |
| `ChunkListener` | Per-transaction progress and chunk errors |
| Item read/process/write listeners | Observing an individual operation or error |
| `SkipListener` | Recording the specific item rejected by a skip |

Listener code may execute outside the chunk transaction, depending on the hook. If it must persist state, give it an explicit transaction and manager rather than assuming it participates in the chunk. Use `ExecutionContext` for state that must be restored on restart. The step context is appropriate for state local to a step; a job context can share selected state across steps.

The lab's `FeedStepListener` sets a more informative exit status when skips occurred, and `FeedSkipListener` logs rejected records. The project still needs a durable reject store if operational replay is a requirement.

## Asynchrony and thread safety

`@Async` moves a call onto a configured executor; it does not make the job itself transactional or guarantee that the caller receives its eventual result. Exceptions from an `@Async void` method cannot be returned to the HTTP caller, so they must be logged and surfaced through durable execution status. Thread-local values such as MDC, security context, and transaction context do not automatically cross to the worker thread.

The lab's trigger service launches jobs asynchronously, but chunk processing itself is not automatically parallel. Scaling a step introduces concurrency and affects readers, writers, transaction capacity, ordering, and restartability. Never add threads before measuring the bottleneck and checking the components' thread-safety.

## Scaling options

1. **Multi-threaded step:** process chunks concurrently when reader/writer behavior permits. Stateful readers require careful synchronization and often lose straightforward restart semantics.
2. **Parallel flows or steps:** run independent branches at the same time.
3. **Partitioning:** split the input into disjoint ranges, each with its own execution context and worker step. This can preserve restart boundaries per partition.
4. **Remote chunking:** send work to remote workers over messaging; adds operational complexity and is justified only when the workload and architecture warrant it.

First optimize query plans, indexes, chunk size, and external calls. Then select a scaling pattern based on measured constraints.

## Operations: idempotency, stop, schedule, and monitor

Restartability does not mean every external side effect is automatically safe to repeat. Idempotency means that processing the same logical input again does not create an incorrect duplicate outcome. Common techniques include unique business keys, processed-file records, moving files out of the inbox, and idempotent upserts. The lab's unique payment reference and file lifecycle illustrate two such boundaries.

Spring Batch runs jobs; a scheduler decides when to start them. Use a scheduler or orchestrator and consider distributed coordination when multiple application instances can trigger the same business work. The repository prevents simultaneous execution of the same job instance, but distinct instances can still collide on shared input or business data.

Stopping a job should be graceful: request a stop, allow the current chunk to finish where possible, and verify that the resulting execution is restartable. Monitor execution status, counts, duration, failures, and metadata growth. Batch metadata needs a retention policy in long-lived installations.

The lab's status API stores a run-key mapping in memory, so a process restart loses that lookup. The JDBC job repository retains executions. A production status endpoint should resolve from a durable execution identifier or repository query.

## Where to look and what to try

- `PaymentLoadJobConfig.loadPaymentsStep`: skip/retry policy and listeners.
- `FeedSkipListener`, `FeedStepListener`, `FeedJobListener`: lifecycle hooks.
- `AsyncConfig`, `JobTriggerService`: executor and async launch.
- `FileMoveTasklet`: staged-file lifecycle.

Exercises: lower the skip limit; test a non-skippable exception; trigger a writer failure and inspect rollback behavior; store a restartable counter in an execution context; and reason through duplicate launches with two application instances.
