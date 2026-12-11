# ADR-024: One bucket per layer, with bucket-scoped permissions

| | |
|---|---|
| **Status** | Accepted (wording amended 2026-12-11: policies are generated for the active backend) |
| **Date** | 2026-12-11 |
| **Decided by** | Project owner (spec review, Q14) |
| **Related** | [ADR-002](ADR-002-object-storage.md) (object storage; SeaweedFS active since the 2026-12-11 amendment), [ADR-003](ADR-003-table-formats.md) (table formats) |
| **Spec references** | §6.1, §13, §15.4.1, §15.4.2 of the [technical specification](../architecture/technical-specification.md) |

## Context

The platform's security model is per layer. For example, extractors may write Bronze but must not touch Silver, and Trino may only read.

With a single `lake` bucket, that model depends on **prefix-scoped** policies. MinIO supports these through S3-style IAM policies. SeaweedFS, the accepted fallback (ADR-002), configures S3 permissions per identity and action, and its prefix-level enforcement may not match MinIO's. Access control could therefore behave differently after a backend switch, which defeats the purpose of ADR-002.

Milestone 7 targets Azure Data Lake Storage Gen2, where the usual pattern is one container per layer.

## Decision

Use **five buckets**, one per layer or purpose:

| Bucket | Contents |
|---|---|
| `landing` | External file drops (`external/<dataset>/`), plus `_archive/` and `_rejected/` |
| `bronze` | Batch Bronze (plain Parquet), Iceberg CDC tables (`bronze.*`), `_staging/`, `_dlq/` |
| `silver` | Iceberg namespace `silver` (including quarantine tables) |
| `gold` | Iceberg namespace `gold` |
| `platform` | Streaming checkpoints, Spark event logs, the catalog's fallback warehouse |

Rules:
1. **Permissions are bucket-scoped only.** No policy relies on prefixes, so every S3-compatible backend enforces them the same way.
2. **One source of truth.** `infrastructure/storage/access-matrix.yaml` defines component × bucket × (read, write). The active backend's users and policies (the SeaweedFS `s3.json` identities today) are generated from it.
3. **Bucket names come from environment variables** (`BUCKET_LANDING` … `BUCKET_PLATFORM`) and are never hard-coded.
4. **Iceberg namespaces are created with an explicit `LOCATION`** in their layer's bucket. The catalog `warehouse` (`s3a://platform/warehouse/`) is only a fallback.
5. **Staging stays in the same bucket as its final destination** (`s3a://bronze/_staging/`), so a batch commit is a copy within one bucket and needs no extra permissions.
6. **Retention is enforced by platform jobs**, not bucket lifecycle rules, because lifecycle features differ between backends.

## Consequences

**Positive**
- Identical, testable access control whichever backend is active. Conformance item 8 checks every matrix cell on the active backend.
- A clearer blast radius: a leaked extractor key cannot damage Silver or Gold.
- Storage use per layer is visible straight from per-bucket metrics.
- It maps directly onto ADLS Gen2 in M7: each bucket becomes a container (`abfss://bronze@<account>.dfs.core.windows.net/`).

**Negative / risks**
- Five buckets to create and secure instead of one. This is automated by `init_object_store.py` and the generated policies.
- Moving data between layers is a cross-bucket copy. That is not an issue here: layers are never "moved", they are rebuilt by jobs, and staging stays within the Bronze bucket.
- The lake maintenance job needs read/write on every bucket, which makes it the most privileged component. Its key is used only by that job.

## Verification (Milestone 1 acceptance criteria)

- `init_object_store.py` creates all five buckets on the active backend, and running it again is harmless.
- The active backend's users and policies are generated from `access-matrix.yaml`. Nothing is hand-edited.
- Conformance item 8 passes on the active backend (SeaweedFS, in CI). For each cell, allowed operations succeed and denied ones return `403`.

## Alternatives considered

| Option | Why not chosen |
|---|---|
| Single `lake` bucket with prefix-scoped policies | Access control may not be portable to SeaweedFS (ADR-002) |
| Bucket per source system (`crm`, `policy`, …) | The access boundary that matters is the layer, not the source; it would multiply buckets |
| Bucket per layer **and** per environment (`dev-bronze`, …) | Only one environment exists locally; easy to add later through the bucket-name variables |
