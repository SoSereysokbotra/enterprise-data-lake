from __future__ import annotations

import hashlib
import io
from datetime import UTC, date, datetime, timedelta
from decimal import Decimal

import pyarrow.parquet as pq
import pytest

from ingestion import bronze, contracts

INGESTED_AT = datetime(2026, 12, 12, 10, 30, 0, 123456, tzinfo=UTC)
T0 = datetime(2026, 12, 12, 9, 0, tzinfo=UTC)


@pytest.fixture
def customers():
    return contracts.load("crm.customers")


@pytest.fixture
def claims():
    return contracts.load("claims.claims")


def customer(customer_id: int, minutes: int = 0, **overrides):
    row = {
        "customer_id": customer_id,
        "first_name": "Ada",
        "last_name": "Lovelace",
        "email": " Ada@Example.com ",
        "phone": None,
        "date_of_birth": date(1990, 1, 2),
        "address_line": "1 Main St",
        "city": "Austin",
        "country_code": "US",
        "registration_date": date(2024, 5, 6),
        "created_at": T0,
        "updated_at": T0 + timedelta(minutes=minutes, microseconds=7),
        "deleted_at": None,
    }
    row.update(overrides)
    return row


def writer(store, contract, batch_id="abc123", ingested_at=INGESTED_AT):
    return bronze.BatchWriter(store, contract, batch_id, ingested_at)


def read(store, key):
    return pq.read_table(io.BytesIO(store.get(key)))


def test_source_version_is_updated_at_in_microseconds():
    assert bronze.source_version(datetime(1970, 1, 1, 0, 0, 1, 5, tzinfo=UTC)) == 1_000_005
    with pytest.raises(ValueError, match="time zone"):
        bronze.source_version(datetime(2026, 1, 1))


def test_record_id_follows_the_spec_formula():
    expected = hashlib.sha256(b"crm|customers|42|1000").hexdigest()
    assert bronze.record_id("crm", "customers", [42], 1000) == expected
    # Another version of the same record is another id; the same version is the same id.
    assert bronze.record_id("crm", "customers", [42], 1001) != expected
    assert bronze.record_id("crm", "customers", (42,), 1000) == expected


def test_a_table_source_lands_every_column_plus_the_metadata(customers):
    names = bronze.bronze_schema(customers).names
    assert names[: len(customers.columns)] == list(customers.column_names)
    assert names[len(customers.columns) :] == list(contracts.BRONZE_METADATA_COLUMNS)


def test_a_document_source_lands_the_promoted_keys_and_the_raw_document(claims):
    assert bronze.bronze_schema(claims).names == [
        "_id",
        "claim_id",
        "updated_at",
        "_raw_document",
        *contracts.BRONZE_METADATA_COLUMNS,
    ]


def test_types_follow_the_contract():
    schema = bronze.bronze_schema(contracts.load("payment.payments"))
    assert str(schema.field("amount").type) == "decimal128(12, 2)"
    assert str(schema.field("due_date").type) == "date32[day]"
    assert str(schema.field("updated_at").type) == "timestamp[us, tz=UTC]"
    assert str(schema.field("_source_version").type) == "int64"


def test_staged_files_are_published_with_the_metadata(object_store, customers):
    batch = writer(object_store, customers)
    batch.stage([customer(1), customer(2, minutes=1)])
    batch.stage([customer(3, minutes=2)])
    assert object_store.list("_staging/abc123/") == [
        "_staging/abc123/part-00000.parquet",
        "_staging/abc123/part-00001.parquet",
    ]

    files = batch.publish()

    prefix = "crm/customers/ingest_date=2026-12-12/batch_id=abc123/"
    assert files == [prefix + "part-00000.parquet", prefix + "part-00001.parquet"]
    assert object_store.list("") == files, "staging is emptied and nothing else is written"
    assert batch.rows == 3
    assert batch.bytes == sum(len(object_store.get(key)) for key in files)

    first = read(object_store, files[0]).to_pylist()[0]
    version = bronze.source_version(T0 + timedelta(microseconds=7))
    assert first["_source_version"] == version
    assert first["_record_id"] == bronze.record_id("crm", "customers", [1], version)
    assert first["_source_system"] == "crm"
    assert first["_source_entity"] == "customers"
    assert first["_batch_id"] == "abc123"
    assert first["_ingested_at"] == INGESTED_AT
    assert first["_op"] == "upsert"
    assert first["_contract_version"] == 1
    # No business transformation: the untrimmed email and the exact timestamp are kept.
    assert first["email"] == " Ada@Example.com "
    assert first["updated_at"] == T0 + timedelta(microseconds=7)


