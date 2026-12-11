# ADR-002: Object storage: SeaweedFS active, S3 API only (MinIO was the default until its image became unavailable)

| | |
|---|---|
| **Status** | Accepted; **amended 2026-12-11: fallback triggered, SeaweedFS is the active backend** (see Amendment below) |
| **Date** | 2026-12-11 |
| **Decided by** | Project owner (spec review, Q1; amendment approved 2026-12-11) |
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

- The object-store conformance suite (`tests/integration/object_store/`) passes on the active backend in CI (SeaweedFS, per the amendment) and on SeaweedFS's replacement once, with the result documented, if a fallback ever happens.
- Switching `STORAGE_BACKEND` requires no application-configuration change; the suite is endpoint-agnostic.
- A CI check fails if `minio` or `seaweed` is imported or invoked outside `infrastructure/` and `scripts/init_*`.
- Runbook `docs/runbooks/rb-storage-backend-switch.md` exists and has been rehearsed once.

## Alternatives considered

| Option | Why not chosen |
|---|---|
| MinIO (original choice) | Chosen originally, then withdrawn: the community server repository is archived and no official image is pullable (Amendment, 2026-12-11) |
| Garage | Lightweight and S3-compatible, but less commonly used with Spark, Iceberg and Trino; evaluated only if the active backend hits a fallback trigger |
| Ceph RGW | Production-grade, but too heavy for a 16 GB laptop |
| HDFS from day one | Heavy; covered separately in M7 |
| Local filesystem | Not representative of a data lake; no S3 semantics |

---

## Amendment 2026-12-11: fallback triggered; SeaweedFS is the active backend

| | |
|---|---|
| **Status** | Accepted |
| **Date** | 2026-12-11 |
| **Decided by** | Project owner (implementation-time review of the Milestone 1 storage task) |
| **Spec references** | §6.1, §13, §15.4.1, §18 (M1) |

### Trigger

Decision point 2 named three triggers. The first one — *a reliable MinIO community image is unavailable* — is met. Evidence gathered on 2026-12-11 from a Windows 11 / Docker Desktop host:

| Check | Result |
|---|---|
| `docker manifest inspect quay.io/minio/minio:latest` | `no such manifest: quay.io/minio/minio:latest` |
| `docker manifest inspect quay.io/minio/minio:RELEASE.2025-10-15T17-29-55Z` | `no such manifest` |
| `docker pull quay.io/minio/minio:RELEASE.2025-09-07T16-13-09Z` | `401 Unauthorized`; anonymous pull of `quay.io/minio/minio` is not permitted |
| `docker manifest inspect docker.io/minio/minio:*` (4 tags, including `latest`) | `denied: requested access to the resource is denied` |
| `github.com/minio/minio` | repository archived by its owner on 2026-04-25; read-only |
| Upstream release `RELEASE.2025-10-15T17-29-55Z` (security fix) | no corresponding image was ever published; issue #21647 (asking for one) was closed as "working as intended" |

A digest-pinned image, as decision point 1 requires, therefore cannot be guaranteed any more, and future security fixes will not be published as images. Mirror images published by third parties were rejected as a supply-chain decision that this ADR does not cover.

### Decision

1. **SeaweedFS is the active object store**, pinned by tag and digest in `infrastructure/VERSIONS.md` (`chrislusf/seaweedfs:4.57`, digest `sha256:ac75168c58bd25cb9a01ae7e41647373c53a20894ed5696f3aa2d17f12a29e6f`).
2. **MinIO is recorded as unavailable** and is no longer maintained in this repository. `infrastructure/compose/storage-minio.yml` does not exist while the trigger stands.
3. **No standby backend is maintained for now.** The conformance suite stays endpoint-agnostic (`S3_ENDPOINT` / `STORAGE_BACKEND`), so a future replacement is a configuration and infrastructure change, not a code change. **Garage** — the alternative kept for this purpose — is evaluated only if SeaweedFS itself meets a fallback trigger (image unavailable, unpatched high/critical CVE beyond 30 days, or a conformance failure for a needed capability).
4. **The S3-API-only rule is unchanged** (decision point 3). SeaweedFS's filer API and backend tools remain forbidden in application code; they are allowed only in `infrastructure/storage/seaweedfs/` and `scripts/init_*`.
5. **Per-component users and bucket-scoped permissions** are generated for the **active backend** from `infrastructure/storage/access-matrix.yaml` (as amended by [ADR-024](ADR-024-bucket-per-layer.md)).

### Consequences

**Positive**
- The project keeps a digest-pinned, actively published S3 backend, which is what Milestone 1 needs.
- Only one backend has to be kept working, which removes the "two backends to maintain" risk noted above.
- The design that made the switch cheap — one endpoint, environment-driven configuration, S3 API only, bucket-scoped permissions — is now proven by an actual switch rather than by intent.

**Negative / risks**
- There is no pre-validated fallback. If SeaweedFS fails, the next backend (Garage) has to be validated from scratch.
- SeaweedFS's S3 feature set is smaller than MinIO's. Capabilities the platform relies on are now pinned by the conformance suite, and any gap is a trigger to re-evaluate rather than something to work around in application code.
- Documentation and CI that named MinIO must say "active backend" (done in §15.4.1, §18 and ADR-024).

### Verification

- `storage-seaweedfs.yml` runs the pinned tag **and digest**.
- `init_object_store.py` creates all five buckets against SeaweedFS, and a second run is harmless.
- Conformance items 1–3 and 8 pass against SeaweedFS, including per-component `403` checks on every cell of the access matrix.
- The backend-specific import check (CI) still reports no `minio` or `seaweed` import outside `infrastructure/` and `scripts/init_*`.

