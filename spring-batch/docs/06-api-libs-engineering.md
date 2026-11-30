# 06 - API Layer, Supporting Libraries, Engineering Practices

## A. API layer (P5)

### Spring Web MVC
- Request flow: `DispatcherServlet` -> `HandlerMapping` -> controller -> `HttpMessageConverter` (JSON) -> response.
- `@RestController` = `@Controller` + `@ResponseBody`. Keep controllers **thin**: validate, delegate to a service, map to a DTO.
- Status codes matter: `202 Accepted` for "started, not finished" (lab); `400` validation; `404` unknown id; `409` already running.
- DTOs in the lab live under `web/dto`; your separate work codebase uses `dto/request` and `dto/request/response`. DTOs are the API contract; **never expose JPA entities** (lazy loading, accidental fields, coupling).
- Records are ideal DTOs (lab `LoadRequest`, `StatusResponse`).
- Service **interfaces** (e.g. your `FeedTriggerService`) allow alternative implementations/mocking; fine, but a single-implementation interface is optional.
- Error handling: `@RestControllerAdvice` + `ProblemDetail` (RFC 9457) (lab `ApiExceptionHandler`).

### Jackson (JSON) and JSR-310
- Boot 3: Jackson 2 + `jackson-datatype-jsr310` for `LocalDate`. (Your note.)
- **Boot 4 uses Jackson 3** (`tools.jackson.*` packages; the annotations package is still `com.fasterxml.jackson.annotation`). Java time support is built in - no jsr310 module needed. Dates serialise as ISO strings by default.
- Customisation in Boot 4: a `JsonMapperBuilderCustomizer`-style bean / `spring.jackson.*` properties. If you copy Boot 3 code that imports `com.fasterxml.jackson.databind.ObjectMapper`, expect to migrate.

### Bean Validation
- `spring-boot-starter-validation` (Hibernate Validator 9, `jakarta.validation`).
- `@Valid` on `@RequestBody` => `MethodArgumentNotValidException` (lab handler). `@Validated` on a class enables method-level validation of path/query params.
- Common constraints: `@NotNull`, `@NotBlank` (strings), `@NotEmpty`, `@Size`, `@Min/@Max`, `@Positive`, `@Pattern`, `@Email`, `@Past`. Nested objects need `@Valid` on the field.
- Custom constraint = annotation + `ConstraintValidator`.
- The same validators work in batch processors (lab `PaymentProcessor`).

### Security hygiene for any trigger API
Validate input (path traversal: lab `@Pattern`), authenticate/authorise, do not return stack traces, limit concurrency, audit who triggered what.

Try it:
```bash
curl -X POST localhost:8080/api/jobs/payment-load -H 'Content-Type: application/json' -d '{"fileName":"payments-20261129.csv"}'
curl "localhost:8080/api/jobs/status?key=payments-20261129.csv"
curl -X POST localhost:8080/api/jobs/payment-load -H 'Content-Type: application/json' -d '{"fileName":"../x"}'   # -> 400
```

## B. Supporting libraries (P6)

### Lombok
`@Getter/@Setter`, `@RequiredArgsConstructor` (constructor for `final` fields = constructor injection without writing it), `@Slf4j`, `@Builder`, `@AllArgsConstructor`, `@NoArgsConstructor`.
- Needs the **annotation processor** (Gradle `annotationProcessor` configuration; IDE plugin + "Enable annotation processing").
- Pitfalls: `@Data` on JPA entities (equals/hashCode/toString trigger lazy loading); `@Qualifier` is not copied to the generated constructor unless `lombok.config` has `lombok.copyableAnnotations += org.springframework.beans.factory.annotation.Qualifier` (lab uses an explicit constructor in `JobTriggerService`); `@Builder` + `@NoArgsConstructor` needs `@AllArgsConstructor` too.
- Records reduce the need for Lombok on immutable data.

