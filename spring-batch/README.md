# Spring Batch Learning Lab (Spring Boot 4.2.0 / Spring Batch 6)

Sample batch project + README-style notes. It mirrors a typical "feed file -> database" batch service.

## 1. Quick start

Requirements: JDK 21, the included Gradle wrapper (Gradle 8.14.3), and optionally Docker for PostgreSQL.
The app's file paths are rooted at `spring-batch/data` in the repository, including when launched from the IDE with the repository root as the working directory.

```powershell
.\gradlew.bat :spring-batch:bootRun
# H2 in-memory databases; the feed schema and Batch metadata are migrated by Flyway.
# The sample CSV is not automatically imported.
Copy-Item spring-batch/sample-data/payments-20261129.csv spring-batch/data/inbox/

# Load the sample file (runs asynchronously, returns 202).
curl.exe -X POST localhost:8080/api/jobs/payment-load -H "Content-Type: application/json" -d '{"fileName":"payments-20261129.csv"}'
curl.exe "localhost:8080/api/jobs/status?key=payments-20261129.csv"

# Publish loaded payments to the outbox table.
curl.exe -X POST localhost:8080/api/jobs/outbox
curl.exe "localhost:8080/api/jobs/status?key=outbox"

.\gradlew.bat :spring-batch:test
.\gradlew.bat :spring-batch:javadoc
```
On macOS/Linux, use `./gradlew` instead of `.\gradlew.bat` and `cp` instead of `Copy-Item`. PostgreSQL: `docker compose -f spring-batch/docker/docker-compose.yml up -d`, then run `.\gradlew.bat :spring-batch:bootRun --args='--spring.profiles.active=postgres'` (Windows) or `./gradlew :spring-batch:bootRun --args='--spring.profiles.active=postgres'` (macOS/Linux).

Expected result for the sample file (10 rows): **5 written, 1 filtered, 4 skipped**:

| Row | Problem | Mechanism |
|---|---|---|
| PAY-0004 | amount `abc` | reader skip (`FlatFileParseException`) |
| PAY-0005 | negative amount | processor skip (`PaymentValidationException`) |
| PAY-0006 | unknown customer `C999` | processor skip (`UnknownCustomerException`) |
| PAY-0007 | currency `XYZ` | **filter** (`return null`) |
| PAY-0008 | date `29-11-2026` | processor skip (`DateTimeParseException`) |

The load step ends with exit code `COMPLETED WITH SKIPS`, so the flow archives the staged file in `data/success`. A failed `loadPaymentsStep` moves the staged file to `data/fail`; if `stageFileStep` itself fails, the file is not moved by the current flow.

The status endpoint is an in-memory learning example: its key is registered when the job starts, so an immediate poll can briefly return 404, and the mapping is lost on application restart even though Batch metadata remains in the database.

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
spring-batch/src/main/java/com/example/batch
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
spring-batch/src/main/resources  application.properties | application-postgres.properties | logback-spring.xml | db/migration/{feed,customer,batch}
spring-batch/src/test/java       PaymentProcessorTest (unit) | PaymentLoadJobIT (both jobs end to end)
```

## 4. Important honesty notes
- The project targets Spring Boot 4.2.0 / Spring Batch 6.1.0. Verify the wrapper and tests in your environment; the Batch metadata schema is versioned alongside the feed schema in Flyway and Boot initialization is disabled.
- The lab's manually configured Flyway beans migrate both databases at startup. Production deployments should run reviewed, versioned migrations before application instances start with a migration principal; do not grant the runtime principal DDL rights just to initialize Batch metadata.
- Jasypt, Spring Security, Gradle multi-project, Sonar and JEXL remain learning exercises, not lab dependencies/features. Their notes now explain how they fit with batch jobs and include focused exercises.

## 5. Suggested extensions (after the notes)
1. Multi-threaded step -> then partitioning. 2. Fixed-width reader + trailer control totals. 3. Second JPA datasource. 4. `@Scheduled` + ShedLock. 5. Testcontainers PostgreSQL test. 6. Split the lab into a shared library and one executable batch application module (the root build already applies shared Java/test conventions to subprojects).
