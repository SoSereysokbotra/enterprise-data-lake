# Pinned versions

Every container image and toolchain version the platform depends on (spec §15.1, §15.4.4).
Update this file **in the same commit** as any version change, and record why.

## Container images

| Component | Image | Tag | Digest | Pinned on | Notes |
|---|---|---|---|---|---|
| Object storage (active backend, ADR-002) | `chrislusf/seaweedfs` | `4.57` | `sha256:ac75168c58bd25cb9a01ae7e41647373c53a20894ed5696f3aa2d17f12a29e6f` | 2026-12-11 | Replaces MinIO (no pullable community image; ADR-002 amendment). Measured idle RSS ≈ 129 MiB with 5 empty buckets. |

## Host toolchain (developer machine)

| Tool | Version | Notes |
|---|---|---|
| Python | 3.12 (via `uv`, pinned in `.python-version`) | Must match what the chosen Spark version supports (§15.1) |
| uv | 0.13.x | Runs scripts and manages the Python environment |
| JDK | Eclipse Temurin 21 (LTS) | ADR-023; exact update recorded when the Maven build lands (step 4) |

Still to be pinned, at the start of the step that introduces them: Maven Wrapper, Spring Boot, springdoc, Testcontainers (step 4); PostgreSQL and MongoDB images (step 3).
