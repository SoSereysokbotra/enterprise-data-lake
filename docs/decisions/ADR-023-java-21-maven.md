# ADR-023: Java 21 LTS and Maven for all Java components

| | |
|---|---|
| **Status** | Accepted |
| **Date** | 2026-12-11 |
| **Decided by** | Project owner (spec review, Q13) |
| **Spec references** | §4.7, §14, §15.1, §15.3, §15.4.3, §15.4.4 of the [technical specification](../architecture/technical-specification.md) |

## Context

ADR-018 introduces a Spring Boot application layer: four business services and `data-api-service`. A Java version and a build tool must be fixed before Milestone 1, so the build, CI and container images can be set up once.

## Decision

1. **Java 21 LTS**, Eclipse Temurin distribution, for the IDE and builds on the host, in CI (`actions/setup-java`) and in container images (`eclipse-temurin:21-jdk` to build, `eclipse-temurin:21-jre` to run).
2. **Maven** is the build tool, with `pom.xml` configuration:
   - `services/pom.xml` is the parent and aggregator (`packaging=pom`), inheriting from `spring-boot-starter-parent`.
   - Modules: `common`, `customer-service`, `policy-service`, `payment-service`, `claims-service`, `data-api-service`, each with its own `pom.xml`.
   - The **Maven Wrapper** (`mvnw`, `mvnw.cmd`) is committed, so every environment uses the same Maven version.
   - Standard plugins: enforcer (Java 21, Maven ≥ 3.9, dependency convergence), surefire (unit tests), failsafe (Testcontainers integration tests), JaCoCo (≥ 70% coverage check), and spring-boot-maven-plugin (layered JARs, service modules only).
3. **Java 21 features used deliberately:** virtual threads for the I/O-bound services (`spring.threads.virtual.enabled=true`).

## Consequences

**Positive**
- Maven's convention-over-configuration keeps build logic minimal, so effort goes into Data Engineering rather than build scripting.
- Java 21 is a mature LTS with broad library support (Spring Boot, Testcontainers, Trino JDBC, Flyway).
- Virtual threads lower per-request memory, which helps the ≤ 350 MB per-service budget.

**Negative / risks**
- Maven is more verbose than Gradle for custom logic. That is acceptable, since little custom build logic is needed.
- Java 21 is not the newest LTS (Java 25 is). An upgrade can come later through a new ADR, and the enforcer rule makes it an explicit change.
- On Windows, `mvnw` needs LF line endings and `mvnw.cmd` needs CRLF. This is enforced through `.gitattributes`.

## Verification (Milestone 1 acceptance criteria)

- `./mvnw -B -ntp verify` passes from a clean clone on Windows (`mvnw.cmd`) and in CI.
- The enforcer fails the build on any Java version other than 21.
- Service images build from the shared Dockerfile template and run within `mem_limit: 384m`.

## Alternatives considered

| Option | Why not chosen |
|---|---|
| Java 25 LTS | Newer, with a shorter ecosystem track record; no feature in it is needed for this project |
| Gradle (Kotlin DSL) | Faster incremental builds and more flexibility, but more build logic to learn and maintain; no advantage for six thin modules |
