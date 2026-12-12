# Pinned versions

Every container image and toolchain version the platform depends on (spec §15.1, §15.4.4).
Update this file **in the same commit** as any version change, and record why.

## Container images

| Component | Image | Tag | Digest | Pinned on | Notes |
|---|---|---|---|---|---|
| Object storage (active backend, ADR-002) | `chrislusf/seaweedfs` | `4.57` | `sha256:ac75168c58bd25cb9a01ae7e41647373c53a20894ed5696f3aa2d17f12a29e6f` | 2026-12-11 | Replaces MinIO (no pullable community image; ADR-002 amendment). Measured idle RSS ≈ 129 MiB with 5 empty buckets. |
| Source databases: customer, policy, payment (§15.4.5) | `postgres` | `17-alpine` (17.12) | `sha256:69bacad2d537e24ac7f3e54cf875c3f0c2e8a985a40db3f63d27ab777748cd67` | 2026-12-11 | Same image for all three. Measured idle ≈ 31–37 MiB each. |
| Platform metadata database (§3.2, §5.1) | `postgres` | `17-alpine` (17.12) | `sha256:69bacad2d537e24ac7f3e54cf875c3f0c2e8a985a40db3f63d27ab777748cd67` | 2026-12-12 | `platform_meta` (watermarks, batch runs, DQ results), in the `sources` and `apps` profiles. Same image and role layout (`platform_owner`, `platform_app`, `platform_extract`). Schema applied by `ingestion.metadata`, not Flyway. |
| Source database: claims (§15.4.5) | `mongo` | `8.0` (8.0.40) | `sha256:a41c17abd625b1417858c7c316906cf295f219a8d2fa19340b96be04b3233908` | 2026-12-11 | WiredTiger cache capped at 0.25 GB. Measured idle ≈ 200 MiB. |
| Java service build stage (§15.4.4) | `eclipse-temurin` | `21-jdk-noble` (21.0.13.1) | `sha256:43151467884a80872f6b3683c08969a8d07188ce3d0c357da52bb7e931c350c1` | 2026-12-11 | Pinned in `infrastructure/docker/java-service/Dockerfile`. Same JDK build as the host toolchain. Installs `unzip`, which mvnw needs to fetch the checksummed `.zip`. |
| Java service runtime (§15.4.4) | `eclipse-temurin` | `21-jre-noble` (21.0.13.1) | `sha256:d8c4be3c3bfbb003cf84ce7ad32dd73533cee8f21bd8a0a1f9a38eaddcdfd443` | 2026-12-11 | All four services; runs as uid 10001. Measured after a smoke test, 384 MiB limit: customer ≈ 258, policy ≈ 284, payment ≈ 292, claims ≈ 210 MiB. |

## Host toolchain (developer machine)

| Tool | Version | Notes |
|---|---|---|
| Python | 3.12 (via `uv`, pinned in `.python-version`) | Must match what the chosen Spark version supports (§15.1) |
| uv | 0.13.x | Runs scripts and manages the Python environment |
| JDK | Eclipse Temurin 21.0.13.1+2 (LTS) | ADR-023; installed as `jdk-21.0.13.10002-hotspot`. The enforcer in `services/pom.xml` rejects any other JDK. Pinned 2026-12-11. |

## Java build (`services/`, §15.4.3)

| Component | Version | Pinned in | Notes |
|---|---|---|---|
| Maven (Maven Wrapper) | 3.9.16 | `services/.mvn/wrapper/maven-wrapper.properties` | `only-script` wrapper, distribution SHA-256 pinned; no global Maven install needed. |
| Spring Boot | 4.1.3 | `services/pom.xml` | Moved from 3.5.16 on 2026-12-11: open-source support for 3.5 ended 2026-06-30. 4.1 is supported until 2027-07-31. Chose 4.1 over 4.2.0, released 2026-11-30, for maturity. Brings Spring Framework 7, Spring Security 7, Jackson 3 and JUnit 6. ADR-023 and §15.4.3 do not pin a Boot line. |
| springdoc-openapi | 3.1.1 | `services/pom.xml` | 3.x line for Spring Boot 4; 3.1.1 is built against Spring Boot 4.1.0. (3.2.x targets Boot 4.2.) |
| Testcontainers | 2.0.5 | `services/pom.xml` | BOM imported into `dependencyManagement` at the version Spring Boot 4.1.3 manages (`testcontainers.version` is inherited, not overridden). 2.x renamed the modules, e.g. `testcontainers-postgresql`. |
| JaCoCo | 0.8.16 | `services/pom.xml` | Coverage report plus the ≥ 70% line check on domain/service packages (§14). |
