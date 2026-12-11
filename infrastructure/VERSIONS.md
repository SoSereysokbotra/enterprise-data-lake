# Pinned versions

Every container image and toolchain version the platform depends on (spec §15.1, §15.4.4).
Update this file **in the same commit** as any version change, and record why.

## Container images

| Component | Image | Tag | Digest | Pinned on | Notes |
|---|---|---|---|---|---|
| Object storage (active backend, ADR-002) | `chrislusf/seaweedfs` | `4.57` | `sha256:ac75168c58bd25cb9a01ae7e41647373c53a20894ed5696f3aa2d17f12a29e6f` | 2026-12-11 | Replaces MinIO (no pullable community image; ADR-002 amendment). Measured idle RSS ≈ 129 MiB with 5 empty buckets. |
| Source databases: customer, policy, payment (§15.4.5) | `postgres` | `17-alpine` (17.12) | `sha256:69bacad2d537e24ac7f3e54cf875c3f0c2e8a985a40db3f63d27ab777748cd67` | 2026-12-11 | Same image for all three. Measured idle ≈ 31–37 MiB each. |
| Source database: claims (§15.4.5) | `mongo` | `8.0` (8.0.40) | `sha256:a41c17abd625b1417858c7c316906cf295f219a8d2fa19340b96be04b3233908` | 2026-12-11 | WiredTiger cache capped at 0.25 GB. Measured idle ≈ 200 MiB. |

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
| Spring Boot | 3.5.16 | `services/pom.xml` | Latest stable 3.x. Spring Boot 4.x exists but ADR-023 and §15.4.3 call for the 3.x parent. |
| springdoc-openapi | 2.10.1 | `services/pom.xml` | 2.x line, built against Spring Boot 3.5.16. |
| Testcontainers | 1.21.4 | `services/pom.xml` | BOM imported into `dependencyManagement`; same version Spring Boot 3.5.16 manages. |
| JaCoCo | 0.8.16 | `services/pom.xml` | Coverage report plus the ≥ 70% line check on domain/service packages (§14). |
