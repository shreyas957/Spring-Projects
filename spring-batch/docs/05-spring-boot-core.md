# 05 - Spring Boot Configuration, Actuator, Async, and Logging

This note explains the Spring Boot features used by the batch application. Examples refer to the
configuration under `src/main/resources` and Java classes under `src/main/java/com/example/batch`.

## 1. Auto-configuration and application setup

`@SpringBootApplication` combines configuration, auto-configuration, and component scanning from
the application package. `BatchLabApplication` also uses `@ConfigurationPropertiesScan` to register
`FeedProperties` and `@EnableAsync` to enable asynchronous job triggers.

Boot auto-configuration creates infrastructure when the required classes and configuration are
present, and usually backs off when the application supplies its own bean. For example, this
application defines two `DataSource` beans and explicitly wires Flyway, so those database
integrations are configured in `DataSourceConfig`.

To understand why a Boot bean was or was not created, run the application with `--debug` and inspect
the auto-configuration condition report.

## 2. Externalized configuration

The application reads base settings from `application.properties` and PostgreSQL overrides from
`application-postgres.properties`. The `postgres` profile is activated with
`--spring.profiles.active=postgres`.

A simplified property precedence, from higher to lower, is:

1. Command-line arguments, such as `--lab.feed.chunk-size=5`.
2. Environment variables and Java system properties.
3. Profile-specific configuration files.
4. Base configuration files and application defaults.

`FeedProperties` binds `lab.feed.*` settings to a typed Java record. Use
`@ConfigurationProperties` for related settings that benefit from a common prefix and type safety;
use `@Value` for a small number of individual values. Spring Boot's relaxed binding maps
`lab.feed.chunk-size` to the corresponding Java `chunkSize` property.

Try overriding a setting without editing a file:

```text
.\gradlew.bat :spring-batch:bootRun --args='--lab.feed.chunk-size=5'
```

Keep credentials out of source control. For deployed applications, inject secrets from the
environment or a secrets manager, and restrict access to them.

## 3. Profiles and data sources

Profiles are useful when the same application needs environment-specific infrastructure. In this
lab, the default profile uses two in-memory H2 databases. The `postgres` profile points the feed and
customer data sources at the PostgreSQL databases created by Docker Compose.

The feed data source stores payments, outbox records, and Spring Batch metadata. The customer data
source stores reference data used by `CustomerLookupService`. The profile changes connection
settings; the application code continues to use the same qualified data-source beans.

Because the H2 databases are in memory, their contents disappear when the process stops. Use the
PostgreSQL profile when you want to inspect persisted rows with a separate SQL client.

## 4. Actuator and operational visibility

Actuator provides operational endpoints such as health and metrics. The application exposes
`health`, `info`, and `metrics` over HTTP. Add only endpoints that are needed, and protect
operational endpoints with authentication and network controls in a deployed environment.

Spring Batch's job status endpoint in this application is the application API
`GET /api/jobs/status?key=...`; it returns the latest execution details and step counts. It does
not return payment or outbox table rows. Query PostgreSQL directly to inspect those records.

## 5. Async job launching

`@EnableAsync` enables the `@Async("batchTaskExecutor")` methods in `JobTriggerService`. The
controller responds with HTTP `202 Accepted` while a separate executor thread runs the job. The
executor in `AsyncConfig` has bounded worker and queue capacities to limit concurrent submissions.

Exceptions from an `@Async` method that returns `void` are not delivered to the HTTP caller. The
service therefore catches and logs launch failures. Thread-local context, such as a logging MDC,
does not automatically transfer to executor threads; propagate it explicitly when needed.

## 6. Logging

The project uses `logback-spring.xml` and SLF4J. Lombok's `@Slf4j` supplies a logger for classes
that need one. Parameterized logging avoids unnecessary string construction:

```java
log.info("Job {} completed with {}", jobName, status);
```

Log identifiers and useful counts, but avoid logging credentials or sensitive payment payloads.
For distributed deployments, include a job execution identifier in log context so events from one
run can be correlated.

## Exercises

1. Run with `--debug` and identify which data-source auto-configuration conditions do not match.
2. Override `lab.feed.chunk-size` with a command-line argument and an environment variable.
3. Add validation to `FeedProperties` so invalid chunk sizes fail during application startup.
4. Add a log correlation identifier for each job execution without logging the payment payload.
