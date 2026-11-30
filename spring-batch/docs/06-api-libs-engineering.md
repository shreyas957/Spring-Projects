# 06 - API, Supporting Libraries, and Engineering Practices

## Start with the concept: the API is an operational boundary

A REST endpoint that starts a batch job is not the job itself. It is a boundary that accepts a request, validates intent, authenticates/authorizes the caller, submits work, and returns a representation of what can be observed next. A job may take longer than the HTTP request, so `202 Accepted` is often more accurate than implying the work is already complete.

Keep the controller focused on HTTP concerns and delegate job launch to a service. Return DTOs rather than persistence entities: the API contract should not change merely because the database mapping changes. Validate file names and parameters before resolving paths or constructing job parameters.

```text
HTTP request -> DispatcherServlet -> controller -> service / JobOperator
HTTP response <- JSON converter <- response DTO
```

The lab controller provides load/outbox triggers and a small status lookup. The status mapping is in memory, so a client should not treat it as durable job history.

## Request validation and errors are part of the contract

Bean Validation can reject invalid request bodies before they reach job execution. Use constraints that express the input contract, and make error responses stable and useful without exposing stack traces or internal details. A `@RestControllerAdvice` centralizes exception-to-HTTP mapping. Nested objects need cascading validation when their fields also contain constraints.

Common response meanings include `202` for accepted asynchronous work, `400` for invalid input, `404` for an unknown resource, and `409` for a conflict such as an already-running operation. Choose consistently with the actual endpoint behavior.

Security is not a validation substitute: a valid filename does not prove that the caller may start the job or access the file. Authenticate and authorize separately, constrain concurrency, and audit sensitive operations.

## JSON and version-aware dependencies

The JSON mapper converts request and response DTOs. Defaults, supported mapper classes, and package names can change across major framework versions. Boot 3 examples commonly use Jackson 2 APIs; Boot 4 uses the Jackson 3 integration. Check the Boot version's managed dependencies and documentation before copying mapper customization from an older tutorial.

Java records work well for immutable request and response objects. Keep date/time formats explicit where clients rely on them.

## Supporting libraries: understand generated behavior

### Lombok

Lombok generates boilerplate at compile time. It can reduce getters, constructors, and logging declarations, but generated methods still affect runtime behavior. Avoid broad `@Data` on JPA entities if generated `equals`, `hashCode`, or `toString` can traverse lazy relationships. Annotation processing and IDE configuration must agree.

### MapStruct

MapStruct generates ordinary Java mapping code at compile time. Reading the generated implementation is a practical way to verify what a mapper actually does. When combined with Lombok, the annotation processor setup must allow MapStruct to see generated accessors; the lab's build file includes the binding processor.

### Optional expression engines

Expression languages such as Apache Commons JEXL can make business rules configurable, but they also create an execution boundary. Use trusted, versioned rules; compile/cache them outside the per-item hot path; expose only the data the rule needs; and keep side effects out of expressions. Never execute arbitrary expressions from an untrusted request. Keep rule version in job identity or metadata when restart behavior must preserve the exact rules used.

### Internal starters

An internal starter is a bundle of dependencies and conditional auto-configuration, not a black box. Inspect its dependency metadata, its `AutoConfiguration.imports`, the conditions on its configuration classes, and the beans it contributes. Confirm its supported framework versions before upgrading. Treat internal organization-specific artifacts as examples to investigate, not dependencies of this lab.

## Gradle structure should reflect deployment boundaries

A multi-project build is useful when modules have distinct responsibilities or reuse requirements, not merely to match a diagram. A common arrangement is one reusable library and one executable application module containing the Batch job, repository setup, API, and application entry point. Split another module into a separate executable only when it is a separate deployable service with an explicit communication boundary.

The lab is one `:spring-batch` subproject in the repository's larger Gradle build. Shared Java and test conventions are managed at the root. Annotation processors use their own configurations; dependency versions are managed through the build's version catalog/BOM conventions.

Useful investigation commands:

```text
./gradlew :spring-batch:dependencies --configuration runtimeClasspath
./gradlew :spring-batch:dependencyInsight --dependency <name>
./gradlew :spring-batch:test
```

Use the platform-appropriate wrapper command in your shell.

## Tests answer different questions

Unit tests verify business logic in isolation, such as a processor's validation and filtering rules. Batch integration tests verify the assembled job, its readers and writers, metadata, transactions, and resulting business data. Web tests verify request validation and HTTP responses. Database-container tests are useful when behavior depends on a specific vendor rather than an embedded database.

For a batch test, assert observable outcomes: job/step status, read/filter/write/skip counts, and resulting rows or files. Use unique identifying parameters and isolated temporary paths so tests do not depend on execution order or developer data. A happy-path end-to-end test does not replace focused failure/restart tests.

## Static analysis and documentation

Static-analysis quality gates should measure the relevant production and test code. JaCoCo produces coverage data; SonarQube imports it rather than measuring coverage itself. Keep tokens in environment/CI secret storage and make exclusions narrow and justified.

Javadoc documents public code contracts and can include brief learning notes near the implementation. It complements, rather than replaces, the concept notes in `docs`.

## Where to look and what to try

- `web/JobController`, `web/ApiExceptionHandler`, and `web/dto`: HTTP boundary.
- `PaymentMapper` and generated mapper implementation: compile-time mapping.
- `build.gradle.kts` and the root Gradle build: dependencies and processors.
- `src/test`: processor unit test and end-to-end job test.

Exercises: add a nested validated request; test an invalid filename; add an API test; read the generated mapper; and design a two-module refactor that preserves one executable batch application.
