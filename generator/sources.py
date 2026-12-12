"""Connections to the four source systems (spec §4, §13, §15.4.5-15.4.6).

Settings come from the environment, with ``.env`` at the repository root loaded first.
Each command uses the least privilege it needs:

* the legacy import path (``seed``, ``inject-defects``) writes as ``<db>_app`` and
  ``claims_app``, like an old import script holding the application's credentials;
* ``report`` and ``simulate`` read as ``<db>_extract`` and ``claims_extract``;
* ``simulate`` writes only through the service APIs, with the ``simulator`` API key.
"""

from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path

import psycopg
from dotenv import load_dotenv
from pymongo import MongoClient

REPO_ROOT = Path(__file__).resolve().parents[1]
# 127.0.0.1, not localhost: on Windows localhost tries IPv6 first (+~2 s per connection).
DEFAULT_HOST = "127.0.0.1"


class ConfigError(RuntimeError):
    """A required setting is missing; the message says which one."""


def load_env() -> None:
    load_dotenv(REPO_ROOT / ".env", override=False)


def _require(name: str) -> str:
    value = os.environ.get(name)
    if not value:
        raise ConfigError(f"{name} is not set (copy .env.example to .env and fill it in)")
    return value


@dataclass(frozen=True)
class PgDatabase:
    key: str  # customer, policy, payment
    prefix: str  # role prefix
    env: str  # .env prefix
    dbname: str
    default_port: int
    table: str

    def connect(self, role: str, *, autocommit: bool = False) -> psycopg.Connection:
        return psycopg.connect(
            host=os.environ.get(f"{self.env}_DB_HOST", DEFAULT_HOST),
            port=int(os.environ.get(f"{self.env}_DB_HOST_PORT", self.default_port)),
            dbname=self.dbname,
            user=f"{self.prefix}_{role}",
            password=_require(f"{self.env}_DB_{role.upper()}_PASSWORD"),
            autocommit=autocommit,
            connect_timeout=5,
            application_name=f"edl-generator-{role}",
        )


CUSTOMER_DB = PgDatabase("customer", "crm", "CRM", "crm_db", 5433, "customers")
POLICY_DB = PgDatabase("policy", "policy", "POLICY", "policy_db", 5434, "policies")
PAYMENT_DB = PgDatabase("payment", "payment", "PAYMENT", "payment_db", 5435, "payments")
PG_DATABASES = (CUSTOMER_DB, POLICY_DB, PAYMENT_DB)

CLAIMS_DB = "claims_db"


def mongo_client(role: str) -> MongoClient:
    """``role`` is ``app`` (readWrite) or ``extract`` (read)."""
    return MongoClient(
        host=os.environ.get("CLAIMS_DB_HOST", DEFAULT_HOST),
        port=int(os.environ.get("CLAIMS_DB_HOST_PORT", 27017)),
        username=f"claims_{role}",
        password=_require(f"CLAIMS_DB_{role.upper()}_PASSWORD"),
        authSource=CLAIMS_DB,
        directConnection=True,
        tz_aware=True,
        serverSelectionTimeoutMS=5000,
        appname=f"edl-generator-{role}",
    )


@dataclass(frozen=True)
class ServiceUrls:
    customer: str
    policy: str
    payment: str
    claims: str

    @classmethod
    def from_env(cls) -> ServiceUrls:
        def url(env: str, port: int) -> str:
            return os.environ.get(
                f"{env}_SERVICE_URL", f"http://{DEFAULT_HOST}:{os.environ.get(f'{env}_SERVICE_HOST_PORT', port)}"
            )

        return cls(url("CUSTOMER", 8081), url("POLICY", 8082), url("PAYMENT", 8083), url("CLAIMS", 8084))


def simulator_api_key() -> str:
    return _require("SIMULATOR_API_KEY")
