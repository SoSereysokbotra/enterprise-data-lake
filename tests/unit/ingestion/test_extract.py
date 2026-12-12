from __future__ import annotations

import hashlib
import io
from datetime import UTC, date, datetime, timedelta

import pyarrow.parquet as pq
import pytest

from ingestion import contracts, extract
from ingestion.metadata.store import BatchStart
from ingestion.sources import Window

T0 = datetime(2026, 12, 12, 8, 0, tzinfo=UTC)
NOW = datetime(2026, 12, 12, 10, 0, 0, 250000, tzinfo=UTC)
INGESTED = datetime(2026, 12, 12, 10, 0, 1, tzinfo=UTC)


class FakeMetadata:
    """Records batch state like MetadataStore, in memory."""

    def __init__(self, watermark: datetime | None = None) -> None:
        self.watermarks: dict[tuple[str, str], datetime] = {}
        if watermark is not None:
            self.watermarks[("crm", "customers")] = watermark
        self.batches: dict[str, dict] = {}

    def watermark(self, system, entity):
        return self.watermarks.get((system, entity))

    def start(self, spec, *, contract_version=None, pipeline_run_id=None):
        batch = self.batches.setdefault(spec.batch_id, {"attempt": 0, "ingested_at": INGESTED, "spec": spec})
        batch.update(status="RUNNING", attempt=batch["attempt"] + 1, files=None, version=contract_version)
        return BatchStart(batch["attempt"], batch["ingested_at"])

    def commit(self, spec, *, row_count, files, bytes_written=0):
        batch = self.batches[spec.batch_id]
        assert batch["status"] == "RUNNING"
        batch.update(status="COMMITTED", rows=row_count, files=files, bytes=bytes_written)
        # The same rule as MetadataStore.advance_watermark: only a contiguous window moves it.
        key = (spec.source_system, spec.source_entity)
        current = self.watermarks.get(key)
        if (
            current is None
            and spec.window_start == extract.FIRST_WINDOW_START
            or current is not None
            and spec.window_start <= current < spec.window_end
        ):
            self.watermarks[key] = spec.window_end

    def fail(self, spec, error):
        self.batches[spec.batch_id].update(status="FAILED", error=error)


class FakeSource:
    def __init__(self, rows, *, now=NOW, fail_reads: int = 0, error: type[BaseException] = ConnectionError):
        self.rows = rows
        self._now = now
        self.fail_reads = fail_reads
        self.error = error
        self.windows: list[Window] = []

    def now(self):
        return self._now

    def read(self, window, chunk_size):
        self.windows.append(window)
        selected = [r for r in self.rows if window.start <= r["updated_at"] < window.end]
        for start in range(0, len(selected), chunk_size):
            if self.fail_reads:
                self.fail_reads -= 1
                raise self.error("source went away")
            yield selected[start : start + chunk_size]


def customer(customer_id: int, updated_at: datetime) -> dict:
    return {
        "customer_id": customer_id,
        "first_name": "A",
        "last_name": "B",
        "email": None,
        "phone": None,
        "date_of_birth": None,
        "address_line": None,
        "city": None,
        "country_code": "US",
        "registration_date": date(2025, 1, 1),
        "created_at": T0,
        "updated_at": updated_at,
        "deleted_at": None,
    }


ROWS = [customer(i, T0 + timedelta(minutes=i)) for i in range(1, 6)]


@pytest.fixture
def contract():
    return contracts.load("crm.customers")


def extractor(metadata, object_store, **kwargs):
    kwargs.setdefault("sleep", lambda _: None)
    return extract.Extractor(metadata, object_store, **kwargs)


# --------------------------------------------------------------- window and identity


def test_first_window_starts_at_the_epoch():
    window = extract.plan_window(None, NOW)
    assert window == Window(extract.FIRST_WINDOW_START, NOW)


def test_window_starts_one_overlap_before_the_watermark():
    window = extract.plan_window(T0, NOW, timedelta(minutes=5))
    assert window == Window(T0 - timedelta(minutes=5), NOW)


def test_no_window_when_the_watermark_is_ahead_of_the_source_clock():
    assert extract.plan_window(NOW + timedelta(hours=1), NOW) is None


def test_naive_times_are_refused():
    with pytest.raises(ValueError, match="time zone"):
        extract.plan_window(None, datetime(2026, 12, 12))


def test_batch_id_follows_adr_006():
    window = Window(T0, NOW)
    expected = hashlib.sha256(b"crm|customers|2026-12-12T08:00:00.000000Z|2026-12-12T10:00:00.250000Z").hexdigest()[:16]
    assert extract.batch_id("crm", "customers", window) == expected
    # Equal instants in another time zone are the same window, so the same batch.
    shifted = Window(T0.astimezone(datetime.now().astimezone().tzinfo), NOW)
    assert extract.batch_id("crm", "customers", shifted) == expected
    assert extract.batch_id("crm", "customers", Window(T0, NOW + timedelta(microseconds=1))) != expected


def test_backoff_grows_exponentially_and_is_capped():
    upper = lambda low, high: high  # noqa: E731 - the jitter's upper bound
    assert [extract.backoff(n, upper) for n in range(7)] == [1, 2, 4, 8, 16, 30, 30]


# --------------------------------------------------------------- one run (§5.1)


