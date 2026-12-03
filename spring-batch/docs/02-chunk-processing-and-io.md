# 02 - Chunk Processing, Readers, Processors, and Writers

## Start with the concept: bounded work, not one giant transaction

Batch inputs can contain thousands or millions of records. Holding the entire file and all database changes in one transaction would consume memory, hold locks for too long, and make recovery expensive. Chunk processing divides the stream into bounded groups. The framework reads and processes items individually, writes the accepted outputs together, and commits the group as a unit.

If a later chunk fails, previously committed chunks remain durable; the current chunk is rolled back according to the transaction manager. The chunk size is therefore both a throughput and a recovery decision: very small chunks pay more transaction and metadata overhead, while very large chunks increase memory use and the amount of work that may need to be retried.

```text
begin chunk transaction
  read items one at a time
  process items one at a time
  collect outputs (a null output is filtered)
  write the outputs as a chunk
  update execution state and counts
commit
```

The lab's `lab.feed.chunk-size` controls the load step's commit interval. Tune it by measuring database behavior, record size, failure cost, and concurrency rather than copying a universal number.

## The reader/processor/writer roles are deliberately separate

- **Reader:** obtains the next input item. Returning `null` signals end of input.
- **Processor:** transforms, validates, enriches, or filters one item. Returning `null` means the item is intentionally excluded.
- **Writer:** persists or publishes a group of transformed items. It receives the chunk, not a series of independent write calls.

This separation makes each part easier to test and lets Batch manage repetition, transaction boundaries, counts, and restart state around the pipeline. It also makes side effects in the processor risky: under rollback or retry, the same item may be processed again.

In Batch 6, item APIs live under `org.springframework.batch.infrastructure.item.*`; when an older `org.springframework.batch.item.*` import does not resolve, check the current API rather than adding an older artifact.

```java
ItemReader<Input> reader;                  // read() returns next item or null
ItemProcessor<Input, Output> processor;    // process() returns output or null
ItemWriter<Output> writer;                 // write(Chunk<? extends Output>)
```

## 3. FlatFileItemReader (your P3 item)

An `ItemStream` participates in open/update/close lifecycle and can save the reader's progress in the `ExecutionContext`. On restart, the reader uses that state to continue from a safe point. A reader needs a stable, unique `name` because its persisted state is keyed by its name. Restart behavior is only meaningful if the input itself is stable too: replacing a file in place while reusing the same job identity can make the saved position refer to different data.

```java
new FlatFileItemReaderBuilder<PaymentCsvRow>()
        .name("paymentReader")
        .resource(new FileSystemResource(path))
        .linesToSkip(1)
        .delimited().delimiter(",")
        .names("paymentRef", "customerId", "amount", "currency", "valueDate")
        .targetType(PaymentCsvRow.class)
        .strict(true)
        .build();
```

Step-scoped readers can be constructed for a job parameter such as the filename. Stateful readers should generally remain single-threaded unless the chosen reader's thread-safety and restart semantics are explicitly understood.

## File formats are mapping pipelines

A flat-file reader turns each line into a domain input object. A line mapper coordinates tokenization and field mapping: a tokenizer splits a line into fields, then a mapper converts those fields into an object. Delimited formats split by separator; fixed-width formats split by character positions. The format is a contract, so encoding, headers, quoting, date formats, and malformed records deserve explicit handling.

The lab's CSV uses a header and a delimited tokenizer. For a fixed-width feed, define column ranges. For irregular records or trailer totals, use a custom line mapper or dedicated reader logic rather than pretending every line has the same shape. A strict reader fails on a missing file; a non-strict reader can treat a missing file as empty input, which is only correct if that matches the business contract.

Malformed fields commonly produce a `FlatFileParseException` containing line number and source text. That exception can be classified as skippable, but the decision to skip a bad record is a business/data-quality policy, not just a parsing convenience.

`FlatFileItemReaderBuilder` can also configure encoding, comments, quoted delimiters, and callbacks for skipped header lines. For multiple record layouts, use a pattern-matching line mapper or a custom mapper; for XML, JSON, or multiple input files, use the corresponding reader rather than forcing those formats through a CSV tokenizer. A trailer control total should be read and compared with the relevant business count explicitly.

## Processing and writing have distinct meanings

An accepted processor output is passed to the writer. Returning `null` means “valid but not relevant to this output”; it contributes to filtering, not skipping. Throwing an exception indicates a problem; whether the step skips, retries, or fails depends on the fault-tolerance policy described in [03](03-fault-tolerance-listeners-scaling.md).

