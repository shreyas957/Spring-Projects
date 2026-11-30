# 00 - Study Plan

Goal: understand every technology in your project's "learning map" (Spring Batch first, then the stack around it) on **Spring Boot 4.2.0 / Spring Framework 7 / Spring Batch 6.x**.

**Method (your style):** read the note -> open the matching code in this lab -> run it -> do the exercise. One project, one README per topic.

| Your map | Topics | Note | Lab code |
|---|---|---|---|
| P1 Spring Batch | chunk processing, fault tolerance, flow control, job params/identity, step/job scope, async launch, transaction managers | 01, 02, 03 | `spring-batch/src/main/java/com/example/batch/batch`, `service/JobTriggerService` |
| P2 Data & persistence | JPA/Hibernate, multiple datasources, batch JDBC repository, JDBC batch writing, HikariCP, Flyway, schema/search path | 04 | `config/DataSourceConfig`, `batch/config/OutboxJobConfig`, `src/main/resources/db/migration` |
| P3 File processing | FlatFileItemReader, tokenizers, validation, listeners, `java.nio` file handling | 02, 03 | `PaymentLoadJobConfig`, `batch/listener`, `FileMoveTasklet` |
| P4 Boot core | auto-config, externalized config, profiles, Jasypt, Actuator, Security, Async/Auditing, Logback | 05 | `spring-batch/src/main/resources/application*.properties`, `FeedProperties`, `logback-spring.xml` |
| P5 API layer | Web MVC, Jackson, bean validation | 06 | `spring-batch/src/main/java/com/example/batch/web` |
| P6 Supporting libs | Lombok, MapStruct, JEXL, internal starters | 06 | `PaymentMapper`, `build.gradle.kts`; JEXL/internal starters are notes-only |
| P7 Engineering | Gradle multi-project, Sonar, tests | 06 | root `build.gradle.kts`, `spring-batch/src/test`; multi-project/Sonar are exercises |
| (new in Boot 4 / Batch 6) | what changed vs the Boot 3 code you read at work | 07 | everywhere |

## Schedule

| Session | Read | Do (in the lab) | You are done when you can... |
|---|---|---|---|
| 1 | 01 sections 1-4 | Run the app, load the sample file, call `/status`, inspect `BATCH_*` tables in the H2 console / psql | draw Job -> JobInstance -> JobExecution -> StepExecution |
| 2 | 01 sections 5-9 | Re-run the same file name, then change identifying params | explain `JobInstanceAlreadyCompleteException` and restart |
| 3 | 02 sections 1-4 | Change `lab.feed.chunk-size` to 1, 3, 100; watch commits/logs | explain what one chunk transaction contains |
| 4 | 02 sections 5-8 | Add a fixed-width reader (exercise 4) | pick Cursor vs Paging reader; explain the paging trap |
| 5 | 03 sections 1-4 | Add a bad row, raise/lower `skip-limit`; add a retry demo | explain skip vs retry vs filter, scan mode |
| 6 | 03 sections 5-8 | Add `@JobScope`; make the load step multi-threaded (exercise 6) | explain scopes, threads and restart safety |
| 7 | 04 | Switch to the `postgres` profile with docker compose; inspect Flyway history and `BATCH_*` tables | explain 2 datasources, 2 tx managers, vendor-specific metadata migrations |
| 8 | 05 | Add a profile `uat`, override a property with an env var | explain property precedence and Jasypt risks |
| 9 | 06 | Hit the API with curl, break validation on purpose, run the tests | read an unknown internal starter's source |
| 10 | 07 | Review cheat sheet; do the "explain it to a teammate" quiz | answer every quiz question without notes |

## Follow-up exercises (not wired into the lab)

The core schedule covers Spring Batch and the supporting code already present. These follow-ups deliberately add optional tools without making them required dependencies of the lab:

| Topic | Batch-focused exercise | Completion check |
|---|---|---|
| Jasypt | Encrypt the PostgreSQL datasource password; supply the decryption key outside source control and verify the batch app connects | No key/ciphertext pair in source control; startup fails clearly without the key |
| Spring Security | Protect the job-launch API with a role, leave only intended health checks public, and add security tests | Unauthenticated/unauthorized launch requests are rejected; authorized launch still starts the job |
| JEXL | Evaluate a trusted, versioned rule in a processor using a constrained context; compile/cache it once | Unit tests cover matching, non-matching and invalid rules; job restart sees a stable rule version |
| Gradle multi-project | Move shared domain code to a library and keep job config, API and the Boot entry point in one executable module | `:batch-app:test` and `:batch-app:bootRun` work via a project dependency |
| SonarQube | Generate JaCoCo XML for unit and batch integration tests, then analyze the batch module | Analysis imports the report and the quality gate is visible without committing credentials |

Other useful extensions already mentioned in the notes: partitioning, fixed-width input/trailer totals, second JPA datasource, scheduler coordination (ShedLock), and a PostgreSQL Testcontainers test.

## Things every Spring Batch developer must know

You asked for nothing to be left out. These are not in the screenshots but come up in every real batch project; each is covered in the notes:

1. **Restartability & ExecutionContext** (01, 02) - why `name(...)` on readers matters.
2. **Idempotency** (03) - what happens when the same file is processed twice.
3. **Scaling** (03) - multi-threaded step, parallel flows, partitioning, remote chunking.
4. **Scheduling & triggering** (03) - `@Scheduled`, cron, external schedulers, preventing double runs.
5. **Monitoring** (03, 05) - Micrometer metrics, JFR events, logging with MDC.
6. **Graceful stop** (03) - stopping a running job safely.
7. **Testing batch** (06).
8. **Security of the trigger API & secrets** (05, 06).
