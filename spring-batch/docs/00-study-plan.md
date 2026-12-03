# 00 - Study Plan and Topic Map

Goal: understand every technology in your project's "learning map" (Spring Batch first, then the stack around it) on **Spring Boot 4.2.0 / Spring Framework 7 / Spring Batch 6.x**.

**Method (your style):** read the note -> open the matching code in this lab -> run it -> do the exercise. One project, one README per topic.

| Your map | Topics | Note | Lab code |
|---|---|---|---|
| P1 Spring Batch | chunk processing, fault tolerance, flow control, job params/identity, step/job scope, async launch, transaction managers | 01, 02, 03 | `batch/config/*`, `JobTriggerService` |
| P2 Data & persistence | JPA/Hibernate, multiple datasources, batch JDBC repository, JDBC batch writing, HikariCP, Flyway, schema/search path | 04 | `DataSourceConfig`, `OutboxJobConfig` |
| P3 File processing | FlatFileItemReader, tokenizers, validation, listeners, `java.nio` file handling | 02, 03 | `PaymentLoadJobConfig`, `listener/*`, `FileMoveTasklet` |
| P4 Boot core | auto-config, externalized config, profiles, Jasypt, Actuator, Security, Async/Auditing, Logback | 05 | `application*.properties`, `FeedProperties`, `logback-spring.xml` |
| P5 API layer | Web MVC, Jackson, bean validation | 06 | `web/*` |
| P6 Supporting libs | Lombok, MapStruct, JEXL, internal starters | 06 | `PaymentMapper`, Lombok everywhere |
| P7 Engineering | Gradle multi-project, Sonar, tests | 06 | `build.gradle.kts`, `spring-batch/src/test` |
| (new in Boot 4 / Batch 6) | what changed vs the Boot 3 code you read at work | 07 | everywhere |

## Suggested sessions

| Session | Study | Practice | Check your understanding |
|---|---|---|---|
| 1 | 01 sections 1-4 | Run the app, load the sample file, call `/status`, inspect `BATCH_*` tables in the H2 console / psql | draw Job -> JobInstance -> JobExecution -> StepExecution |
| 2 | 01 sections 5-9 | Re-run the same file name, then change identifying params | explain `JobInstanceAlreadyCompleteException` and restart |
| 3 | 02 sections 1-4 | Change `lab.feed.chunk-size` to 1, 3, 100; watch commits/logs | explain what one chunk transaction contains |
| 4 | 02 sections 5-8 | Add a fixed-width reader (exercise 4) | pick Cursor vs Paging reader; explain the paging trap |
| 5 | 03 sections 1-4 | Add a bad row, raise/lower `skip-limit`; add a retry demo | explain skip vs retry vs filter, scan mode |
| 6 | 03 sections 5-8 | Add `@JobScope`; make the load step multi-threaded (exercise 6) | explain scopes, threads and restart safety |
| 7 | 04 | Switch to the `postgres` profile with docker compose | explain 2 datasources, 2 tx managers, Flyway order |
| 8 | 05 | Add a profile `uat`, override a property with an env var | explain property precedence and Jasypt risks |
| 9 | 06 | Hit the API with curl, break validation on purpose, run the tests | read an unknown internal starter's source |
| 10 | 07 | Review cheat sheet; do the "explain it to a teammate" quiz | answer every quiz question without notes |

## Exercises beyond the core lab

These are optional design exercises, not prerequisites for running the lab:

| Topic | Exercise | Completion check |
|---|---|---|
| Fixed-width files | Add another input format selected by a job parameter | Both formats parse correctly and have tests |
| Trailer totals | Compare a file trailer with processed business records | A mismatch fails visibly and is tested |
| Partitioning | Divide a large input into independent restartable ranges | Partitions have isolated state and no duplicate writes |
| Scheduling | Trigger work through a scheduler or orchestrator | Multiple instances cannot accidentally duplicate work |
| Monitoring and graceful stop | Observe executions and request a safe stop | Metrics and logs identify the run; a stopped execution can be recovered or restarted appropriately |
| PostgreSQL testing | Add a Testcontainers integration test | Vendor-specific behavior is exercised |
| Security and secrets | Protect trigger/status endpoints and load secrets externally | Allowed/denied requests are tested; no secret is committed |
| Rule evaluation | Use a trusted, versioned processor rule | A restart uses the original rule version |

## Questions to be able to answer

1. Which parameters define a logical job instance, and which only describe an attempt?
2. What state does a reader save so it can continue after a restart?
3. Which work is atomic in a chunk, and what happens if a later chunk fails?
4. Why are an invalid item and an irrelevant item handled differently?
5. Why can a paging reader skip rows if the job changes the query filter?
6. What makes a job safe to retry after an application crash?
7. Which transaction manager controls a step's business writes?
8. What does the job repository remember that the application status registry does not?
9. Which configuration belongs in source control, and which must be supplied at runtime?
10. Which version-specific APIs here differ from the Boot 3 / Batch 5 code you see elsewhere?
