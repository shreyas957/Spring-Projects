# 02 - Chunk Processing and Readers / Processors / Writers

## 1. The chunk loop (the core algorithm)

```
begin transaction
   repeat chunkSize times:
        item = reader.read()          // null => no more input
        out  = processor.process(item) // null => filtered
        collect out
   writer.write(allCollectedItems)    // ONE call per chunk
   save ExecutionContext, update StepExecution counts
commit
```
- **One transaction per chunk**, not per item and not per step. A failure rolls back the current chunk only; committed chunks stay.
- Read and process are **item by item**; write is **per chunk** (this is why `JdbcBatchItemWriter` can send a JDBC batch).
- **Chunk size** = commit interval. Too small: many commits and metadata updates. Too big: big transactions, memory, long rollbacks, big re-processing after failure. Start at 100-1000, then measure. Lab: `lab.feed.chunk-size`.
- Batch 6 ships a new chunk-step implementation (the old one is gone), built on Spring Framework 7 retry. The builder API you write is the same shape.

## 2. Interfaces (Batch 6 packages: `org.springframework.batch.infrastructure.item.*`)

```java
interface ItemReader<T>    { T read() throws Exception; }                     // null = end
interface ItemProcessor<I,O>{ O process(I item) throws Exception; }           // null = filter
interface ItemWriter<T>    { void write(Chunk<? extends T> chunk) throws Exception; }
interface ItemStream { void open(ExecutionContext c); void update(ExecutionContext c); void close(); }
```
**ItemStream** = lifecycle + restart state. Readers/writers that hold resources (files, cursors) implement it. On restart, `open()` receives the saved context and **skips ahead** (e.g. `FlatFileItemReader` stores `<name>.read.count`). That is why every stateful reader needs a **unique `name`**, and why `saveState(false)` is required for multi-threaded steps.

## 3. FlatFileItemReader (your P3 item)

Pipeline per line: `Resource` -> `LineMapper` = `LineTokenizer` (line -> `FieldSet`) + `FieldSetMapper` (`FieldSet` -> object).

```java
new FlatFileItemReaderBuilder<Row>()
    .name("reader")
    .resource(new FileSystemResource(path))
    .linesToSkip(1)                                   // header
    .delimited().delimiter(",").names("a","b","c")    // DelimitedLineTokenizer
    .targetType(Row.class)                            // BeanWrapperFieldSetMapper
    .build();
```
**Delimited vs fixed width**

```java
// Fixed width: columns by position (1-based, inclusive)
.fixedLength().columns(new Range(1,8), new Range(9,20), new Range(21,30)).names("id","name","amount")
```
- `DefaultLineMapper` is what `delimited()/fixedLength()` build for you; `DefaultLineMapper` + custom `FieldSetMapper` gives full control (e.g. `fs.readBigDecimal("amount")`, `fs.readDate("d","yyyyMMdd")`).
- `strict(true)` (default): missing file = step fails. `strict(false)` = empty input.
- Field-count mismatch / conversion error => `FlatFileParseException` (carries line number + raw line) - the usual **skippable** exception (lab: row `PAY-0004`).
- **Header / trailer handling**:
  - Skip lines: `linesToSkip(n)`, inspect them with `skippedLinesCallback(LineCallback)`.
  - Comments: `comments("#")`.
  - Trailer record with a control total: use `PatternMatchingCompositeLineMapper` (different tokenizer/mapper per line prefix) or read the trailer in a `StepExecutionListener.beforeStep` and compare against the final `writeCount` in `afterStep`.
  - Writing files: `FlatFileItemWriter` has `headerCallback` / `footerCallback`.
- Quoted fields: `.quoteCharacter('"')` on the tokenizer.
- Encoding: `.encoding("UTF-8")`. Other readers: `StaxEventItemReader` (XML), `JsonItemReader`, `MultiResourceItemReader` (many files).

## 4. Processors
| Return | Meaning | Counted as |
|---|---|---|
| object | pass to writer | `processSkip` no, `writeCount` yes |
| `null` | **filter** this item | `filterCount` |
| throw skippable exception | **skip** | `skipCount` (+ `SkipListener`) |
| throw other exception | step fails | - |

