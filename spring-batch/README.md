# Spring Batch Learning Lab

A runnable Spring Batch example that imports payment CSV files into a database and then publishes eligible payments to an outbox table. The code is paired with concept-first notes: understand the problem and framework model, then follow the matching implementation.

## What the application demonstrates

- A restartable file-to-database job with staging, chunk processing, validation, skip handling, and file archival.
- A database-to-outbox job using paging reads and batched JDBC writes.
- Persistent Spring Batch metadata, separate feed/customer data sources, Flyway migrations, an asynchronous REST trigger, and a small in-memory status lookup.
- Unit and end-to-end tests for the processor and jobs.

## Run locally

Requirements: JDK 21 and the included Gradle wrapper. H2 is the default database; Docker is needed only for the optional PostgreSQL profile.

From the repository root:

```powershell
.\gradlew.bat :spring-batch:bootRun
```

In another terminal, place the sample CSV in the application's inbox and start the load:

```powershell
Copy-Item spring-batch\sample-data\payments-20261129.csv spring-batch\data\inbox\
curl.exe -X POST localhost:8080/api/jobs/payment-load -H "Content-Type: application/json" -d '{"fileName":"payments-20261129.csv"}'
curl.exe "localhost:8080/api/jobs/status?key=payments-20261129.csv"
```

The sample has ten data rows: five are written, one is filtered, and four are skipped. The file is moved through `data\inbox`, `data\process`, and then `data\success` or `data\fail`. The application creates the working directories and migrates schemas at startup.

To publish the written payments to the outbox:

```powershell
curl.exe -X POST localhost:8080/api/jobs/outbox
```

Run checks or generate the code reference:

```powershell
.\gradlew.bat :spring-batch:test
.\gradlew.bat :spring-batch:javadoc
```

The app's configured file paths are rooted at `spring-batch\data` from the repository root, including when launched from the IDE. On macOS/Linux, use `./gradlew` and `cp` with corresponding slash-separated paths.

For PostgreSQL, start `spring-batch\docker\docker-compose.yml`, then run with `--spring.profiles.active=postgres`.

## Documentation

The [topic map](docs/00-study-plan.md) links to the concept notes, which are organized in this order:

1. [Jobs, steps, flow, identity, and scopes](docs/01-job-step-flow-params.md)
2. [Chunk processing and input/output](docs/02-chunk-processing-and-io.md)
3. [Fault tolerance, transactions, scaling, and operations](docs/03-fault-tolerance-listeners-scaling.md)
4. [Persistence, data sources, connection pools, and migrations](docs/04-data-persistence-datasources.md)
5. [Spring Boot configuration and application infrastructure](docs/05-spring-boot-core.md)
6. [API, supporting libraries, and engineering practices](docs/06-api-libs-engineering.md)
7. [Boot 4 / Batch 6 differences and reference sheet](docs/07-boot4-batch6-delta-and-cheatsheet.md)

The project targets Spring Boot 4.2.0 and Spring Batch 6.1.0. Review dependency and migration compatibility before using these versions as a production baseline. The status endpoint's run-key registry is intentionally in-memory; Batch execution metadata itself is stored in the database.
