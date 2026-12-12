"""Legacy-path document shape and the ground-truth manifest (spec §4.5, §4.6.6)."""

from __future__ import annotations

from datetime import UTC, date, datetime
from decimal import Decimal

from bson import Decimal128, Int64, ObjectId

from generator.legacy import LegacyImportError, claim_document, ensure_empty
from generator.manifest import Manifest, compress_ranges, read_manifest
from generator.world import Claim, Defect

FILED = datetime(2026, 3, 12, 7, 43, 42, 752000, tzinfo=UTC)


def claim(**changes) -> Claim:
    values = dict(
        object_id=int(FILED.timestamp()).to_bytes(4, "big") + bytes(8),
        claim_id="CLM-2026-000001",
        customer_id=24,
        policy_id=52,
        claim_type="THEFT",
        incident_date=date(2026, 3, 6),
        filed_at=FILED,
        claim_amount=Decimal("977.48"),
        approved_amount=None,
        status="SUBMITTED",
        status_history=[("SUBMITTED", FILED)],
        adjuster=None,
        documents=[],
        updated_at=FILED,
    )
    values.update(changes)
    return Claim(**values)


def test_claim_document_matches_what_claims_service_stores():
    doc = claim_document(claim())
    # Same names and order as the service's insert; null fields left out, like Spring Data.
    assert list(doc) == [
        "_id",
        "claim_id",
        "customer_id",
        "policy_id",
        "claim_type",
        "incident_date",
        "filed_at",
        "claim_amount",
        "status",
        "status_history",
        "documents",
        "updated_at",
    ]
    assert isinstance(doc["_id"], ObjectId) and doc["_id"].generation_time == FILED.replace(microsecond=0)
    assert isinstance(doc["customer_id"], Int64) and isinstance(doc["policy_id"], Int64)
    assert doc["claim_amount"] == Decimal128("977.48")
    assert doc["incident_date"] == "2026-03-06"
    assert doc["status_history"] == [{"status": "SUBMITTED", "at": FILED}]


def test_decided_claim_document_carries_adjuster_and_approved_amount():
    doc = claim_document(
        claim(
            status="APPROVED",
            approved_amount=Decimal("900.00"),
            adjuster=("ADJ-03", "Sam Lee"),
            documents=[("PHOTO", "https://x.example/1.pdf")],
        )
    )
    assert doc["approved_amount"] == Decimal128("900.00")
    assert doc["adjuster"] == {"id": "ADJ-03", "name": "Sam Lee"}
    assert doc["documents"] == [{"type": "PHOTO", "uri": "https://x.example/1.pdf"}]


def test_import_stamp_replaces_updated_at_only():
    stamp = datetime(2026, 12, 11, 15, 0, tzinfo=UTC)
    doc = claim_document(claim(), stamp=stamp)
    assert doc["updated_at"] == stamp and doc["filed_at"] == FILED


def test_seed_refuses_a_filled_database():
    ensure_empty({"customers": 0, "claims": 0})
    try:
        ensure_empty({"customers": 3, "claims": 0})
    except LegacyImportError as exc:
        assert "customers: 3" in str(exc) and "--reset" in str(exc)
    else:
        raise AssertionError("expected LegacyImportError")


def test_compress_ranges():
    assert compress_ranges([5, 1, 2, 3, 7, 8]) == [(1, 3), (5, 5), (7, 8)]
    assert compress_ranges([]) == []


def test_manifest_has_run_defects_written_and_end(tmp_path):
    manifest = Manifest("seed", path="legacy", directory=tmp_path, seed=1, as_of=date(2026, 12, 11))
    manifest.defects(
        [Defect("email_invalid", "customer", "7", "email", "a@@b.example", "quarantined: CUS-002")], path="legacy"
    )
    manifest.written("customers.customer_id", [(1, 10)])
    manifest.close({"customers": 10})
    entries = read_manifest(manifest.file)
    assert [e["type"] for e in entries] == ["run", "defect", "written", "end"]
    assert entries[0]["as_of"] == "2026-12-11" and entries[0]["path"] == "legacy"
    assert entries[1]["key"] == "7" and entries[1]["expected"] == "quarantined: CUS-002"
    assert entries[2]["ranges"] == [[1, 10]]
    assert entries[3]["counts"] == {"customers": 10}
