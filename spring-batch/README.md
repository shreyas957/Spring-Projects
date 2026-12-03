# Spring Batch Learning Lab (Spring Boot 4.2.0 / Spring Batch 6)

An executable example of a payment-file batch service, with notes that explain the Spring Batch
concepts used by the code.

## 1. Quick start

Requirements: JDK 21 and the included Gradle wrapper. Docker is needed only for the PostgreSQL profile.
The default profile uses two in-memory H2 databases. Their contents are available only while the
application is running and are not visible through a separate SQL client.

```powershell
.\gradlew.bat :spring-batch:bootRun
```

Wait for the application to start; it creates the `data/inbox` folder. In a second terminal,
copy the sample file into that folder and submit the jobs:

```powershell
Copy-Item spring-batch\sample-data\payments-20261129.csv spring-batch\data\inbox\
curl.exe -X POST http://localhost:8080/api/jobs/payment-load `
  -H "Content-Type: application/json" `
  -d '{"fileName":"payments-20261129.csv"}'
curl.exe "http://localhost:8080/api/jobs/status?key=payments-20261129.csv"
```

Both POST requests return `202 Accepted`. First, keep requesting the load job's status URL until
its job status is `COMPLETED`; only then submit the outbox job. Poll its status URL the same way.
A status request made before a background job starts may briefly return `404`; retry it after a
moment.

After the load job is complete, publish its payments:

```powershell
curl.exe -X POST http://localhost:8080/api/jobs/outbox
curl.exe "http://localhost:8080/api/jobs/status?key=outbox"
```

Run the automated checks from the repository root:

```powershell
.\gradlew.bat :spring-batch:test
.\gradlew.bat :spring-batch:javadoc
```

To inspect persisted rows with PostgreSQL instead of transient H2, start the databases and run the
application with the `postgres` profile:

```powershell
docker compose -f spring-batch/docker/docker-compose.yml up -d
.\gradlew.bat :spring-batch:bootRun --args='--spring.profiles.active=postgres'
```

After both jobs report `COMPLETED`, inspect the outbox from another terminal:

```powershell
docker compose -f spring-batch/docker/docker-compose.yml exec postgres psql -U lab -d feeddb -c "SELECT id, payment_ref, payload, created_at FROM payment_outbox ORDER BY id;"
```

The status endpoint reports job execution details, not the table contents. On a clean database,
the sample run produces five outbox rows. Run `.\gradlew.bat :spring-batch:test` to verify this
end-to-end without PostgreSQL.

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
| 00 | [Study plan](docs/00-study-plan.md) | - |
| 01 | [Job, Step, Flow, Params, Scopes](docs/01-job-step-flow-params.md) | `PaymentLoadJobConfig`, `JobTriggerService` |
| 02 | [Chunk processing and I/O](docs/02-chunk-processing-and-io.md) | `paymentReader`, `PaymentProcessor`, `OutboxJobConfig` |
| 03 | [Fault tolerance, listeners, async, scaling, operations](docs/03-fault-tolerance-listeners-scaling.md) | `loadPaymentsStep`, `listener/*` |
| 04 | [JPA, datasources, Hikari, Flyway](docs/04-data-persistence-datasources.md) | `DataSourceConfig`, `db/migration` |
| 05 | [Boot configuration, profiles, Actuator, and logging](docs/05-spring-boot-core.md) | `application*.properties`, `FeedProperties` |
| 06 | [API, supporting libraries, Gradle, and tests](docs/06-api-libs-engineering.md) | `web/*`, `PaymentMapper`, `src/test` |
| 07 | [Boot 4 / Batch 6 changes, cheat sheet, errors, quiz](docs/07-boot4-batch6-delta-and-cheatsheet.md) | - |

## 3. Project map

```
spring-batch/src/main/java/com/example/batch
  BatchLabApplication            @SpringBootApplication, @EnableAsync
  config/    FeedProperties | DataSourceConfig (two databases and transaction managers) | AsyncConfig | JpaConfig
  domain/    Payment | PaymentCsvRow | OutboxMessage | PaymentStatus
  repository/ PaymentRepository (Spring Data)
  mapper/    PaymentMapper (MapStruct)
  service/   CustomerLookupService | JobTriggerService (@Async launcher)
  batch/
    config/    PaymentLoadJobConfig (job 1: file -> DB, flow, skip, retry) | OutboxJobConfig (job 2: DB -> outbox) | FolderInitializer
    processor/ PaymentProcessor (validate / filter / enrich / map)
    listener/  FeedJobListener | FeedStepListener | FeedSkipListener | RunRegistry
    tasklet/   FileMoveTasklet
  web/       JobController | ApiExceptionHandler | dto/*
spring-batch/src/main/resources  application.properties | application-postgres.properties | logback-spring.xml | db/migration/{feed,customer}
spring-batch/src/test/java       PaymentProcessorTest (unit) | PaymentLoadJobIT (both jobs end to end)
```

## 4. Configuration notes
- The project uses Spring Boot 4.2.0 and Spring Batch 6.1.0. Batch metadata tables are initialized by Boot; Flyway creates the feed and customer tables.
- The `postgres` profile uses `feeddb` for payments, outbox, and Batch metadata, and `customerdb` for customer reference data. Docker Compose creates both databases.
- The API starts jobs but does not expose payment or outbox rows. Query PostgreSQL directly as shown above; the default H2 databases are in-memory. The API's latest-run status registry is also in memory and resets when the application restarts.

## 5. Suggested extensions (after the notes)
1. Add a fixed-width reader and trailer control totals. 2. Add a multi-threaded step, then partitioning. 3. Add a scheduler with a distributed lock. 4. Test against PostgreSQL with Testcontainers. 5. Split the application into Gradle subprojects.
