# Runbook: switch the object-store backend

| | |
|---|---|
| **When** | The active backend (SeaweedFS) meets a fallback trigger (ADR-002, spec §15.4.1) |
| **Owner** | Platform engineer |
| **Duration** | Half a day to validate a new backend; under an hour to cut over once it is validated |
| **Data loss** | None if the steps are followed: Bronze is replayable from the sources, and everything else is rebuilt from Bronze |

## 1. Confirm the trigger

Switch only if **one** of these is true, and write down the evidence (links, CVE id, failing test):

1. The pinned SeaweedFS image (`infrastructure/VERSIONS.md`) can no longer be pulled, or no
   maintained build exists for a fix the platform needs.
2. A high or critical CVE in the image has had no patched image for 30 days.
3. The conformance suite (`tests/integration/object_store/`) fails on SeaweedFS for a
   capability the platform needs.

If none is true, stop here: a backend switch is not a routine upgrade. For a new SeaweedFS
version, update the digest in `storage-seaweedfs.yml` and `VERSIONS.md`, then run step 5.

## 2. Pick and pin the replacement

Garage is the recorded candidate (ADR-002). For the chosen backend `<new>`:

- Pin its image by **tag and digest**, and add a row to `infrastructure/VERSIONS.md` with the date and reason.
- Check that its S3 API supports what the platform uses: path-style addressing, multipart
  upload, `ListObjectsV2` pagination, `CopyObject` and `DeleteObjects`. Spark, Iceberg and
  Trino must work through `s3a://`.

## 3. Add the backend-specific parts (and nothing else)

Everything backend-specific lives in `infrastructure/` and `scripts/init_*`. Application
code never changes; `scripts/check_storage_portability.py` enforces this in CI.

1. **Compose file:** `infrastructure/compose/storage-<new>.yml`, with:
   - one service in the `lake` profile;
   - the S3 API on port 9000, published only on `127.0.0.1` (`S3_HOST_PORT`), because every
     component uses `S3_ENDPOINT=http://object-store:9000`;
   - the network alias `object-store`;
   - every other port kept inside the Docker network;
   - telemetry switched off;
   - automatic bucket creation off.

   Copy the healthcheck and memory limit pattern from `storage-seaweedfs.yml`.
2. **Identities:** add `render_<new>()` to `scripts/init_storage_identities.py` and register
   it in `RENDERERS` and `OUTPUT_PATHS`. It must turn `infrastructure/storage/access-matrix.yaml`
   into the new backend's users and bucket policies, written under
   `infrastructure/storage/<new>/generated/`, which is git-ignored because it holds secrets.
   If the backend creates keys through an admin API instead of a file, the script calls
   that API. That is allowed here, never in application code.
3. Add a unit test for the renderer next to `tests/unit/test_storage_identities.py`.

## 4. Bring the new backend up empty

```bash
# .env: STORAGE_BACKEND=<new>   (selects infrastructure/compose/storage-<new>.yml)
docker compose --profile lake down                 # stops SeaweedFS; its volume is kept
uv run scripts/init_storage_identities.py
docker compose --profile lake up -d --wait
uv run scripts/init_object_store.py                # the five buckets, through the S3 API
```

## 5. Run the conformance suite

```bash
uv run pytest -m integration tests/integration/object_store
```

Every item must pass, including item 8: every cell of the §6.1 access matrix, allowed
operations succeed and denied ones return `403`. A failure means the backend is not
suitable. Go back to SeaweedFS (set `STORAGE_BACKEND=seaweedfs`, run steps 4 and 5) and
record the result in ADR-002.

## 6. Restore the data

Choose one.

- **Replay from the sources (preferred, proves replayability).** Delete the batch history
  so that the watermarks restart from 1970, then extract everything again:
  ```bash
  docker compose exec platform-meta-db psql -U postgres -d platform_meta \
    -c "TRUNCATE ingestion_watermarks, batch_runs"
  uv run python -m ingestion.extract --all
  ```
  Bronze history that no longer exists in the sources (rows changed since) is lost this
  way. If Bronze must keep it, use the copy below.
- **S3-to-S3 copy.** Start the old backend on another host port, then copy each bucket with
  any S3 tool, e.g. `rclone sync old:bronze new:bronze` for `landing`, `bronze`, `silver`,
  `gold` and `platform`. Use admin keys on both sides. `platform_meta` stays as it is,
  because object keys do not change.

## 7. Verify end to end

```bash
uv run pytest -m integration          # roles, generator, extractors, conformance
uv run python -m ingestion.extract --all
```

The extractor tests check Bronze content, idempotent re-runs and the commit protocol. From
M2 on, also run the end-to-end suite (seed → Bronze → Silver → Gold → reconciliation).

## 8. Record it

- ADR-002: add an amendment with the trigger, its evidence, the conformance result and the date.
- `infrastructure/VERSIONS.md` and spec §15.4.1: the new active backend.
- Remove `storage-seaweedfs.yml` and the SeaweedFS renderer only once the new backend has
  run for a full milestone. Until then, switching back is steps 4–5 with `STORAGE_BACKEND=seaweedfs`.
