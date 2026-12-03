# 00 - Study Plan

Goal: learn the Spring Batch concepts used by this project and the supporting Spring technologies, using **Spring Boot 4.2.0 / Spring Framework 7 / Spring Batch 6.x**.

**Study method:** read a note, open its corresponding source files, run the example, and complete the exercise.

| Area | Topics | Note | Source code |
|---|---|---|---|
| P1 Spring Batch | chunk processing, fault tolerance, flow control, job parameters, scopes, async launch | 01, 02, 03 | `batch/config/*`, `JobTriggerService` |
| P2 Data and persistence | JPA/Hibernate, multiple data sources, Batch JDBC repository, JDBC batch writing, HikariCP, Flyway | 04 | `DataSourceConfig`, `OutboxJobConfig` |
| P3 File processing | FlatFileItemReader, tokenizers, validation, listeners, `java.nio` file handling | 02, 03 | `PaymentLoadJobConfig`, `listener/*`, `FileMoveTasklet` |
| P4 Boot core | auto-configuration, externalized config, profiles, Actuator, async execution, auditing, logging | 05 | `application*.properties`, `FeedProperties`, `logback-spring.xml` |
| P5 API | Web MVC, Jackson, bean validation | 06 | `web/*` |
| P6 Supporting libraries | Lombok, MapStruct | 06 | `PaymentMapper`, annotated Java classes |
| P7 Engineering | Gradle, annotation processing, automated tests | 06 | `spring-batch/build.gradle.kts`, `spring-batch/src/test` |
| Boot 4 / Batch 6 | package and API changes, migration considerations | 07 | throughout the application |

## Schedule

| Session | Read | Do (in the lab) | You are done when you can... |
|---|---|---|---|
| 1 | 01 sections 1-4 | Run the app, load the sample file, call `/api/jobs/status`, inspect `BATCH_*` tables in PostgreSQL | draw Job -> JobInstance -> JobExecution -> StepExecution |
| 2 | 01 sections 5-9 | Re-run the same file name, then change identifying params | explain `JobInstanceAlreadyCompleteException` and restart |
| 3 | 02 sections 1-4 | Change `lab.feed.chunk-size` to 1, 3, 100; watch commits/logs | explain what one chunk transaction contains |
| 4 | 02 sections 5-8 | Add a fixed-width reader (exercise 4) | pick Cursor vs Paging reader; explain the paging trap |
| 5 | 03 sections 1-4 | Add a bad row, raise/lower `skip-limit`; add a retry demo | explain skip vs retry vs filter, scan mode |
| 6 | 03 sections 5-8 | Add `@JobScope`; make the load step multi-threaded (exercise 6) | explain scopes, threads and restart safety |
| 7 | 04 | Switch to the `postgres` profile with Docker Compose | explain the two data sources, transaction managers, and Flyway setup |
| 8 | 05 | Override a property with an environment variable | explain property precedence and safe secret handling |
| 9 | 06 | Call the API with curl, test request validation, and run the test suite | explain the roles of the API, build, and tests |
| 10 | 07 | Review cheat sheet; do the "explain it to a teammate" quiz | answer every quiz question without notes |

## Things every Spring Batch developer must know

1. **Restartability & ExecutionContext** (01, 02) - why `name(...)` on readers matters.
2. **Idempotency** (03) - what happens when the same file is processed twice.
3. **Scaling** (03) - multi-threaded step, parallel flows, partitioning, remote chunking.
4. **Scheduling & triggering** (03) - `@Scheduled`, cron, external schedulers, preventing double runs.
5. **Monitoring** (03, 05) - Micrometer metrics, JFR events, logging with MDC.
6. **Graceful stop** (03) - stopping a running job safely.
7. **Testing batch** (06).
8. **Security of trigger APIs and secrets** (05, 06).
