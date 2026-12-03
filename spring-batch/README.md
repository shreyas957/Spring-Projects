# Spring Batch Learning Lab (Spring Boot 4.2 / Spring Batch 6)

A runnable payment-file batch service with concept-first notes that connect the Spring Batch model to the code.

## What the application demonstrates

- A restartable file-to-database job with staging, chunk processing, validation, skip handling, and file archival.
- A database-to-outbox job using paging reads and batched JDBC writes.
- JDBC-backed Spring Batch metadata, separate feed/customer data sources, Flyway migrations, asynchronous REST triggers, and an in-memory latest-run lookup.
- Unit and end-to-end tests for the processor and both jobs.

## Run locally

Requirements: JDK 21 and the included Gradle wrapper. H2 is the default; Docker is needed only for the optional PostgreSQL profile. Run these commands from the repository root:

```powershell
.\gradlew.bat :spring-batch:bootRun
```

In another terminal, copy the sample CSV into the inbox and submit the load job:

```powershell
Copy-Item spring-batch\sample-data\payments-20261129.csv spring-batch\data\inbox\
curl.exe -X POST http://localhost:8080/api/jobs/payment-load `
  -H "Content-Type: application/json" `
  -d '{"fileName":"payments-20261129.csv"}'
curl.exe "http://localhost:8080/api/jobs/status?key=payments-20261129.csv"
```

The POST returns `202 Accepted`; poll the status endpoint until the load finishes before submitting the outbox job. A status lookup may briefly return `404` before the asynchronous launch registers its run key.

```powershell
curl.exe -X POST http://localhost:8080/api/jobs/outbox
curl.exe "http://localhost:8080/api/jobs/status?key=outbox"
```

The default H2 databases are in memory, so their contents disappear when the application stops and are not available to a separate SQL client. The sample has ten data rows: five are written, one is filtered, and four are skipped. The file moves through `data\inbox`, `data\process`, then `data\success` or `data\fail`. On a clean database, the outbox job publishes five rows. The status endpoint reports execution details, not table contents.

The sample's outcomes are:

| Row | Input issue | Outcome |
|---|---|---|
| `PAY-0004` | Amount is not numeric | Skipped while parsing |
| `PAY-0005` | Negative amount | Skipped by processor validation |
| `PAY-0006` | Customer does not exist | Skipped by customer lookup |
| `PAY-0007` | Unsupported currency | Filtered by the processor |
| `PAY-0008` | Date does not match the expected format | Skipped by processor validation |

To use PostgreSQL and inspect the outbox directly:

```powershell
docker compose -f spring-batch/docker/docker-compose.yml up -d
.\gradlew.bat :spring-batch:bootRun --args='--spring.profiles.active=postgres'
docker compose -f spring-batch/docker/docker-compose.yml exec postgres psql -U lab -d feeddb -c "SELECT id, payment_ref, payload, created_at FROM payment_outbox ORDER BY id;"
```

Run checks or generate the code reference:

```powershell
.\gradlew.bat :spring-batch:test
.\gradlew.bat :spring-batch:javadoc
```

On macOS/Linux, use `./gradlew` and `cp` with slash-separated paths. The configured data paths are rooted at `spring-batch/data` from the repository root, including when launched from the IDE.

## Read in this order

| # | Note | Code to open alongside |
|---|---|---|
| 00 | [Study plan and topic map](docs/00-study-plan.md) | - |
| 01 | [Jobs, steps, flow, parameters, and scopes](docs/01-job-step-flow-params.md) | `PaymentLoadJobConfig`, `JobTriggerService` |
| 02 | [Chunk processing and I/O](docs/02-chunk-processing-and-io.md) | `paymentReader`, `PaymentProcessor`, `OutboxJobConfig` |
| 03 | [Fault tolerance, listeners, scaling, and operations](docs/03-fault-tolerance-listeners-scaling.md) | `loadPaymentsStep`, `listener/*` |
| 04 | [Persistence, data sources, pools, and migrations](docs/04-data-persistence-datasources.md) | `DataSourceConfig`, `db/migration` |
| 05 | [Spring Boot configuration and application infrastructure](docs/05-spring-boot-core.md) | `application*.properties`, `FeedProperties` |
| 06 | [API, supporting libraries, and engineering practices](docs/06-api-libs-engineering.md) | `web/*`, `PaymentMapper`, `src/test` |
| 07 | [Boot 4 / Batch 6 differences and reference](docs/07-boot4-batch6-delta-and-cheatsheet.md) | - |

## Project map

```text
spring-batch/src/main/java/com/example/batch
  BatchLabApplication            @SpringBootApplication, @EnableAsync
  config/    FeedProperties | DataSourceConfig | AsyncConfig | JpaConfig
  domain/    Payment | PaymentCsvRow | OutboxMessage | PaymentStatus
  repository/ PaymentRepository (Spring Data)
  mapper/    PaymentMapper (MapStruct)
  service/   CustomerLookupService | JobTriggerService (@Async launcher)
  batch/     PaymentLoadJobConfig | OutboxJobConfig | FolderInitializer
  processor/ PaymentProcessor
  listener/  FeedJobListener | FeedStepListener | FeedSkipListener | RunRegistry
  tasklet/   FileMoveTasklet
  web/       JobController | ApiExceptionHandler | dto/*
spring-batch/src/main/resources  application*.properties | db/migration/*
spring-batch/src/test/java      PaymentProcessorTest | PaymentLoadJobIT
```

## Configuration and scope

The project targets Spring Boot 4.2.0 and Spring Batch 6.1.0. Feed, customer, and Batch metadata schemas are managed by configured Flyway migrations; H2 and PostgreSQL use separate vendor-specific Batch migration locations. In PostgreSQL, Batch metadata shares `feeddb` with payments and outbox data, while customer reference data uses `customerdb`. The latest-run status lookup is in memory and resets when the application restarts; Batch execution metadata is persisted in the database.

Jasypt, Spring Security, SonarQube, JEXL, and a multi-project Gradle layout are discussed as learning topics, not wired into this lab. Review version compatibility and security requirements before adopting optional integrations.

## Suggested extensions

Add a fixed-width reader and trailer totals; measure multi-threading before partitioning; add a scheduler with distributed coordination; test against PostgreSQL with Testcontainers; or split the application into Gradle subprojects.
