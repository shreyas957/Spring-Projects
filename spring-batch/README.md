# Spring Batch Learning Lab (Spring Boot 4.2.0 / Spring Batch 6)

Sample batch project + README-style notes. It mirrors a typical "feed file -> database" batch service.

## 1. Quick start

Requirements: JDK 21, the included Gradle wrapper (Gradle 8.14.3), and optionally Docker for PostgreSQL.
The app's file paths are rooted at `spring-batch/data` in the repository, including when launched from the IDE with the repository root as the working directory.

```bash
./gradlew :spring-batch:bootRun                          # H2 in-memory databases, nothing to install
# The sample CSV is not automatically imported. Copy it into the inbox before launching:
# Windows PowerShell: Copy-Item spring-batch/sample-data/payments-20261129.csv spring-batch/data/inbox/
# macOS/Linux:        cp spring-batch/sample-data/payments-20261129.csv spring-batch/data/inbox/

# load the sample file (runs asynchronously, returns 202)
curl -X POST localhost:8080/api/jobs/payment-load -H 'Content-Type: application/json' \
     -d '{"fileName":"payments-20261129.csv"}'
curl "localhost:8080/api/jobs/status?key=payments-20261129.csv"      # GET: steps + read/filter/write/skip counts

# publish loaded payments to the outbox table
curl -X POST localhost:8080/api/jobs/outbox
curl "localhost:8080/api/jobs/status?key=outbox"

./gradlew :spring-batch:test                             # unit test + end-to-end job test
./gradlew :spring-batch:javadoc                          # browse spring-batch/build/docs/javadoc
```
PostgreSQL: `docker compose -f spring-batch/docker/docker-compose.yml up -d` then `./gradlew :spring-batch:bootRun --args='--spring.profiles.active=postgres'`.

Expected result for the sample file (10 rows): **5 written, 1 filtered, 4 skipped**:

| Row | Problem | Mechanism |
|---|---|---|
| PAY-0004 | amount `abc` | reader skip (`FlatFileParseException`) |
| PAY-0005 | negative amount | processor skip (`PaymentValidationException`) |
| PAY-0006 | unknown customer `C999` | processor skip (`UnknownCustomerException`) |
| PAY-0007 | currency `XYZ` | **filter** (`return null`) |
| PAY-0008 | date `29-11-2026` | processor skip (`DateTimeParseException`) |

The step ends with exit code `COMPLETED WITH SKIPS`, so the flow archives the file in `data/success`. A failed step moves it to `data/fail`.

## 2. Read in this order

| # | Note | Code to open alongside |
|---|---|---|
| 00 | [Study plan + topic map](docs/00-study-plan.md) | - |
| 01 | [Job, Step, Flow, Params, Scopes](docs/01-job-step-flow-params.md) | `PaymentLoadJobConfig`, `JobTriggerService` |
| 02 | [Chunk processing and I/O](docs/02-chunk-processing-and-io.md) | `paymentReader`, `PaymentProcessor`, `OutboxJobConfig` |
| 03 | [Fault tolerance, listeners, async, scaling, ops](docs/03-fault-tolerance-listeners-scaling.md) | `loadPaymentsStep`, `listener/*` |
| 04 | [JPA, datasources, Hikari, Flyway](docs/04-data-persistence-datasources.md) | `DataSourceConfig`, `db/migration` |
| 05 | [Boot core: config, profiles, Jasypt, Actuator, Security, logging](docs/05-spring-boot-core.md) | `application*.properties`, `FeedProperties` |
| 06 | [API, Lombok/MapStruct/JEXL, Gradle, Sonar, tests](docs/06-api-libs-engineering.md) | `web/*`, `PaymentMapper`, `src/test` |
| 07 | [Boot 4 / Batch 6 changes, cheat sheet, errors, quiz](docs/07-boot4-batch6-delta-and-cheatsheet.md) | - |

## 3. Project map

```
lab/src/main/java/com/example/batchlab
  BatchLabApplication            @SpringBootApplication, @EnableAsync
  config/    FeedProperties (typed config) | DataSourceConfig (2 pools, 2 tx managers, 2 Flyways) | AsyncConfig | JpaConfig (auditing)
  domain/    Payment (entity) | PaymentCsvRow (raw line) | OutboxMessage | PaymentStatus
  repository PaymentRepository (Spring Data)
  mapper/    PaymentMapper (MapStruct)
  service/   CustomerLookupService (2nd DB) | JobTriggerService (@Async launcher)
  batch/
    config/    PaymentLoadJobConfig (job 1: file -> DB, flow, skip, retry) | OutboxJobConfig (job 2: DB -> outbox) | FolderInitializer
    processor/ PaymentProcessor (validate / filter / enrich / map)
    listener/  FeedJobListener | FeedStepListener | FeedSkipListener | RunRegistry
    tasklet/   FileMoveTasklet
  web/       JobController | ApiExceptionHandler | dto/*
lab/src/main/resources  application.properties | application-postgres.properties | logback-spring.xml | db/migration/{feed,customer}
lab/src/test/java       PaymentProcessorTest (unit) | PaymentLoadJobIT (both jobs end to end)
```

## 4. Important honesty notes
- The project is configured for Spring Boot 4.2.0 / Spring Batch 6.1.0 and its tests have been run successfully with those resolved versions.
- Spring Batch metadata tables are initialized by Boot for this local H2/PostgreSQL setup. The feed and customer application tables are migrated by the manually configured Flyway beans. For production, manage Batch metadata with versioned migrations rather than `initialize-schema=always`.
- Jasypt, Spring Security, Gradle multi-project, Sonar and JEXL are explained in the notes but not wired into the lab (third-party/compat and scope reasons); each note has an exercise to add them.

## 5. Suggested extensions (after the notes)
1. Multi-threaded step -> then partitioning. 2. Fixed-width reader + trailer control totals. 3. Second JPA datasource. 4. `@Scheduled` + ShedLock. 5. Testcontainers PostgreSQL test. 6. Split `lab` into `core/job/api` Gradle subprojects (the root `build.gradle.kts` already applies shared config to every subproject).
