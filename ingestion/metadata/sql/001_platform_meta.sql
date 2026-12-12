-- The platform's own bookkeeping (spec §3.2, §5.1, §8.6).
--
-- Not a source schema: it belongs to the data platform, not to any business system. It is
-- applied by `python -m ingestion.metadata migrate` (once per file), as platform_owner; the
-- jobs then use platform_app (DML only). Flyway stays the services' tool for THEIR databases (§4.1).

-- Highest timestamp already ingested per source entity (spec §5.1 step 1 and 8).
-- The window of a run is [last_watermark - overlap, extraction_start).
CREATE TABLE IF NOT EXISTS ingestion_watermarks (
    source_system  TEXT        NOT NULL,               -- crm, policy, payment, claims
    source_entity  TEXT        NOT NULL,               -- customers, policies, payments, claims
    last_watermark TIMESTAMPTZ NOT NULL,               -- extraction window end of the last COMMITTED batch
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(), -- when the watermark was advanced
    PRIMARY KEY (source_system, source_entity)
);

-- One row per extraction attempt (spec §5.1 step 4, §9.1). A batch is visible to readers only
-- when COMMITTED: RUNNING means "nothing is in Bronze yet", FAILED keeps the previous watermark.
CREATE TABLE IF NOT EXISTS batch_runs (
    batch_id          TEXT        PRIMARY KEY,          -- sha256(source|entity|window_start|window_end)[:16]
    source_system     TEXT        NOT NULL,
    source_entity     TEXT        NOT NULL,
    window_start      TIMESTAMPTZ NOT NULL,
    window_end        TIMESTAMPTZ NOT NULL,
    status            TEXT        NOT NULL,             -- RUNNING, COMMITTED, FAILED
    -- _ingested_at of every record and the ingest_date folder (§6.3). Set by the FIRST attempt
    -- and kept by every retry, so re-running a window rewrites byte-identical files in place.
    ingested_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    contract_version  INT,                              -- data-contract version of the latest attempt
    started_at        TIMESTAMPTZ NOT NULL DEFAULT now(),   -- of the latest attempt
    finished_at       TIMESTAMPTZ,
    row_count         BIGINT,                           -- rows landed in Bronze
    bytes             BIGINT,                           -- Parquet bytes landed (§5.1 step 9)
    files             JSONB,                            -- the batch manifest: Bronze object keys
    cursor            TEXT,                             -- last page cursor, for resumable API paging (§5.1)
    attempt           INT         NOT NULL DEFAULT 1,   -- incremented when the same window is retried
    error             TEXT,                             -- why the last attempt failed
    pipeline_run_id   TEXT,                             -- Airflow run id, when orchestrated (§9)
    CONSTRAINT batch_runs_status_check CHECK (status IN ('RUNNING', 'COMMITTED', 'FAILED')),
    CONSTRAINT batch_runs_window_check CHECK (window_end > window_start)
);

CREATE INDEX IF NOT EXISTS batch_runs_by_entity
    ON batch_runs (source_system, source_entity, window_end DESC);
CREATE INDEX IF NOT EXISTS batch_runs_by_status
    ON batch_runs (status, started_at DESC);

-- Data quality outcomes (spec §8.5, §8.6): one row per (run, entity, rule).
CREATE TABLE IF NOT EXISTS dq_results (
    run_id           TEXT        NOT NULL,              -- batch_id of the Silver run, or a DQ run id
    source_system    TEXT        NOT NULL,
    source_entity    TEXT        NOT NULL,
    rule_id          TEXT        NOT NULL,              -- e.g. CUS-002 (§8.2)
    severity         TEXT        NOT NULL,              -- error, warn
    passed_count     BIGINT      NOT NULL,
    failed_count     BIGINT      NOT NULL,
    checked_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    details          JSONB,                             -- optional sample of failing records
    PRIMARY KEY (run_id, source_system, source_entity, rule_id),
    CONSTRAINT dq_results_severity_check CHECK (severity IN ('error', 'warn')),
    CONSTRAINT dq_results_counts_check CHECK (passed_count >= 0 AND failed_count >= 0)
);
