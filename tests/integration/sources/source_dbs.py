"""Connection helpers for the source-database tests (spec §4, §13).

A uniquely named module rather than conftest.py, so tests can import it without clashing
with other suites' conftest modules.
"""

from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path

import psycopg
import pytest
from dotenv import load_dotenv
from pymongo import MongoClient

REPO_ROOT = Path(__file__).resolve().parents[3]
load_dotenv(REPO_ROOT / ".env")

# 127.0.0.1, not localhost: on Windows localhost tries IPv6 first (+~2 s per connection).
HOST = "127.0.0.1"


@dataclass(frozen=True)
class PgSource:
    prefix: str  # role prefix: <prefix>_owner, <prefix>_app, <prefix>_extract
    env: str  # .env prefix: <env>_DB_HOST_PORT, <env>_DB_<ROLE>_PASSWORD
    dbname: str
    default_port: int
    cdc: bool  # captured by Debezium from M4, so wal_level must be logical

    def connect(self, role: str, *, dbname: str | None = None, autocommit: bool = True) -> psycopg.Connection:
        password = os.environ.get(f"{self.env}_DB_{role.upper()}_PASSWORD")
        if not password:
            pytest.fail(f"{self.env}_DB_{role.upper()}_PASSWORD not set in .env")
        return psycopg.connect(
            host=HOST,
            port=int(os.environ.get(f"{self.env}_DB_HOST_PORT", self.default_port)),
            dbname=dbname or self.dbname,
            user=f"{self.prefix}_{role}",
            password=password,
            autocommit=autocommit,
            connect_timeout=5,
        )


PG_SOURCES = [
    PgSource("crm", "CRM", "crm_db", 5433, cdc=False),
    PgSource("policy", "POLICY", "policy_db", 5434, cdc=True),  # outbox CDC (§5)
    PgSource("payment", "PAYMENT", "payment_db", 5435, cdc=True),  # table CDC (§4.4)
]


# ---- MongoDB (claims) ----

CLAIMS_DB = "claims_db"


def mongo_client(user: str | None = None, password_env: str | None = None) -> MongoClient:
    port = int(os.environ.get("CLAIMS_DB_HOST_PORT", 27017))
    kwargs = {"host": HOST, "port": port, "serverSelectionTimeoutMS": 5000, "directConnection": True}
    if user:
        password = os.environ.get(password_env or "")
        if not password:
            pytest.fail(f"{password_env} not set in .env")
        kwargs.update(username=user, password=password, authSource=CLAIMS_DB)
    return MongoClient(**kwargs)
