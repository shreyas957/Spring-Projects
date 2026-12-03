# 05 - Spring Boot Core (Boot 4.2): Config, Profiles, Secrets, Actuator, Security, Logging

Boot assembles infrastructure conditionally from the classpath, configuration, and application beans. Understanding those conditions helps explain why adding a starter changes behavior, why custom beans replace defaults, and how the same artifact can run safely across environments. Use `--debug` and the condition report to investigate before adding more configuration.

## 1. Auto-configuration
- `@SpringBootApplication` = `@Configuration` + `@EnableAutoConfiguration` + `@ComponentScan(basePackages = app package)`. Your project uses `scanBasePackages = ...` to also scan shared internal packages (e.g. from internal starters).
- Auto-configuration classes are listed in `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` inside each jar. They are `@ConditionalOnClass / OnBean / OnMissingBean / OnProperty`, i.e. **"back off if you define your own"** (the reason our `DataSourceConfig` replaces Boot's datasource).
- **Excluding**: `spring.autoconfigure.exclude=<fully.qualified.Config>` (your project excludes several, e.g. Security) or `@SpringBootApplication(exclude=...)`.
- **See what happened**: run with `--debug` (conditions report: "positive/negative matches") or Actuator `/actuator/conditions`. This is THE tool to learn an unknown project.
- **Boot 4 modularization**: Boot 3's one big `spring-boot-autoconfigure` was split into per-technology modules (e.g. `spring-boot-batch-jdbc`, `spring-boot-jdbc`, `spring-boot-hibernate`, `spring-boot-webmvc`...). Consequences: new starters (`spring-boot-starter-webmvc`, `-batch-jdbc`, `-flyway`...), many auto-config/test annotation classes moved packages, and test slices need their own test starters.

## 2. Externalized configuration
Property sources, **later wins** (simplified, highest first):
1. command line `--key=value`
2. `SPRING_APPLICATION_JSON`, system properties (`-Dkey=value`), **OS environment variables** (`LAB_FEED_CHUNK_SIZE`)
3. config data files: `application-{profile}.properties/yml` over `application.properties/yml`; files outside the jar over inside
4. `@PropertySource`, defaults

- Locations: `spring.config.location` **replaces** the default search paths (your project: `config/fcs-hk/batch/<env>/`); `spring.config.additional-location` **adds**; `spring.config.import=optional:file:./extra.properties` imports more.
- **Relaxed binding**: `lab.feed.chunk-size` = `lab.feed.chunkSize` = env `LAB_FEED_CHUNKSIZE`/`LAB_FEED_CHUNK_SIZE`.
- `@Value("${key:default}")` for a single value; **`@ConfigurationProperties(prefix)`** for structured, typed, validated, documented config (lab `FeedProperties` record). Add `@Validated` + constraints to fail fast on bad config.
- `spring-boot-configuration-processor` (annotation processor) generates `META-INF/spring-configuration-metadata.json` => IDE auto-complete + docs for your properties. Add it as `annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")` (Lombok first).
- Placeholders `${other.key}`; secrets never in git.

## 3. Profiles and environment promotion
Your repo has `sit`, `uat`, `uat2`, `prod`, `dr` folders.
- Activate: `--spring.profiles.active=uat` / env `SPRING_PROFILES_ACTIVE`. Profile files overlay the base file.
- `@Profile("prod")` on beans; `spring.profiles.group.prod=prod,metrics` for bundles.
- Promotion = the **same artifact** (jar) moves sit -> uat -> prod; **only config differs**. Anti-patterns: building a jar per environment; hard-coded hostnames in code; prod-only code paths nobody tested.
- `dr` (disaster recovery) configs must be kept in sync and **exercised** - a DR config that is never run is a guess.
- Lab: `application-postgres.properties` overrides the datasources.

## 4. Jasypt (encrypted properties) - what your notes flagged
```properties
db.password=ENC(Zm9vYmFy...)          # ciphertext in the file
jasypt.encryptor.password=...         # the key that decrypts it  <-- the weak point
```
- `@EnableEncryptableProperties` (jasypt-spring-boot) wraps property sources so `ENC(...)` values are decrypted transparently.
- **The separate work-project configuration notes flag `jasypt.encryptor.password` in plaintext in `sit/config/application.properties`.** If that is still true, anyone with the file has both key and ciphertext. Supply it from outside the repository - for example through a protected environment variable, mounted secret, or platform secret store - and plan key rotation and separate keys per environment. Verify the current deployment configuration before treating this observation as current.
- Better still: don't keep static secrets at all - fetch them at runtime from a secrets manager such as HashiCorp Vault (Spring Cloud Vault / Spring Vault, short-lived dynamic DB credentials).
- Compatibility: confirm the jasypt-spring-boot release you use supports Boot 4 / Spring 7 before upgrading (it is a third-party library, not part of Boot).
- Lab does not include Jasypt on purpose (keeps the build on first-party Spring only); to try it: add the starter, create `ENC(...)` with the Jasypt CLI, set the password via env var.

## 5. Actuator
- Endpoints are **secure by default**: only `health` over HTTP. You choose: `management.endpoints.web.exposure.include=health,info,metrics`.
- Your project exposes only `health` and `shutdown`. **`shutdown` is dangerous**: it stops the app with one POST - it should be off, or protected by auth/network rules.
- `health` groups: liveness/readiness for Kubernetes (`management.endpoint.health.probes.enabled=true`). Custom `HealthIndicator` beans add checks.
- `metrics` (Micrometer): JVM, Hikari (`hikaricp.connections.*`), HTTP, Spring Batch (`spring.batch.job`, `spring.batch.step`). Export to Prometheus/OTLP (Boot 4.2 can configure OTLP once under `management.opentelemetry.otlp` for traces, logs, metrics).
- Separate management port: `management.server.port=8081`.

## 6. Spring Security (your project excludes its auto-config)
- The lab trigger API has no application-level authentication configured. In the separate work-project notes, Spring Security auto-configuration is excluded; if that remains true, the API has no authentication unless an upstream gateway, mTLS, network policy, or equivalent control provides it.
- Questions to answer for any exposed batch trigger: who may start a job? Is the endpoint reachable from outside the cluster? Is there rate/concurrency control? Are inputs validated (lab rejects path traversal)?
- Basics worth knowing: `SecurityFilterChain` bean (no more `WebSecurityConfigurerAdapter`), `authorizeHttpRequests`, method security `@PreAuthorize`, CSRF only matters for browser sessions, stateless APIs use tokens (JWT/OAuth2 resource server). `spring-security-test` gives `@WithMockUser`.

## 7. @EnableAsync and @EnableJpaAuditing
Both are "switches": they register infrastructure (proxy post-processor / auditing listener). Without them `@Async` runs synchronously and `@CreatedDate` stays null - a classic "why is this null" bug. Details in 03 and 04.

`@Async` and `@Transactional` are proxy-based: self-invocation does not cross the proxy, so the annotation may not take effect. An async `void` method also cannot return its eventual exception to the HTTP caller; log failures and expose execution state through a durable, observable mechanism.

## 8. Logging with Logback
- Boot logs via SLF4J -> Logback by default. `logging.level.<package>=DEBUG`, `logging.file.name`, `logging.pattern.*`.
- `logging.config=classpath:logback.xml` (your project) points to an explicit file; `logback-spring.xml` (lab) is read by Boot early and supports `<springProfile>` and `<springProperty>`.
- `@Slf4j` (Lombok) creates `log`. Use parameterised messages: `log.info("x {}", v)`. Never log secrets or full payloads of customer data.
- **MDC** adds context to every line: `MDC.put("jobExecutionId", ...)` + `%X{jobExecutionId}` in the pattern; propagate to async threads with a `TaskDecorator`.
- Rolling files: `SizeAndTimeBasedRollingPolicy`; in containers log to stdout instead.

## Exercises
1. Run with `--debug`; find why `DataSourceAutoConfiguration` shows "did not match" in the lab.
2. Override `lab.feed.chunk-size` through (a) properties, (b) env var, (c) `--` argument; confirm the precedence order.
3. Add `@Validated` + `@Min(1)` to `FeedProperties.chunkSize` and start with `0`.
4. Add `jasypt` (or Vault) for the DB password; keep the key out of the repo.
5. Add `<springProfile name="prod">` with a rolling file appender.


## Where to look and what to try

- `BatchLabApplication`, `DataSourceConfig`, and `FeedProperties`: application setup, explicit infrastructure, and typed configuration.
- `application.properties` and `application-postgres.properties`: defaults and profile-specific database settings.
- `AsyncConfig` and `JobTriggerService`: executor and asynchronous launch behavior.
- Run with `--debug` to inspect auto-configuration; compare property overrides from a profile, environment variable, and command line.