def test_a_run_commits_the_batch_and_advances_the_watermark(contract, object_store):
    metadata = FakeMetadata(watermark=T0 + timedelta(minutes=2, seconds=30))

    result = extractor(metadata, object_store, chunk_size=2).run(contract, FakeSource(ROWS))

    # Window [watermark - 5 min, now): rows 1..5 are all after T0 - 2.5 min.
    assert result.status == "COMMITTED"
    assert result.rows == 5
    assert len(result.files) == 3
    assert result.window_end == "2026-12-12T10:00:00.250000Z"
    assert metadata.watermarks[("crm", "customers")] == NOW
    batch = metadata.batches[result.batch_id]
    assert (batch["status"], batch["files"], batch["version"]) == ("COMMITTED", result.files, 1)
    assert object_store.list("_staging/") == []
    landed = [pq.read_table(io.BytesIO(object_store.get(key))) for key in result.files]
    assert sum(t.num_rows for t in landed) == 5


def test_only_rows_in_the_window_are_landed(contract, object_store):
    metadata = FakeMetadata()
    window = Window(T0 + timedelta(minutes=2), T0 + timedelta(minutes=4))

    result = extractor(metadata, object_store).run(contract, FakeSource(ROWS), window=window)

    ids = pq.read_table(io.BytesIO(object_store.get(result.files[0]))).column("customer_id").to_pylist()
    assert ids == [2, 3], "start is inclusive, end is exclusive"


def test_an_empty_window_still_commits_and_moves_the_watermark(contract, object_store):
    metadata = FakeMetadata(watermark=NOW - timedelta(minutes=1))

    result = extractor(metadata, object_store).run(contract, FakeSource(ROWS))

    assert (result.status, result.rows, result.files) == ("COMMITTED", 0, [])
    assert metadata.watermarks[("crm", "customers")] == NOW


def test_nothing_to_do_is_skipped(contract, object_store):
    metadata = FakeMetadata(watermark=NOW + timedelta(hours=1))

    result = extractor(metadata, object_store).run(contract, FakeSource(ROWS))

    assert result.status == "SKIPPED"
    assert metadata.batches == {}


def test_a_failure_leaves_no_committed_batch_and_the_watermark_unchanged(contract, object_store):
    metadata = FakeMetadata(watermark=T0)
    source = FakeSource(ROWS, fail_reads=1, error=ValueError)

    with pytest.raises(ValueError):
        extractor(metadata, object_store, chunk_size=2).run(contract, source)

    (batch,) = metadata.batches.values()
    assert batch["status"] == "FAILED"
    assert "ValueError" in batch["error"]
    assert metadata.watermarks[("crm", "customers")] == T0
    assert object_store.list("crm/") == [], "nothing is published before the commit"


def test_a_failure_while_publishing_does_not_commit(contract, object_store):
    metadata = FakeMetadata(watermark=T0)
    object_store.fail_on_copy = "part-00001"

    with pytest.raises(ConnectionError):
        extractor(metadata, object_store, chunk_size=2, retries=0).run(contract, FakeSource(ROWS))

    (batch,) = metadata.batches.values()
    assert batch["status"] == "FAILED"
    assert metadata.watermarks[("crm", "customers")] == T0


def test_connection_errors_are_retried_in_the_same_batch(contract, object_store):
    metadata = FakeMetadata(watermark=T0)
    delays: list[float] = []
    source = FakeSource(ROWS, fail_reads=2)

    result = extractor(metadata, object_store, chunk_size=2, sleep=delays.append).run(contract, source)

    assert result.status == "COMMITTED"
    assert result.attempts == 3
    assert len(delays) == 2
    assert len(metadata.batches) == 1, "retries reuse the batch id"
    assert metadata.batches[result.batch_id]["attempt"] == 3
    assert {w for w in source.windows} == {Window(T0 - timedelta(minutes=5), NOW)}


def test_retries_give_up_after_five(contract, object_store):
    metadata = FakeMetadata(watermark=T0)
    delays: list[float] = []

    with pytest.raises(ConnectionError):
        extractor(metadata, object_store, sleep=delays.append).run(contract, FakeSource(ROWS, fail_reads=99))

    assert len(delays) == 5
    assert metadata.watermarks[("crm", "customers")] == T0


def test_a_rerun_of_the_same_window_is_identical(contract, object_store):
    metadata = FakeMetadata()
    window = Window(T0, NOW)
    first = extractor(metadata, object_store, chunk_size=2).run(contract, FakeSource(ROWS), window=window)
    before = {key: object_store.get(key) for key in first.files}

    again = extractor(metadata, object_store, chunk_size=2).run(contract, FakeSource(ROWS), window=window)

    assert again.batch_id == first.batch_id
    assert again.files == first.files
    assert {key: object_store.get(key) for key in again.files} == before
    assert object_store.list("") == sorted(first.files)


# --------------------------------------------------------------- CLI arguments


@pytest.mark.parametrize(
    "argv, message",
    [
        ([], "or pass --all"),
        (["--all", "crm.customers"], "or pass --all"),
        (["crm.customers", "--window-start", "2026-12-01T00:00:00Z"], "go together"),
        (
            ["crm.customers", "--window-start", "2026-12-02T00:00:00Z", "--window-end", "2026-12-01T00:00:00Z"],
            "must be before",
        ),
        (
            ["crm.customers", "--window-start", "2026-12-01T00:00:00", "--window-end", "2026-12-02T00:00:00Z"],
            "needs a time zone",
        ),
    ],
)
def test_cli_rejects_bad_arguments(argv, message, capsys):
    with pytest.raises(SystemExit):
        extract.main(argv)
    assert message in capsys.readouterr().err
