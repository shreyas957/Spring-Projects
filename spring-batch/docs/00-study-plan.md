# 00 - Study Plan and Topic Map

## Learning map

| Area | Concepts | Notes | Lab entry points |
|---|---|---|---|
| Spring Batch core | Jobs, steps, job identity, restart, flow, scopes | [01](01-job-step-flow-params.md) | `batch/config/PaymentLoadJobConfig`, `service/JobTriggerService` |
| Item processing | Chunk transactions, readers, processors, writers, restart state | [02](02-chunk-processing-and-io.md) | `PaymentLoadJobConfig`, `PaymentProcessor`, `OutboxJobConfig` |
| Reliability | Skip, retry, rollback, listeners, idempotency, graceful stop | [03](03-fault-tolerance-listeners-scaling.md) | `batch/listener`, `FileMoveTasklet` |
| Persistence | JPA/JDBC, data sources, transaction managers, Flyway, HikariCP | [04](04-data-persistence-datasources.md) | `config/DataSourceConfig`, `db/migration`, `OutboxJobConfig` |
| Boot application | Auto-configuration, configuration, profiles, secrets, Actuator, logging | [05](05-spring-boot-core.md) | `application*.properties`, `FeedProperties`, `logback-spring.xml` |
| Application engineering | REST, validation, libraries, Gradle, tests, static analysis | [06](06-api-libs-engineering.md) | `web`, `PaymentMapper`, `build.gradle.kts`, `src/test` |
| Version awareness | Boot 4 / Batch 6 changes, common errors, review | [07](07-boot4-batch6-delta-and-cheatsheet.md) | The whole lab |

## Suggested sessions

| Session | Study | Practice | Check your understanding |
|---|---|---|---|
| 1 | 01: job model and identity | Run a load; inspect its execution and step results | Explain the difference between a job definition, instance, and execution |
| 2 | 01: flow and scopes | Run the same identifying parameters twice; inspect late-bound beans | Explain how a restart differs from a new business run |
| 3 | 02: chunk processing | Change `lab.feed.chunk-size`; inspect counts and logs | Describe what is committed together and what a rollback affects |
| 4 | 02: readers and writers | Compare the file reader and outbox paging reader | Explain reader state and why paging needs a stable sort |
| 5 | 03: fault tolerance | Change the skip limit and test malformed input | Distinguish filtering, skipping, retrying, and restarting |
| 6 | 03: operations | Trace the file lifecycle and reason about duplicate launches | Describe the idempotency boundary and what must survive a restart |
| 7 | 04: persistence | Run with PostgreSQL and inspect migration history | Explain which database and transaction manager each component uses |
| 8 | 05: configuration | Override a setting with a profile, environment variable, and argument | Explain configuration precedence and where secrets belong |
| 9 | 06: API and testing | Call the endpoints and run the test suite | Explain the API contract and what each test level proves |
| 10 | 07: consolidate | Use the quiz and reference sheet | Explain a complete job execution without relying on code keywords |

## Exercises beyond the core lab

These are optional design exercises, not dependencies the lab needs in order to run:

| Topic | Exercise | Completion check |
|---|---|---|
| Fixed-width files | Add a second input format and select it with a job parameter | Correct parsing and tests for both formats |
| Trailer totals | Validate a file trailer against processed business records | A mismatch fails visibly and is covered by a test |
| Partitioning | Divide a large input into independent, restartable ranges | Each partition has isolated state and produces no duplicate writes |
| Scheduling | Trigger a job with a scheduler or external orchestrator | Concurrent application instances cannot accidentally duplicate work |
| PostgreSQL testing | Run an integration test against PostgreSQL using Testcontainers | The test verifies vendor-specific behavior, not just H2 compatibility |
| Security | Protect job trigger and status endpoints | Allowed and denied requests are both tested |
| Secrets | Load database credentials from an external secret provider | No plaintext key or credential is stored in source control |
| Rule evaluation | Apply a trusted, versioned business rule in a processor | A restart uses the same rule version as the original execution |

## Questions to be able to answer

1. Which parameters define a logical job instance, and which only describe an attempt?
2. What state does a reader save so it can continue after a restart?
3. Which work is atomic in a chunk, and what happens if a later chunk fails?
4. Why are an invalid item and an irrelevant item handled differently?
5. Why can a paging reader skip rows if the job changes the query's filter?
6. What makes a job safe to retry after an application crash?
7. Which transaction manager controls a step's business writes?
8. What does the job repository remember that the application status registry does not?
9. Which configuration belongs in source control, and which must be supplied at runtime?
10. Which version-specific APIs in this lab differ from the code you see in Boot 3 / Batch 5?
