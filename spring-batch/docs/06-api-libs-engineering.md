# 06 - API Layer, Supporting Libraries, Engineering Practices

A job-trigger endpoint is an operational boundary, not the job itself: it validates a request, authorizes the caller, submits work, and gives the caller a way to observe progress. Since a batch run can outlive the HTTP request, `202 Accepted` is often the appropriate response. Keep controllers focused on HTTP concerns and return DTOs rather than persistence entities.

## A. API layer (P5)

### Spring Web MVC
- Request flow: `DispatcherServlet` -> `HandlerMapping` -> controller -> `HttpMessageConverter` (JSON) -> response.
- `@RestController` = `@Controller` + `@ResponseBody`. Keep controllers **thin**: validate, delegate to a service, map to a DTO.
- Status codes matter: `202 Accepted` for "started, not finished" (lab); `400` validation; `404` unknown id; `409` already running.
- DTO packages in your project: `dto/request`, `dto/request/response`. DTOs are the API contract; **never expose JPA entities** (lazy loading, accidental fields, coupling).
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

### JEXL (`rbp-boot-starter-jexl-fcs`)
- Apache Commons **JEXL** = a small expression language evaluated at runtime: `"amount > 1000 && currency == 'SGD'"` against a context (`JexlContext`).
- Used for configurable business rules / derived values without recompiling. Your note says "confirm by searching for usages": search for `JexlEngine`, `createExpression`, `evaluate`.
- Security: **never evaluate expressions from untrusted input**; restrict with `JexlPermissions` (JEXL 3.3+ sandboxing). Cache compiled expressions - parsing per item is slow.
- Do not confuse with Spring's **SpEL** (`#{...}`), used in `@Value("#{jobParameters[...]}")`.

### Internal shared starters (`rbp-boot-starter-base-fcs`, `ms-rbp-customers-fcs-core`, `rbp-boot-parent-fcs`)
They are not documented publicly - learn them by **reading**, like any starter:
1. `rbp-boot-parent-fcs` (the Maven **parent**): look in its `pom.xml` for `<parent>` (the Boot version lives there - your map says "not in this repo"), `dependencyManagement`, plugin config, `<properties>`.
2. A starter jar: open `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` -> the auto-configuration classes -> their `@ConditionalOn...` -> what beans appear.
3. Use `--debug` or `/actuator/beans` to see which beans come from which jar.
4. Ask a teammate for: the version policy (who upgrades them when Boot moves), and whether they support **Boot 4** yet.

## C. Engineering practices (P7)

### Gradle multi-project (your `-core`, `-job`, `-api`)
```
root build.gradle.kts   -- plugins "apply false", allprojects{version}, subprojects{ java + dependency-management + toolchain 21 + JUnit platform + spring-boot-starter-test }
settings.gradle.kts     -- include("core", "job", "api")
gradle/libs.versions.toml -- ONE version catalog: [versions] [libraries] [plugins]
 |- core  (java-library: entities, repositories, shared config)     <- implementation(project(":core")) in job and api
 |- job   (org.springframework.boot plugin; runnable)    -> core
 |- api   (org.springframework.boot plugin; runnable)    -> core
```
- Version catalog: `libs.spring.boot.starter.webmvc` is the accessor for alias `spring-boot-starter-webmvc`; plugins via `alias(libs.plugins.spring.boot)`. Aliases without `version` rely on the Boot BOM.
- `io.spring.dependency-management` + Boot plugin = Boot's BOM is applied, so managed dependencies need no version (the Gradle counterpart of Maven `dependencyManagement`). Boot 4 plugin docs also support Gradle's native `platform(...)`.
- Use `java-library` + `api(...)`/`implementation(...)` in `core` so consumers only see what you intend to expose.
- Only runnable modules apply `org.springframework.boot` (gives `bootRun`, `bootJar`); library modules should not (`bootJar` disabled / plain `jar`).
- Handy: `./gradlew :job:dependencies --configuration runtimeClasspath` (explains clashes behind your `exclude(...)`), `./gradlew :job:dependencyInsight --dependency <name>`, `./gradlew build --scan`, `./gradlew :job:test --tests '*IT'`.
- Annotation processors need their own configuration: `compileOnly` + `annotationProcessor` for Lombok; `annotationProcessor` for MapStruct (order: Lombok, lombok-mapstruct-binding, MapStruct) - see `spring-batch/build.gradle.kts`.
- Toolchain: `java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }` makes every developer and CI use the same JDK.

### SonarQube
- Measures bugs, vulnerabilities, code smells, duplication and **coverage** (from JaCoCo XML: the Gradle `jacoco` plugin (`jacocoTestReport` with `xml.required = true`), `sonar.coverage.jacoco.xmlReportPaths`).
- `sonar.exclusions` (don't analyse), `sonar.coverage.exclusions` / `sonar.test.exclusions` / `sonar.cpd.exclusions`. Your project has "heavy exclusions for config, service, step...": it means the quality gate coverage is computed on a small part of the code. Know that this is a **team agreement, not free coverage** - a good exercise is to measure what real coverage would be.
- Quality gate = pass/fail thresholds on *new* code (coverage, duplication, ratings).

### Testing (lab `src/test`)
| Level | Tool | Lab |
|---|---|---|
| Unit | JUnit 5, AssertJ, Mockito | `PaymentProcessorTest` (no Spring, milliseconds) |
| Batch integration | `@SpringBootTest` + `JobOperator` (or `spring-batch-test`: `@SpringBatchTest`, `JobOperatorTestUtils` (Batch 6; was `JobLauncherTestUtils`), `StepScopeTestUtils`, `MetaDataInstanceFactory`) | `PaymentLoadJobIT` |
| Web | `MockMvc` / `@WebMvcTest` (Boot 4: from `spring-boot-starter-webmvc-test`) | exercise |
| Security | `spring-security-test` (`@WithMockUser`) | when security is on |
| DB | Testcontainers for real PostgreSQL | exercise |

Batch testing rules: run the **whole job** against an embedded DB for the happy path; run **single steps** (`launchStep`) for edge cases; assert counts (`readCount/filterCount/writeCount/skipCount`) and the resulting rows; use `@DynamicPropertySource` to point folders to a temp dir (lab); keep tests independent (clean DB or unique job params).

### Javadoc
`./gradlew :spring-batch:javadoc` -> `spring-batch/build/docs/javadoc`. The lab uses `<p><b>LEARN:</b>` blocks in Javadoc so the code teaches while you read it.

## Exercises
1. Add `@Valid` nested validation and a custom `@ValidFileName` constraint.
2. Add `GET /api/jobs/{name}/executions` using `JobRepository`.
3. Turn the lab into a **3-project** Gradle build (`core`, `job`, `api`) - the quickest way to understand your work repo.
4. Add JaCoCo and read the coverage report; add an `@WebMvcTest` for `JobController`.
5. Read the generated `PaymentMapperImpl` and break the Lombok/MapStruct `annotationProcessor` order in `spring-batch/build.gradle.kts` to see the error.
