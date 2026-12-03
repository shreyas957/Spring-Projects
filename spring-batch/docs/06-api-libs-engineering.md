# 06 - REST API, Supporting Libraries, Gradle, and Tests

This note connects the web and build layers to the batch jobs in this project.

## 1. REST API

Spring MVC routes HTTP requests to controller methods. `@RestController` returns response data
directly, and Spring's message converters serialize DTOs as JSON. Keep controllers focused on
request validation and delegation; put job orchestration in services.

`JobController` exposes:

| Endpoint | Purpose |
|---|---|
| `POST /api/jobs/payment-load` | Validate a file name and asynchronously submit the load job |
| `POST /api/jobs/outbox` | Asynchronously submit the outbox job |
| `GET /api/jobs/status?key=...` | Return the latest known execution and step counts |

The trigger endpoints return `202 Accepted`: a response means the request was submitted, not that
the job has finished. Poll the status endpoint to check the result. It reports execution metadata;
it does not return payment or outbox rows.

`LoadRequest` uses Jakarta Bean Validation to reject blank or unsafe file names. `ApiExceptionHandler`
maps validation and application errors into HTTP responses. Use dedicated DTOs rather than exposing
JPA entities as API responses.

Try a valid request and then an invalid file name:

```bash
curl -X POST localhost:8080/api/jobs/payment-load \
  -H 'Content-Type: application/json' \
  -d '{"fileName":"payments-20261129.csv"}'
curl "localhost:8080/api/jobs/status?key=payments-20261129.csv"
curl -X POST localhost:8080/api/jobs/payment-load \
  -H 'Content-Type: application/json' \
  -d '{"fileName":"../outside.csv"}'
```

The trigger API has no authentication configured in this learning application. Do not expose it
outside a trusted local environment without adding authentication, authorization, and appropriate
request limits.

## 2. Lombok and MapStruct

Lombok generates routine Java code at compile time. This project uses annotations such as
`@Getter`, `@Setter`, `@Slf4j`, and constructor annotations. The Gradle module configures Lombok as
an annotation processor; the IDE may also need annotation processing enabled.

MapStruct generates type-safe mapper implementations at compile time. `PaymentMapper` maps a CSV
row to a payment entity, and `PaymentProcessor` uses the generated Spring bean. Read the generated
`PaymentMapperImpl` under the module's build directory to see the ordinary Java code produced by
the annotation processor.

Lombok and MapStruct are configured as annotation processors in `spring-batch/build.gradle.kts`.
The `lombok-mapstruct-binding` processor helps MapStruct recognize Lombok-generated accessors.

## 3. Gradle build

The root project uses the Gradle version catalog in `gradle/libs.versions.toml` to centralize
dependency and plugin versions. The `spring-batch` module applies the Java and Spring Boot plugins,
declares application dependencies, and configures annotation processors.

Useful commands from the repository root:

```bash
./gradlew :spring-batch:dependencies --configuration runtimeClasspath
./gradlew :spring-batch:dependencyInsight --dependency spring-batch-core
./gradlew :spring-batch:test
./gradlew :spring-batch:javadoc
```

Use the dependency report to investigate which version Gradle selected and why. Keep dependency
versions in the version catalog or Spring Boot's managed dependency set instead of scattering
versions through source files.

## 4. Testing batch applications

The project has two test levels:

| Test | Scope | What it verifies |
|---|---|---|
| `PaymentProcessorTest` | Unit | Payment validation, customer lookup, filtering, and mapping behavior |
| `PaymentLoadJobIT` | Spring integration | Both jobs run in order, payment counts and statuses are correct, and outbox rows are written |

The integration test uses in-memory databases and a temporary directory. It starts the load job,
checks its read/filter/write/skip results, starts the outbox job, and asserts that five records were
inserted into `payment_outbox` and five payments were marked `SENT`.

For batch tests, assert both execution counts and persisted results. Give each run unique job
parameters when necessary, and isolate filesystem state with a temporary directory. A PostgreSQL
Testcontainers test can complement the H2 test when database-specific behavior needs verification.

## Exercises

1. Add a request validation test for a blank file name and a path traversal attempt.
2. Add an API test that verifies a valid trigger returns `202 Accepted`.
3. Add an integration-test assertion for the outbox payload, not only its row count.
4. Run `dependencyInsight` for a Spring dependency and explain how Gradle selected its version.