### MapStruct
- Compile-time mapper generator. `@Mapper(componentModel="spring")`, `@Mapping(target, source, constant, expression, ignore, dateFormat)`.
- Your note: processor order + `lombok-mapstruct-binding`: processors run in the listed order; the binding makes MapStruct see Lombok-generated getters/setters. Wrong order => "No property named X" errors.
- Generated code: `spring-batch/build/generated/sources/annotationProcessor/java/main/.../PaymentMapperImpl.java` - read it once, it is plain Java.
- Unmapped target properties produce warnings; set `unmappedTargetPolicy = ReportingPolicy.ERROR` in strict projects.

### JEXL (optional; not a lab dependency)
- Apache Commons **JEXL** evaluates expressions such as `"amount > 1000 && currency == 'SGD'"` against a `JexlContext`. Add the Apache Commons library directly for this use case; an internal starter is project-specific and is not required by JEXL itself.
- In a batch job, use it only for business rules that genuinely need runtime configurability. Load rules from trusted, versioned configuration; build the engine and compile/cache each expression once, then evaluate it from a processor with a small context of immutable item values. Avoid database/network side effects in the expression and make the rule version part of the job's identifying parameters when a restart must use the same rule set.
- Never evaluate expressions supplied by an untrusted caller. JEXL 3.3+ has `JexlPermissions`, but its documentation explicitly warns that built-in restrictive presets are not a complete sandbox; untrusted scripts require a carefully reviewed allowlist and additional isolation. Prefer not to accept arbitrary user scripts.
- Do not confuse JEXL with Spring **SpEL** (`#{...}`), which the lab uses for trusted job-parameter late binding in scoped beans.
- Exercise: add a processor that applies one configured rule, with unit tests for true/false/invalid expressions; confirm the expression is compiled once and the job records the rule-set version. Keep this optional feature out of the default lab build.

### Internal shared starters (`rbp-boot-starter-base-fcs`, `ms-rbp-customers-fcs-core`, `rbp-boot-parent-fcs`)
They are not documented publicly - learn them by **reading**, like any starter:
1. `rbp-boot-parent-fcs` (the Maven **parent**): look in its `pom.xml` for `<parent>` (the Boot version lives there - your map says "not in this repo"), `dependencyManagement`, plugin config, `<properties>`.
2. A starter jar: open `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` -> the auto-configuration classes -> their `@ConditionalOn...` -> what beans appear.
3. Use `--debug` or `/actuator/beans` to see which beans come from which jar.
4. Ask a teammate for: the version policy (who upgrades them when Boot moves), and whether they support **Boot 4** yet.

## C. Engineering practices (P7)

### Gradle multi-project (optional batch-app exercise)
```
root build.gradle.kts   -- shared Java, dependency-management, toolchain 21 and test conventions
settings.gradle.kts     -- include("batch-core", "batch-app")
gradle/libs.versions.toml -- ONE version catalog: [versions] [libraries] [plugins]
 |- batch-core (java-library: shared domain and reusable services)
 |- batch-app  (org.springframework.boot plugin; the executable containing the Job, steps, API and entry point) -> batch-core
```
- The lab itself is one `:spring-batch` project inside this repository's larger Gradle build; it is not already split into `core/job/api`. The root `build.gradle.kts` applies common Java 21 and test conventions to all included projects.
- For a modular batch service, keep a single runnable Spring Boot module with the job definitions, JobRepository configuration, API and application entry point. Put reusable domain/library code in a `java-library` module. Split the API into another executable only when it is a separate deployable service that communicates with the batch application through an explicit boundary; do not make modules runnable merely to match a diagram.
- Version catalog: `libs.spring.boot.starter.webmvc` is the accessor for alias `spring-boot-starter-webmvc`; plugins via `alias(libs.plugins.spring.boot)`. Omit a dependency version only when it is managed by the imported Boot BOM.
- `io.spring.dependency-management` + Boot plugin = Boot's BOM is applied, so managed dependencies need no version (the Gradle counterpart of Maven `dependencyManagement`). Boot 4 plugin docs also support Gradle's native `platform(...)`.
- Use `java-library` + `api(...)`/`implementation(...)` in `batch-core` so consumers only see what you intend to expose.
- Only the executable module applies `org.springframework.boot` (provides `bootRun` and `bootJar`); library modules use `java-library` and publish a plain jar.
- Handy: `./gradlew :batch-app:dependencies --configuration runtimeClasspath`, `./gradlew :batch-app:dependencyInsight --dependency <name>`, `./gradlew build --scan`, `./gradlew :batch-app:test --tests '*IT'`.
- Annotation processors need their own configuration: `compileOnly` + `annotationProcessor` for Lombok; `annotationProcessor` for MapStruct (order: Lombok, lombok-mapstruct-binding, MapStruct) - see `spring-batch/build.gradle.kts`.
- Toolchain: `java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }` makes every developer and CI use the same JDK.
- Exercise: move shared domain types into `batch-core`, keep one `batch-app` executable with the job and REST trigger, then verify both `:batch-app:test` and `:batch-app:bootRun`.

