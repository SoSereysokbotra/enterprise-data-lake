"""The legacy import path: direct database writes that bypass the services (spec §4.6.8).

No validation: whatever the builder produced, including injected defects, is written as
it is. Rows go in with ``COPY`` (PostgreSQL) and ``insert_many`` (MongoDB), as
``<db>_app`` / ``claims_app``.

Identities are reserved from the databases themselves: ``nextval`` on each table's identity
sequence and ``$inc`` on the claims-service ``counters`` documents. The services then keep
numbering after the imported rows, so the API path never collides with the legacy path.
On a fresh database the reserved values are 1, 2, 3..., so the same seed gives the same ids.

Each PostgreSQL database is written in a single transaction, committed at the end, so a
failed run leaves no partial import there; claims inserted by a failed run are deleted
again. Identities reserved by a failed run are not reused (sequences never go back).
"""

from __future__ import annotations

from collections.abc import Iterable
from dataclasses import dataclass, field
from datetime import datetime

import psycopg
from bson import Decimal128, Int64, ObjectId
from pymongo import ReturnDocument

from generator.manifest import compress_ranges
from generator.sources import (
    CLAIMS_DB,
    CUSTOMER_DB,
    PAYMENT_DB,
    PG_DATABASES,
    POLICY_DB,
    mongo_client,
)
from generator.world import Bundle, Claim

RESERVE_CHUNK = 10_000
CLAIM_NUMBER_CHUNK = 1_000
FLUSH_ROWS = 20_000

CUSTOMER_COLUMNS = (
    "customer_id",
    "first_name",
    "last_name",
    "email",
    "phone",
    "date_of_birth",
    "address_line",
    "city",
    "country_code",
    "registration_date",
    "created_at",
    "updated_at",
    "deleted_at",
)
POLICY_COLUMNS = (
    "policy_id",
    "policy_number",
    "customer_id",
    "policy_type",
    "premium_amount",
    "billing_frequency",
    "start_date",
    "end_date",
    "status",
    "created_at",
    "updated_at",
    "deleted_at",
)
PAYMENT_COLUMNS = (
    "payment_id",
    "policy_id",
    "customer_id",
    "amount",
    "currency",
    "due_date",
    "payment_date",
    "method",
    "status",
    "created_at",
    "updated_at",
)


class LegacyImportError(RuntimeError):
    pass


class _Sequence:
    """Identity values reserved in chunks from a table's identity sequence."""

    def __init__(self, conn: psycopg.Connection, table: str, column: str):
        self.conn, self.table, self.column = conn, table, column
        self.buffer: list[int] = []
        self.used: list[int] = []

    def next(self) -> int:
        if not self.buffer:
            rows = self.conn.execute(
                "SELECT nextval(pg_get_serial_sequence(%s, %s)) FROM generate_series(1, %s)",
                (self.table, self.column, RESERVE_CHUNK),
            ).fetchall()
            self.buffer = [r[0] for r in reversed(rows)]
        value = self.buffer.pop()
        self.used.append(value)
        return value


class ReservedIds:
    """The builder's :class:`~generator.world.IdSource`, backed by the databases."""

    def __init__(self, customer_conn: psycopg.Connection, policy_conn: psycopg.Connection, counters):
        self.customers = _Sequence(customer_conn, "customers", "customer_id")
        self.policies = _Sequence(policy_conn, "policies", "policy_id")
        self._counters = counters
        self._claims: dict[int, list[int]] = {}

    def customer_id(self) -> int:
        return self.customers.next()

    def policy_id(self) -> int:
        return self.policies.next()

    def claim_number(self, year: int) -> int:
        buffer = self._claims.setdefault(year, [])
        if not buffer:
            counter = self._counters.find_one_and_update(
                {"_id": f"claim_id:{year}"},
                {"$inc": {"seq": Int64(CLAIM_NUMBER_CHUNK)}},
                upsert=True,
                return_document=ReturnDocument.AFTER,
            )
            top = int(counter["seq"])
            buffer.extend(range(top, top - CLAIM_NUMBER_CHUNK, -1))
        return buffer.pop()


@dataclass
class _Pending:
    customers: list[tuple] = field(default_factory=list)
    policies: list[tuple] = field(default_factory=list)
    payments: list[tuple] = field(default_factory=list)
    claims: list[dict] = field(default_factory=list)

    def size(self) -> int:
        return len(self.customers) + len(self.policies) + len(self.payments) + len(self.claims)


