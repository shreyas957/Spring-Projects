# 05 - Spring Boot Configuration and Application Infrastructure

## Start with the concept: Boot assembles an application from conditions

Spring Boot provides sensible infrastructure when the classpath, configuration, and existing beans indicate that a feature is wanted. Auto-configuration is conditional, not magical: it examines available classes, properties, and beans, then creates defaults only when its conditions match. Defining an application-specific bean can cause a default to back off.

This model helps explain why adding a starter can change application behavior and why an explicit configuration can replace a default. When something unexpected appears or fails to appear, inspect the condition evaluation report (`--debug`) and the beans/configuration actually loaded before adding more configuration.

In Boot 4, many auto-configuration areas are separated into technology-specific modules and starters. When migrating or following a tutorial, confirm the starter, package, and configuration API against the version being used.

## Configuration is how one artifact runs in different environments

The application should usually be the same artifact in development, test, staging, and production. Environment-specific endpoints and credentials are supplied through configuration rather than branches in application code. Spring Boot combines property sources according to precedence, with command-line arguments and environment/system inputs overriding ordinary config files in common deployments.

Profiles are useful for selecting environment-specific beans or property files, but should not become a way to build different application logic for every environment. Keep configuration typed and validated where possible:

```java
@ConfigurationProperties(prefix = "lab.feed")
public record FeedProperties(int chunkSize, int skipLimit, Paths paths) {
    // Validate configuration so invalid values fail at startup.
}
```

`@Value` suits a small number of individual values. `@ConfigurationProperties` makes a related set of settings discoverable, type-safe, and amenable to validation. Environment-variable names use relaxed binding conventions; verify the exact name where values are deployment-critical.

Important location distinctions:

- `spring.config.location` replaces the default config search locations.
- `spring.config.additional-location` adds locations to the defaults.
- `spring.config.import` imports additional configuration resources.

Avoid putting credentials in source control, build logs, job parameters, or diagnostic output. Encrypted text alone is not protection if the decryption key is stored beside it.

## Secrets need a trust boundary

An encrypted-property library can decrypt a value during configuration binding, but it cannot protect a key that is also committed in plaintext. Supply keys through a secret manager, protected environment injection, or mounted secret with suitable access controls. Prefer short-lived or dynamically issued credentials where the platform supports them. Confirm that any third-party encryption integration supports the Boot and Spring versions in use.

The lab does not include Jasypt. That keeps optional security exercises out of the default runtime and avoids implying that encryption at rest in a properties file solves secret management.

## Actuator and logging make runtime behavior observable

Actuator endpoints expose operational information such as health and metrics. Exposure and authorization are separate concerns: an endpoint should not be reachable by an untrusted caller simply because it is useful for monitoring. Keep the exposed set minimal, protect the management network, and do not expose destructive operations such as shutdown without a strong reason and controls.

Metrics can reveal request latency, pool saturation, and Batch activity. Use them with logs and repository execution history: metrics describe trends, while a specific job execution describes one run.

Logging should support diagnosis without leaking secrets or sensitive record payloads. Structured identifiers such as job execution IDs make logs easier to correlate. MDC is thread-local, so async launch requires an explicit context propagation strategy if correlation values should follow the job to its worker thread. In container environments, logging to stdout is often simpler than managing local rolling files.

The lab uses `logback-spring.xml`, which allows Spring profile and property-aware configuration. Parameterized SLF4J logging avoids unnecessary string construction:

```java
log.info("Starting job {} for {}", jobName, key);
```

## Async is a threading choice, not a durability guarantee

`@EnableAsync` activates proxy-based asynchronous method execution. An `@Async` call runs on an executor thread only when it crosses the Spring proxy; self-invocation bypasses the proxy. Use a named, bounded executor so work and resource use are controlled. Async `void` calls cannot return a job result or exception to the request thread, so persist or expose the execution identity and record failures in a durable, observable place.

Batch job execution state belongs in the Batch repository; do not confuse it with the executor's lifecycle or an in-memory lookup cache.

## Security belongs at clear boundaries

The lab's trigger API is an educational example, not a production security policy. A production service should authenticate callers, authorize which jobs and parameters they may submit, validate file names and paths, rate-limit or otherwise control launches, and audit who initiated each execution.

Adding Spring Security activates defaults, but defaults are not a complete authorization design. Define explicit rules for job endpoints and Actuator. CSRF decisions depend on the authentication style and client; do not disable it merely because an endpoint accepts JSON. For bearer-token APIs, configure and test a resource-server trust relationship. Async execution does not automatically preserve the request's security context; pass the minimal audited caller identity as explicit job metadata if needed.

## Where to look and what to try

- `BatchLabApplication`: application entry point and enabled infrastructure.
- `FeedProperties`: typed feed settings.
- `AsyncConfig`: executor.
- `application.properties` and `application-postgres.properties`: environment configuration.
- `logback-spring.xml`: logging.

Exercises: inspect the auto-configuration report; override a property through multiple sources; add validation to a setting; configure Actuator exposure deliberately; and protect the launch endpoint in an optional security exercise.