def test_a_rerun_writes_byte_identical_files(object_store, customers):
    rows = [customer(i, minutes=i) for i in range(1, 6)]
    first = writer(object_store, customers)
    first.stage(rows)
    files = first.publish()
    before = {key: object_store.get(key) for key in files}

    again = writer(object_store, customers)
    again.stage(rows)

    assert again.publish() == files
    assert {key: object_store.get(key) for key in files} == before


def test_a_rerun_with_fewer_chunks_removes_the_stale_files(object_store, customers):
    first = writer(object_store, customers)
    first.stage([customer(1)])
    first.stage([customer(2)])
    first.publish()

    again = writer(object_store, customers)
    again.stage([customer(1), customer(2)])
    files = again.publish()

    assert object_store.list("crm/") == files
    assert len(files) == 1


def test_reset_staging_removes_what_an_interrupted_attempt_left(object_store, customers):
    object_store.put("_staging/abc123/part-00007.parquet", b"half")
    object_store.put("_staging/other/part-00000.parquet", b"other batch")

    writer(object_store, customers).reset_staging()

    assert object_store.list("_staging/") == ["_staging/other/part-00000.parquet"]


def test_a_null_the_contract_forbids_is_still_landed(object_store, customers):
    batch = writer(object_store, customers)
    batch.stage([customer(1, first_name=None)])

    row = read(object_store, batch.publish()[0]).to_pylist()[0]

    assert row["first_name"] is None


def test_a_value_of_the_wrong_type_fails_the_chunk(object_store, customers):
    with pytest.raises(Exception, match=r"(?i)int|convert"):
        writer(object_store, customers).stage([customer("not-a-number")])


def test_document_rows_keep_the_raw_document(object_store, claims):
    raw = '{"_id": {"$oid": "65a1b2c3d4e5f60718293a4b"}, "claim_amount": {"$numberDecimal": "1200.50"}}'
    batch = writer(object_store, claims)
    batch.stage(
        [{"_id": "65a1b2c3d4e5f60718293a4b", "claim_id": "CLM-2026-000001", "updated_at": T0, "_raw_document": raw}]
    )

    row = read(object_store, batch.publish()[0]).to_pylist()[0]

    assert row["_raw_document"] == raw
    assert row["claim_id"] == "CLM-2026-000001"
    assert row["_record_id"] == bronze.record_id(
        "claims", "claims", ["65a1b2c3d4e5f60718293a4b"], bronze.source_version(T0)
    )


def test_decimals_keep_their_exact_value(object_store):
    batch = writer(object_store, contracts.load("payment.payments"))
    batch.stage(
        [
            {
                "payment_id": 1,
                "policy_id": 2,
                "customer_id": 3,
                "amount": Decimal("1234.50"),
                "currency": "USD",
                "due_date": date(2026, 12, 1),
                "payment_date": None,
                "method": None,
                "status": "PENDING",
                "created_at": T0,
                "updated_at": T0,
            }
        ]
    )

    assert read(object_store, batch.publish()[0]).to_pylist()[0]["amount"] == Decimal("1234.50")


def test_an_empty_chunk_writes_nothing(object_store, customers):
    batch = writer(object_store, customers)
    assert batch.stage([]) is None
    assert batch.publish() == []
    assert object_store.objects == {}


def test_ingest_date_is_the_utc_date_of_the_batch(customers):
    late_evening_elsewhere = datetime(2026, 12, 12, 23, 30, tzinfo=UTC)
    assert (
        bronze.final_prefix(customers, late_evening_elsewhere, "b1")
        == "crm/customers/ingest_date=2026-12-12/batch_id=b1/"
    )