class LegacyWriter:
    """Use as a context manager; call :meth:`commit` once everything is added."""

    def __init__(self, *, stamp: datetime | None = None):
        # stamp: if set, every row's created_at / updated_at is this import time (inject-defects).
        self.stamp = stamp
        self.counts = {"customers": 0, "policies": 0, "payments": 0, "claims": 0}
        self._pending = _Pending()
        self._inserted_claims: list[ObjectId] = []
        self._committed = False

    def __enter__(self) -> LegacyWriter:
        self.write = {db.key: db.connect("app") for db in PG_DATABASES}
        self._id_conns = {
            key: db.connect("app", autocommit=True)
            for key, db in (("customer", CUSTOMER_DB), ("policy", POLICY_DB), ("payment", PAYMENT_DB))
        }
        self.mongo = mongo_client("app")
        self.claims = self.mongo[CLAIMS_DB]["claims"]
        self.ids = ReservedIds(self._id_conns["customer"], self._id_conns["policy"], self.mongo[CLAIMS_DB]["counters"])
        self.payment_ids = _Sequence(self._id_conns["payment"], "payments", "payment_id")
        return self

    def __exit__(self, exc_type, exc, tb) -> None:
        try:
            if not self._committed:
                for conn in self.write.values():
                    conn.rollback()
                if self._inserted_claims:
                    self.claims.delete_many({"_id": {"$in": self._inserted_claims}})
        finally:
            for conn in [*self.write.values(), *self._id_conns.values()]:
                conn.close()
            self.mongo.close()

    # ---- state checks

    def row_counts(self) -> dict[str, int]:
        counts = {}
        for db in PG_DATABASES:
            counts[db.table] = self.write[db.key].execute(f"SELECT count(*) FROM {db.table}").fetchone()[0]
        counts["claims"] = self.claims.count_documents({})
        return counts

    def reset(self) -> dict[str, int]:
        """Deletes every row (DELETE, not TRUNCATE: the app role may not truncate).

        Committed immediately. Identity sequences and claim counters are left as they are,
        so new rows get new identities. For identical identities, recreate the volumes.
        """
        deleted = {}
        for db in PG_DATABASES:
            conn = self.write[db.key]
            deleted[db.table] = conn.execute(f"DELETE FROM {db.table}").rowcount
            conn.commit()
        deleted["claims"] = self.claims.delete_many({}).deleted_count
        return deleted

    # ---- writing

    def add(self, bundle: Bundle) -> None:
        s = self.stamp
        c = bundle.customer
        self._pending.customers.append(
            (
                c.customer_id,
                c.first_name,
                c.last_name,
                c.email,
                c.phone,
                c.date_of_birth,
                c.address_line,
                c.city,
                c.country_code,
                c.registration_date,
                s or c.created_at,
                s or c.updated_at,
                c.deleted_at,
            )
        )
        for p in bundle.policies:
            self._pending.policies.append(
                (
                    p.policy_id,
                    p.policy_number,
                    p.customer_id,
                    p.policy_type,
                    p.premium_amount,
                    p.billing_frequency,
                    p.start_date,
                    p.end_date,
                    p.status,
                    s or p.created_at,
                    s or p.updated_at,
                    p.deleted_at,
                )
            )
        for pay in bundle.payments:
            self._pending.payments.append(
                (
                    self.payment_ids.next(),
                    pay.policy_id,
                    pay.customer_id,
                    pay.amount,
                    pay.currency,
                    pay.due_date,
                    pay.payment_date,
                    pay.method,
                    pay.status,
                    s or pay.created_at,
                    s or pay.updated_at,
                )
            )
        for claim in bundle.claims:
            self._pending.claims.append(claim_document(claim, stamp=s))
        if self._pending.size() >= FLUSH_ROWS:
            self.flush()

    def add_all(self, bundles: Iterable[Bundle]) -> None:
        for bundle in bundles:
            self.add(bundle)

    def flush(self) -> None:
        pending, self._pending = self._pending, _Pending()
        self._copy(CUSTOMER_DB.key, "customers", CUSTOMER_COLUMNS, pending.customers)
        self._copy(POLICY_DB.key, "policies", POLICY_COLUMNS, pending.policies)
        self._copy(PAYMENT_DB.key, "payments", PAYMENT_COLUMNS, pending.payments)
        if pending.claims:
            self.claims.insert_many(pending.claims, ordered=True)
            self._inserted_claims.extend(doc["_id"] for doc in pending.claims)
        self.counts["customers"] += len(pending.customers)
        self.counts["policies"] += len(pending.policies)
        self.counts["payments"] += len(pending.payments)
        self.counts["claims"] += len(pending.claims)

    def commit(self) -> None:
        self.flush()
        for key in ("customer", "policy", "payment"):
            self.write[key].commit()
        self._committed = True

    def written_ranges(self) -> dict[str, list[tuple[int, int]]]:
        return {
            "customers.customer_id": compress_ranges(self.ids.customers.used),
            "policies.policy_id": compress_ranges(self.ids.policies.used),
            "payments.payment_id": compress_ranges(self.payment_ids.used),
        }

    def _copy(self, key: str, table: str, columns: tuple[str, ...], rows: list[tuple]) -> None:
        if not rows:
            return
        with self.write[key].cursor() as cur, cur.copy(f"COPY {table} ({', '.join(columns)}) FROM STDIN") as copy:
            for row in rows:
                copy.write_row(row)


def claim_document(c: Claim, *, stamp: datetime | None = None) -> dict:
    """The BSON document claims-service itself would store (§4.5): same field names and
    order, Int64 ids, Decimal128 amounts, dates as BSON dates, null fields left out."""
    doc = {
        "_id": ObjectId(c.object_id),
        "claim_id": c.claim_id,
        "customer_id": Int64(c.customer_id),
        "policy_id": Int64(c.policy_id),
        "claim_type": c.claim_type,
        "incident_date": c.incident_date.isoformat(),
        "filed_at": c.filed_at,
        "claim_amount": Decimal128(str(c.claim_amount)),
    }
    if c.approved_amount is not None:
        doc["approved_amount"] = Decimal128(str(c.approved_amount))
    doc["status"] = c.status
    doc["status_history"] = [{"status": s, "at": at} for s, at in c.status_history]
    if c.adjuster is not None:
        doc["adjuster"] = {"id": c.adjuster[0], "name": c.adjuster[1]}
    doc["documents"] = [{"type": t, "uri": u} for t, u in c.documents]
    doc["updated_at"] = stamp or c.updated_at
    return doc


def ensure_empty(counts: dict[str, int]) -> None:
    filled = {table: n for table, n in counts.items() if n}
    if filled:
        detail = ", ".join(f"{t}: {n:,}" for t, n in filled.items())
        raise LegacyImportError(
            f"the source databases already hold data ({detail}). "
            "`seed` loads an empty system; pass --reset to delete the existing rows first."
        )