- Chain processors: `CompositeItemProcessor` (validate -> enrich -> map). Validation helper: `ValidatingItemProcessor` + `Validator` (`BeanValidatingItemProcessor` for Jakarta annotations) - the lab validates manually to keep the exception type under our control. Separate from this lab, your work project notes mention an internal `BeanValidator` starter and a `json-schema-validator` module exclusion; treat those as project-specific and inspect their dependency graph before changing exclusions.
- Processors must be **idempotent**: with fault tolerance (rollback + re-process), an item can be processed more than once. No external side effects (emails, REST POSTs) in a processor.

## 5. Database readers

| Reader | How | Use when |
|---|---|---|
| `JdbcCursorItemReader` | one open `ResultSet`, streams rows | large reads, single thread, **needs a connection held for the whole step** |
| `JdbcPagingItemReader` | repeated queries "page N" (`sortKeys` mandatory) | thread-safe, restart-friendly, no long-held cursor |
| `JpaPagingItemReader` / `RepositoryItemReader` | same idea via JPA / Spring Data | you already have entities/repositories (lab: `newPaymentReader`) |

```java
new JdbcPagingItemReaderBuilder<Payment>()
    .name("pagingReader").dataSource(ds).pageSize(100)
    .selectClause("select payment_ref, amount").fromClause("from payments").whereClause("where status = :s")
    .sortKeys(Map.of("payment_ref", Order.ASCENDING)).parameterValues(Map.of("s", "NEW"))
    .rowMapper(new BeanPropertyRowMapper<>(Payment.class)).build();
```
**The paging trap (lab `OutboxJobConfig`):** if the step changes the data the query filters on, later pages shift and rows are silently missed. Fixes: separate the status update into a later step (lab), use a cursor reader, or keep reading "page 0" with a "status = NEW" filter that shrinks.
Always set a **stable, unique sort**; keep `pageSize == chunkSize`.

## 6. Writers
- **`JdbcBatchItemWriter`**: named-parameter SQL, executes as a **JDBC batch** per chunk. `.beanMapped()` (getters!) or `.columnMapped()` (Map items) or `.itemSqlParameterSourceProvider(...)`. `assertUpdates(true)` fails if a row count is 0 (catches lost updates). Faster than JPA for pure inserts.
- **`JpaItemWriter`**: `persist` (`usePersist(true)`, new entities with assigned ids) or `merge` (default; extra SELECTs). Calls `flush()` at chunk end. Pair with `hibernate.jdbc.batch_size` + `order_inserts` for real batching. Identity (auto-increment) ids **disable** Hibernate insert batching; sequences with `allocationSize` keep it.
- `RepositoryItemWriter` (calls `repository.save`), `FlatFileItemWriter`, `JsonFileItemWriter`, `KafkaItemWriter`...
- **`CompositeItemWriter`** writes to all delegates (lab). **`ClassifierCompositeItemWriter`** routes each item to one delegate by a classifier (e.g. by currency).
- Writers see the **whole chunk** at once. If a write fails, the framework cannot know which item caused it => "scan mode" (see 03).

## 7. JDBC / JPA in the same transaction
Lab: `JpaTransactionManager` (primary) on `feedDataSource` lets JPA writers **and** JDBC writers/tasklets on that datasource share the transaction. A writer on the *other* datasource is **not** covered (no XA).

## 8. Cheat table: which exception does what

| Where | Typical exception | Default | Lab config |
|---|---|---|---|
| reader | `FlatFileParseException` | fails step | skip |
| processor | validation / lookup | fails step | skip (+ `null` for filter) |
| writer | constraint violation | fails step | not skipped (fails the step) |
| infrastructure | deadlock / timeout (`TransientDataAccessException`) | fails step | retry 3x |

## Exercises
1. Set `chunk-size=1` and `=100`; compare log timing and `commitCount` (step listener log).
2. Add a **fixed-width** variant of the file and a second reader bean; load it with a new job parameter `format=fixed`.
3. Replace `RepositoryItemReader` with `JdbcPagingItemReader`; then *reproduce* the paging trap by making the writer flip `status` in the same step. Count what is lost.
4. Switch `paymentWriter` from `JpaItemWriter` to `JdbcBatchItemWriter`; compare number of statements (enable `spring.jpa.show-sql` or P6Spy-like logging).
5. Add a trailer line `TRAILER,5` and verify it against `writeCount` in `afterStep` (fail the step on mismatch).
