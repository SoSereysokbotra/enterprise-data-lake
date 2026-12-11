# ADR-003: Table formats per layer, with append-only Iceberg for CDC Bronze

| | |
|---|---|
| **Status** | Accepted (amended in spec v0.4: CDC Bronze is Iceberg) |
| **Date** | 2026-12-11 |
| **Decided by** | Project owner (spec review, Q3) |
| **Spec references** | §5.2, §6.1–6.6, §7.2, §10.1, §15.4.2 of the [technical specification](../architecture/technical-specification.md) |

## Context

The lake receives data in two ways:
- **Batch extraction** (customers, policies, claims, external files) produces discrete, replaceable batches.
- **Streaming CDC** (payments table CDC, policy outbox events) produces a continuous flow of small micro-batches (every ~30 s) that must be landed exactly once and then applied to Silver as upserts.

Plain Parquet works well for batch Bronze, because a whole batch folder can be overwritten idempotently. For streaming it causes problems:
- Thousands of small files a day
- No atomic commit across files
- Hand-built exactly-once bookkeeping

Silver and Gold need `MERGE`, deletes, schema evolution and snapshot rollback.

## Decision

| Layer | Format | Write pattern |
|---|---|---|
| Batch Bronze | Plain Parquet, partitioned by `ingest_date`, sub-foldered by `batch_id` | Stage, then commit; re-running a batch overwrites the same `batch_id` folder |
| **CDC Bronze** (`bronze.payments_cdc`, `bronze.policy_events`) | **Apache Iceberg**, partitioned by `days(_ingested_at)` | **Append-only**, written by Spark Structured Streaming |
| Silver | Apache Iceberg | `MERGE` (upsert), guarded by source version; written by batch jobs and, for CDC entities, by the same streaming job |
| Gold | Apache Iceberg | Single-commit publish (`INSERT OVERWRITE` / `MERGE`) after the DQ gate |

**What "append-only" means for CDC Bronze:**
- Content is never updated or merged, and no single rows are deleted.
- Allowed operations:
  - `append` (streaming writes)
  - `replace` (compaction, which rewrites files without changing rows)
  - `delete` of whole partitions past the retention period (metadata-only)
- An M4 test checks the snapshot history for exactly these operation types.

**Streaming write protocol (per micro-batch, in `foreachBatch`):**
1. Append the events to the Iceberg Bronze table with the snapshot properties `edl.stream-query` and `edl.stream-epoch`. Skip the append if a snapshot with the same `(query, epoch)` already exists. This makes the append exactly-once.
2. `MERGE` the deduplicated latest version per key into Silver, guarded by `_source_version` (LSN or `event_id`). This is idempotent and safe under reordering.
3. The Spark checkpoint advances only after both steps succeed.

## Consequences

**Positive**
- Atomic micro-batch commits and exactly-once Bronze through Iceberg snapshot metadata, with no custom manifest files.
- Small-file problems are solved by scheduled compaction, without breaking append-only semantics.
- CDC Bronze is queryable from Trino for debugging ("show me every change to payment 1001").
- One table format and catalog for everything the streaming job touches.

**Negative / risks**
- Iceberg and the Hive Metastore catalog are needed by M4 at the latest. They are already planned for M2, so this adds no new component.
- Nightly compaction and snapshot expiry are mandatory. Snapshots carrying `edl.stream-epoch` are kept for at least the Kafka retention period (7 days), so the exactly-once check keeps working.
- Two Bronze formats (plain Parquet for batch, Iceberg for CDC). This is accepted, because batch Bronze stays simple in M1.

## Alternatives considered

| Option | Why not chosen |
|---|---|
| Plain Parquet for CDC Bronze | Small files, no atomic commit, exactly-once bookkeeping by hand |
| Iceberg for all Bronze, including batch | More complexity in M1 (the catalog would be needed on day one) for little gain; can be revisited later |
| Delta Lake | Weaker fit with the Trino/Hive Metastore stack chosen here |
| Kafka as the only CDC history | Retention is 7 days, so it cannot be the long-term replay source |