Keep processors deterministic and free of irreversible external side effects. If a processor sends a message and the chunk later rolls back, a retry can send it twice. Put external effects behind idempotent writes, an outbox, or a separately designed delivery step.

When a writer rejects a whole chunk and the exception is configured as skippable, Batch may roll back and reprocess items to isolate the offending record (often called scan mode). This can invoke processing more than once and add rollback/transaction work, so processors must be repeatable and side-effect-free.

Writer choice reflects persistence needs:

| Writer | Best fit | Important consideration |
|---|---|---|
| `JdbcBatchItemWriter` | Direct SQL with efficient JDBC batches | Use the data source managed by the step transaction |
| `JpaItemWriter` | Writing managed domain entities through JPA | `persist` and `merge` have different semantics and costs |
| `RepositoryItemWriter` | Reusing a Spring Data repository | Confirm the repository call and flush behavior for the workload |
| `FlatFileItemWriter` | Producing a file | Define encoding, restart behavior, and whether output is appendable |
| `CompositeItemWriter` | Sending the same chunk to multiple delegates | All delegates need compatible transaction/retry behavior |

The load job uses `JpaItemWriter` to persist payments. The outbox job uses JDBC batching for outbox rows and updates payment status in a later step.

- Chain processors: `CompositeItemProcessor` (validate -> enrich -> map). Validation helper: `ValidatingItemProcessor` + `Validator` (`BeanValidatingItemProcessor` for Jakarta annotations) - the lab validates manually to keep the exception type under our control. Note in your project: `rbp-boot-starter-base-fcs` brings `BeanValidator` and `json-schema-validator` has a **module exclusion** in the job pom - exclusions usually exist to resolve version clashes; do not remove them blindly.
- Processors must be **idempotent**: with fault tolerance (rollback + re-process), an item can be processed more than once. No external side effects (emails, REST POSTs) in a processor.

A cursor reader holds a result set/connection while it streams rows, which can suit large sequential reads but affects connection usage and concurrency. A paging reader issues repeated queries and needs a stable unique sort order so records are not duplicated or skipped between pages. JPA and repository readers offer similar paging approaches at a higher abstraction level.

`JdbcCursorItemReader` is generally a sequential, long-lived cursor; `JdbcPagingItemReader` performs repeated ordered queries and needs stable sort keys. JPA and Spring Data repository readers provide analogous abstractions. Choose based on measured query behavior, connection limits, restart requirements, and whether the reader is safe for the intended concurrency; do not assume that a reader is thread-safe because it pages.

The subtle risk is changing the result set while paging through it. If page 0 is read, the job updates those rows so they no longer match the filter, and then asks for page 1 using an offset, the remaining rows may have shifted toward page 0. Some can be missed. The lab avoids this by marking payments sent in a separate step after publishing. Other designs include keyset-based partitioning, an immutable input set, or a cursor where appropriate.

Do not assume `pageSize == chunkSize` solves the changing-result-set problem. Stable ordering and a stable query result during the read phase are the key requirements.

## Transaction boundaries and tuning

The step's transaction manager must control the data source used by the writer for rollback to cover business writes. In the lab, JPA and JDBC operations use the feed database under the selected transaction manager. A second data source is not automatically part of the same transaction; coordinating multiple databases atomically requires a deliberate distributed transaction design or, more commonly, an outbox/compensation strategy.

The main tuning levers are chunk size, reader strategy, SQL/index design, connection pool capacity, and measured concurrency. Measure end-to-end throughput and failure behavior; a fast path that cannot restart safely is usually not a production improvement.

## Where to look and what to try

- `PaymentLoadJobConfig.paymentReader`: step-scoped file reader and restart name.
- `PaymentProcessor`: validation, enrichment, and filtering.
- `OutboxJobConfig`: paging reader, chunk writer, and status-update step.

Exercises: compare chunk sizes and commit counts; add a fixed-width reader; reproduce the paging trap in a test; compare JDBC and JPA write behavior; and verify a trailer total against the processed business count.


## Exception handling quick reference

| Failure point | Typical exception | Usual default | Lab policy |
|---|---|---|---|
| Reader | `FlatFileParseException` | Fail the step | Skip malformed rows |
| Processor | Validation or customer lookup exception | Fail the step | Skip selected invalid items; return `null` for intentional filtering |
| Writer | Constraint violation | Fail the step | Fail; do not silently discard a failed write |
| Infrastructure | Transient database/deadlock error | Fail unless configured otherwise | Retry only configured transient failures |

These are examples, not universal classifications: exception types and retryability depend on the reader, writer, and business policy. A writer failure may cause rollback and item-by-item scan/retry to identify a skippable item; see [03](03-fault-tolerance-listeners-scaling.md).
