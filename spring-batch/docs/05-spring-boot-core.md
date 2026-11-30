# 05 - Spring Boot Core (Boot 4.2): Config, Profiles, Secrets, Actuator, Security, Logging

## 1. Auto-configuration
- `@SpringBootApplication` = `@Configuration` + `@EnableAutoConfiguration` + `@ComponentScan(basePackages = app package)`. Your project uses `scanBasePackages = ...` to also scan shared internal packages (e.g. from internal starters).
- Auto-configuration classes are listed in `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` inside each jar. They are `@ConditionalOnClass / OnBean / OnMissingBean / OnProperty`, i.e. **"back off if you define your own"** (the reason our `DataSourceConfig` replaces Boot's datasource).
- **Excluding**: `spring.autoconfigure.exclude=<fully.qualified.Config>` or `@SpringBootApplication(exclude=...)`. This lab does not include Spring Security, so security auto-configuration is absent rather than explicitly excluded.
- **See what happened**: run with `--debug` (conditions report: "positive/negative matches") or Actuator `/actuator/conditions`. This is THE tool to learn an unknown project.
- **Boot 4 modularization**: Boot 3's one big `spring-boot-autoconfigure` was split into per-technology modules (e.g. `spring-boot-batch-jdbc`, `spring-boot-jdbc`, `spring-boot-hibernate`, `spring-boot-webmvc`...). Consequences: new starters (`spring-boot-starter-webmvc`, `-batch-jdbc`, `-flyway`...), many auto-config/test annotation classes moved packages, and test slices need their own test starters.

## 2. Externalized configuration
Property sources, **later wins** (simplified, highest first):
1. command line `--key=value`
2. `SPRING_APPLICATION_JSON`, system properties (`-Dkey=value`), **OS environment variables** (`LAB_FEED_CHUNK_SIZE`)
3. config data files: `application-{profile}.properties/yml` over `application.properties/yml`; files outside the jar over inside
4. `@PropertySource`, defaults

- Locations: `spring.config.location` **replaces** the default search paths; `spring.config.additional-location` **adds**; `spring.config.import=optional:file:./extra.properties` imports more. A separate work application uses `config/fcs-hk/batch/<env>/` as an example external config directory; this lab does not.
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

## 4. Jasypt (encrypted properties) - work-project note
```properties
db.password=ENC(Zm9vYmFy...)          # ciphertext in the file
jasypt.encryptor.password=...         # the key that decrypts it  <-- the weak point
```
- `@EnableEncryptableProperties` (jasypt-spring-boot) wraps property sources so `ENC(...)` values are decrypted transparently.
- **Your note: `jasypt.encryptor.password` is in plaintext in `sit/config/application.properties`.** That defeats the purpose: anyone with the file has key and ciphertext. Fix: supply it from outside the repo - env var `JASYPT_ENCRYPTOR_PASSWORD`, `-Djasypt.encryptor.password`, a mounted secret, or the platform's secret store. Say so to your team (that is what "Flag this to your team" means). Also think about key rotation and different keys per environment.
- Better still: don't keep static secrets at all - fetch them at runtime from a secrets manager such as HashiCorp Vault (Spring Cloud Vault / Spring Vault, short-lived dynamic DB credentials).
- Compatibility: confirm the jasypt-spring-boot release you use supports Boot 4 / Spring 7 before upgrading (it is a third-party library, not part of Boot).
- Lab does not include Jasypt on purpose. In a batch app, a compatible Jasypt property-source integration decrypts values before Spring binds datasource or job configuration; no Spring Batch-specific encryption hook is needed. Verify the library supports the selected Boot/Spring version before adding it. Keep the encryption key outside the repo (for example, `JASYPT_ENCRYPTOR_PASSWORD` from a secret manager); never pass it as a job parameter or log it. Prefer a supported secrets manager and short-lived credentials where available.

## 5. Actuator
- By default, only `health` is exposed over HTTP; exposure is not the same as authentication. This lab exposes `health,info,metrics` and has no Spring Security dependency, so protect the management port/network externally when needed.
- Do not expose `shutdown` casually: it stops the app with one POST and should remain disabled or be protected by authentication and network controls.
- `health` groups: liveness/readiness for Kubernetes (`management.endpoint.health.probes.enabled=true`). Custom `HealthIndicator` beans add checks.
- `metrics` (Micrometer): JVM, Hikari (`hikaricp.connections.*`), HTTP, Spring Batch (`spring.batch.job`, `spring.batch.step`). Export to Prometheus/OTLP (Boot 4.2 can configure OTLP once under `management.opentelemetry.otlp` for traces, logs, metrics).
- Separate management port: `management.server.port=8081`.

## 6. Spring Security (not included in this lab)
- Without a Security starter or upstream gateway, the lab's REST job triggers are unauthenticated. Adding `spring-boot-starter-security` activates Boot's security auto-configuration; in a typical servlet app this means a generated development user/password and default web protections, not a production authorization policy.
- For a batch API, define a `SecurityFilterChain` with explicit `authorizeHttpRequests` rules for job-launch/status endpoints and Actuator. Use method security (`@EnableMethodSecurity`, `@PreAuthorize`) when authorization belongs at the service boundary. For bearer-token APIs, add the OAuth2 resource-server support and configure a real issuer/JWK source.
- CSRF protection is relevant to cookie/session-authenticated browser clients; do not disable it merely because an endpoint is REST. A stateless bearer-token API can use a deliberate stateless configuration. Spring Security context is thread-bound: an `@Async` job launch does not automatically propagate the caller's security context; pass an audited caller identity explicitly if the job needs it.
- Test authorized and denied launch requests with `spring-security-test`; `@WithMockUser` is useful for focused tests but does not replace end-to-end token/configuration checks.

## 7. @EnableAsync and @EnableJpaAuditing
Both are "switches": they register infrastructure (proxy post-processor / auditing listener). Without them `@Async` runs synchronously and `@CreatedDate` stays null - a classic "why is this null" bug. Details in 03 and 04.

## 8. Logging with Logback
- Boot logs via SLF4J -> Logback by default. `logging.level.<package>=DEBUG`, `logging.file.name`, `logging.pattern.*`.
- `logging.config=classpath:logback.xml` can point to an explicit file; this lab's `logback-spring.xml` is read by Boot early and supports `<springProfile>` and `<springProperty>`.
- `@Slf4j` (Lombok) creates `log`. Use parameterised messages: `log.info("x {}", v)`. Never log secrets or full payloads of customer data.
- **MDC** adds context to every line: `MDC.put("jobExecutionId", ...)` + `%X{jobExecutionId}` in the pattern; propagate to async threads with a `TaskDecorator`.
- Rolling files: `SizeAndTimeBasedRollingPolicy`; in containers log to stdout instead.

## Exercises
1. Run with `--debug`; find why `DataSourceAutoConfiguration` shows "did not match" in the lab.
2. Override `lab.feed.chunk-size` through (a) properties, (b) env var, (c) `--` argument; confirm the precedence order.
3. Add `@Validated` + `@Min(1)` to `FeedProperties.chunkSize` and start with `0`.
4. Add `jasypt` (or Vault) for the DB password; keep the key out of the repo.
5. Add `<springProfile name="prod">` with a rolling file appender.
6. Add Spring Security only in an exercise branch: protect `POST /api/jobs/**`, leave the intended health endpoint public, and test both an allowed and denied launch.
