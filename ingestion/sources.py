"""Read one extraction window from a source system (spec §5.1 step 5).

Every reader connects with the source's read-only ``*_extract`` role (§13), streams rows in
chunks, and returns them in a fixed order (watermark, then primary key), so a re-run of the
same window yields the same rows in the same files.

``now()`` reads the *source's* clock, not the host's: the window end is compared with
``updated_at`` values the source wrote with its own clock, so host clock skew can neither
skip rows nor double-count beyond the overlap.
"""

from __future__ import annotations

import os
from collections.abc import Iterator
from dataclasses import dataclass
from datetime import UTC, datetime
from decimal import Decimal
from pathlib import Path
from typing import Any, Protocol

import psycopg
from bson import Decimal128, ObjectId, json_util
from dotenv import load_dotenv
from psycopg import sql
from psycopg.rows import dict_row
from pymongo import ASCENDING, MongoClient

from ingestion.contracts import RAW_DOCUMENT_COLUMN, Contract

REPO_ROOT = Path(__file__).resolve().parents[1]
# 127.0.0.1, not localhost: on Windows localhost tries IPv6 first (+~2 s per connection).
DEFAULT_HOST = "127.0.0.1"
# Relaxed Extended JSON keeps BSON types that plain JSON would lose ($date, $numberDecimal,
# $oid) and stays readable. Key order is the document's own order.
RAW_JSON_OPTIONS = json_util.RELAXED_JSON_OPTIONS


class ConfigError(RuntimeError):
    """A required setting is missing; the message says which one."""


@dataclass(frozen=True)
class Window:
    """``[start, end)``: start inclusive, end exclusive (§5.1 step 2)."""

    start: datetime
    end: datetime


class Source(Protocol):
    def now(self) -> datetime: ...

    def read(self, window: Window, chunk_size: int) -> Iterator[list[dict[str, Any]]]: ...


def load_env() -> None:
    load_dotenv(REPO_ROOT / ".env", override=False)


def _require(name: str) -> str:
    value = os.environ.get(name, "").strip()
    if not value:
        raise ConfigError(f"{name} is not set (copy .env.example to .env and fill it in)")
    return value


def _utc(value: datetime) -> datetime:
    return value.replace(tzinfo=UTC) if value.tzinfo is None else value.astimezone(UTC)


# ------------------------------------------------------------------ PostgreSQL


@dataclass(frozen=True)
class PostgresSettings:
    env: str  # .env prefix: CRM, POLICY, PAYMENT
    role_prefix: str  # crm, policy, payment
    dbname: str
    default_port: int


POSTGRES_SOURCES = {
    "crm": PostgresSettings("CRM", "crm", "crm_db", 5433),
    "policy": PostgresSettings("POLICY", "policy", "policy_db", 5434),
    "payment": PostgresSettings("PAYMENT", "payment", "payment_db", 5435),
}


class PostgresSource:
    def __init__(self, contract: Contract, settings: PostgresSettings) -> None:
        self.contract = contract
        self.settings = settings

    def connect(self, *, autocommit: bool = False) -> psycopg.Connection:
        s = self.settings
        return psycopg.connect(
            host=os.environ.get(f"{s.env}_DB_HOST", DEFAULT_HOST),
            port=int(os.environ.get(f"{s.env}_DB_HOST_PORT", s.default_port)),
            dbname=s.dbname,
            user=f"{s.role_prefix}_extract",
            password=_require(f"{s.env}_DB_EXTRACT_PASSWORD"),
            autocommit=autocommit,
            connect_timeout=5,
            application_name="edl-bronze-extractor",
        )

    def now(self) -> datetime:
        with self.connect(autocommit=True) as conn:
            return _utc(conn.execute("SELECT clock_timestamp()").fetchone()[0])

    def query(self) -> sql.Composed:
        c = self.contract
        return sql.SQL("SELECT {columns} FROM {table} WHERE {wm} >= %s AND {wm} < %s ORDER BY {wm}, {pk}").format(
            columns=sql.SQL(", ").join(sql.Identifier(name) for name in c.column_names),
            table=sql.Identifier(c.source_entity),
            wm=sql.Identifier(c.watermark),
            pk=sql.SQL(", ").join(sql.Identifier(name) for name in c.primary_key),
        )

    def read(self, window: Window, chunk_size: int) -> Iterator[list[dict[str, Any]]]:
        # A named (server-side) cursor streams the result instead of loading it into memory.
        # It needs a transaction; the role is read-only, so the transaction is too.
        with self.connect() as conn, conn.cursor(name="edl_bronze_extract", row_factory=dict_row) as cursor:
            cursor.itersize = chunk_size
            cursor.execute(self.query(), (window.start, window.end))
            while rows := cursor.fetchmany(chunk_size):
                yield rows


# ------------------------------------------------------------------ MongoDB


class MongoSource:
    """Lands the promoted keys plus the whole document as ``_raw_document`` (§5.1)."""

    DATABASE = "claims_db"

    def __init__(self, contract: Contract) -> None:
        if not contract.is_document:
            raise ValueError(f"{contract.name} has no promoted keys; a document source needs them")
        self.contract = contract
        self._client: MongoClient | None = None

    @property
    def client(self) -> MongoClient:
        if self._client is None:
            self._client = MongoClient(
                host=os.environ.get("CLAIMS_DB_HOST", DEFAULT_HOST),
                port=int(os.environ.get("CLAIMS_DB_HOST_PORT", 27017)),
                username="claims_extract",
                password=_require("CLAIMS_DB_EXTRACT_PASSWORD"),
                authSource=self.DATABASE,
                directConnection=True,
                tz_aware=True,
                serverSelectionTimeoutMS=5000,
                appname="edl-bronze-extractor",
            )
        return self._client

    def close(self) -> None:
        if self._client is not None:
            self._client.close()
            self._client = None

    def now(self) -> datetime:
        return _utc(self.client[self.DATABASE].command("hello")["localTime"])

    def read(self, window: Window, chunk_size: int) -> Iterator[list[dict[str, Any]]]:
        c = self.contract
        cursor = (
            self.client[self.DATABASE][c.source_entity]
            .find({c.watermark: {"$gte": window.start, "$lt": window.end}})
            .sort([(c.watermark, ASCENDING), *[(key, ASCENDING) for key in c.primary_key]])
            .batch_size(chunk_size)
        )
        try:
            chunk: list[dict[str, Any]] = []
            for document in cursor:
                chunk.append(self.row(document))
                if len(chunk) == chunk_size:
                    yield chunk
                    chunk = []
            if chunk:
                yield chunk
        finally:
            cursor.close()

    def row(self, document: dict[str, Any]) -> dict[str, Any]:
        row = {column.name: _bronze_value(document.get(column.name)) for column in self.contract.bronze_columns}
        row[RAW_DOCUMENT_COLUMN] = json_util.dumps(document, json_options=RAW_JSON_OPTIONS)
        return row


def _bronze_value(value: Any) -> Any:
    """A promoted BSON value as the Python value its Bronze column expects."""
    if isinstance(value, ObjectId):
        return str(value)
    if isinstance(value, Decimal128):
        return Decimal(str(value.to_decimal()))
    if isinstance(value, datetime):
        return _utc(value)
    return value


def for_contract(contract: Contract) -> PostgresSource | MongoSource:
    if contract.is_document:
        return MongoSource(contract)
    settings = POSTGRES_SOURCES.get(contract.source_system)
    if settings is None:
        raise ConfigError(f"no source connection for {contract.source_system!r} ({contract.name})")
    return PostgresSource(contract, settings)