### SonarQube
- The SonarScanner for Gradle analyzes source, bugs, vulnerabilities, code smells and duplication; coverage is imported from a JaCoCo XML report, not measured by Sonar itself. In a batch project, include the job/processor code and integration-test report rather than excluding whole job packages by default.
- Apply `org.sonarqube` and `jacoco` in the relevant Gradle build, enable the JaCoCo XML report (`jacocoTestReport`), and set `sonar.coverage.jacoco.xmlReportPaths` to the generated report path (for this module, normally `spring-batch/build/reports/jacoco/test/jacocoTestReport.xml`). Set the analysis token through `SONAR_TOKEN` or CI secret storage, never in the build file.
- `sonar.exclusions` removes files from analysis; `sonar.coverage.exclusions` excludes files only from coverage; `sonar.test.exclusions` and `sonar.cpd.exclusions` have their own narrower purposes. Keep exclusions justified and review their effect on the quality gate.
- Quality gates apply configured thresholds (often to new code) for coverage, duplication and ratings. Exercise: generate XML coverage from unit and batch integration tests, run the analysis, and verify the report is imported before evaluating the gate.

### Testing (lab `src/test`)
| Level | Tool | Lab |
|---|---|---|
| Unit | JUnit 5, AssertJ, Mockito | `spring-batch/src/test/.../PaymentProcessorTest` (no Spring context) |
| Batch integration | `@SpringBootTest` + `JobOperator` (or `spring-batch-test`: `@SpringBatchTest`, `JobOperatorTestUtils`, `StepScopeTestUtils`, `MetaDataInstanceFactory`) | `spring-batch/src/test/.../PaymentLoadJobIT` |
| Web | `MockMvc` / `@WebMvcTest` (Boot 4: from `spring-boot-starter-webmvc-test`) | exercise |
| Security | `spring-security-test` (`@WithMockUser`) | when security is on |
| DB | Testcontainers for real PostgreSQL | exercise |

Batch testing rules: run the **whole job** against an embedded DB for the happy path; run **single steps** (`launchStep`) for edge cases; assert counts (`readCount/filterCount/writeCount/skipCount`) and the resulting rows; use `@DynamicPropertySource` to point folders to a temp dir (lab); keep tests independent (clean DB or unique job params).

### Javadoc
`./gradlew :spring-batch:javadoc` -> `spring-batch/build/docs/javadoc`. The lab uses `<p><b>LEARN:</b>` blocks in Javadoc so the code teaches while you read it.

## Exercises
1. Add `@Valid` nested validation and a custom `@ValidFileName` constraint.
2. Add `GET /api/jobs/{name}/executions` using `JobRepository`.
3. Turn the lab into a **2-project** Gradle build (`batch-core`, `batch-app`), keeping the job and REST API in the same runnable application.
4. Add JaCoCo and read the coverage report; add an `@WebMvcTest` for `JobController`.
5. Read the generated `PaymentMapperImpl` and break the Lombok/MapStruct `annotationProcessor` order in `spring-batch/build.gradle.kts` to see the error.
6. Add JaCoCo XML and Sonar analysis for the batch module; keep the token in an environment/CI secret.
