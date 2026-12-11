# ADR-002: Object storage: MinIO by default, SeaweedFS as fallback, S3 API only

| | |
|---|---|
| **Status** | Accepted |
| **Date** | 2026-12-11 |
| **Decided by** | Project owner (spec review, Q1) |
| **Spec references** | §3.2, §6, §13, §15.4.1 of the [technical specification](../architecture/technical-specification.md) |

## Context

The data lake needs S3-compatible object storage that runs locally in Docker on a 16 GB Windows laptop. It must hold:
- Plain Parquet (batch Bronze)
- Apache Iceberg data and metadata (CDC Bronze, Silver, Gold)
- Spark Structured Streaming checkpoints

MinIO is the most common local choice and is well supported by Spark (S3A), Iceberg and Trino. However, in 2025 the MinIO community edition moved to source-only distribution with reduced maintenance, so a reliable, maintained community image cannot be taken for granted. HDFS is planned as a separate learning milestone (M7), not as the day-one store.

## Decision

1. **MinIO is the default** S3-compatible object store. The image is pinned by tag and digest in `infrastructure/VERSIONS.md`.
2. **SeaweedFS (S3 gateway) is the fallback.** We switch if any of these happens:
   - a reliable MinIO community image is unavailable, or
   - a high or critical CVE has no patched image within 30 days, or
   - the object-store conformance suite fails on MinIO for a capability the platform needs.
3. **All application code uses the S3 API only:**
   - Spark, Hadoop, Iceberg, Hive Metastore and Trino address storage with **`s3a://`** URIs.
   - Python components (pyarrow, boto3) use an S3 SDK configured from the same environment variables. They address objects as bucket and key, because `s3a://` is a Hadoop-only URI scheme. It is the same API and the same objects.
   - Backend-specific SDKs, tools and features (MinIO SDK, `mc`, MinIO admin API, bucket notifications, SeaweedFS filer API) are **forbidden in application code**. They are allowed only in `infrastructure/storage/<backend>/` and `scripts/init_*`.
4. **One configuration for both backends:**
   - Both run with the network alias `object-store` on port 9000, so `S3_ENDPOINT=http://object-store:9000` never changes.
   - Switching backends means changing `STORAGE_BACKEND`, which selects the compose file. Application configuration does not change.

## Consequences

**Positive**
- The storage backend can be swapped without code changes, which protects the project from MinIO's distribution changes.
- The same discipline carries over to Azure Data Lake Storage Gen2 (M7), which is also accessed through Hadoop-compatible URIs, so there is little rework.
- It is easy to explain in an interview: "storage is an interface, not a dependency."

**Negative / risks**
- Two backends must be kept working. This is mitigated by the conformance suite: MinIO on every pull request, SeaweedFS once in M1 and then weekly.
- Access-control capabilities differ. MinIO supports prefix-scoped IAM policies, while SeaweedFS's S3 permissions are configured per identity and action and may not enforce prefixes the same way. This is resolved by [ADR-024](ADR-024-bucket-per-layer.md): one bucket per layer, with bucket-scoped permissions, which both backends enforce the same way.
- Users, keys and policies are configured differently per backend. They are isolated in `infrastructure/storage/<backend>/`.

## Verification (Milestone 1 acceptance criteria)

- The object-store conformance suite (`tests/integration/object_store/`) passes on MinIO in CI and on SeaweedFS once, with the result documented.
- Switching `STORAGE_BACKEND` requires no application-configuration change.
- A CI check fails if `minio` or `seaweed` is imported or invoked outside `infrastructure/` and `scripts/init_*`.
- Runbook `docs/runbooks/rb-storage-backend-switch.md` exists and has been rehearsed once.

## Alternatives considered

| Option | Why not chosen |
|---|---|
| Garage | Lightweight and S3-compatible, but less commonly used with Spark, Iceberg and Trino; kept as a secondary option if both chosen backends fail |
| Ceph RGW | Production-grade, but too heavy for a 16 GB laptop |
| HDFS from day one | Heavy; covered separately in M7 |
| Local filesystem | Not representative of a data lake; no S3 semantics |
