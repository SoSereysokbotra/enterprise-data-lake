"""Schema of the platform's metadata database (spec §3.2, §18 M1).

The SQL lives in ``sql/`` as ordered, numbered files; each is applied once and recorded in
``platform_meta_schema``. The applier is deliberately tiny: the platform's Python jobs, not
a Java service, own this database, and it needs no more than "run each file once, in order"
(§4.1 keeps Flyway for the services' own schemas).

Roles: ``platform_owner`` owns the schema and is the only one that changes it (the role
script gives ``platform_app`` DML only, like Flyway versus a service); ``platform_app`` is
what the jobs write with; ``platform_extract`` reads, with
``default_transaction_read_only = on``. ``Connection.migrate()`` therefore opens its own
owner connection — code that only reads the metadata never needs the owner's password.
"""

from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path

import psycopg
from dotenv import load_dotenv

REPO_ROOT = Path(__file__).resolve().parents[2]
SQL_DIR = Path(__file__).resolve().parent / "sql"

# 127.0.0.1, not localhost: on Windows localhost tries IPv6 first (+~2 s per connection).
DEFAULT_HOST = "127.0.0.1"
DEFAULT_PORT = 5436

_VERSION_TABLE = """CREATE TABLE IF NOT EXISTS platform_meta_schema (
    version    TEXT        PRIMARY KEY,
    applied_at TIMESTAMPTZ NOT NULL DEFAULT now()
)"""


class ConfigError(RuntimeError):
    """A required setting is missing; the message says which one."""


@dataclass(frozen=True)
class Connection:
    """Where ``platform_meta`` listens. Built from the environment (.env loaded first)."""

    host: str = DEFAULT_HOST
    port: int = DEFAULT_PORT
    dbname: str = "platform_meta"

    @classmethod
    def from_env(cls) -> Connection:
        load_dotenv(REPO_ROOT / ".env", override=False)
        return cls(
            host=os.environ.get("PLATFORM_DB_HOST", DEFAULT_HOST),
            port=int(os.environ.get("PLATFORM_DB_HOST_PORT", DEFAULT_PORT)),
        )

    def connect(self, role: str, *, autocommit: bool = False) -> psycopg.Connection:
        """``role`` is ``app`` (the platform's jobs, read/write), ``owner`` (schema changes only)
        or ``extract`` (read-only, for readers such as the dashboard backend)."""
        password = os.environ.get(f"PLATFORM_DB_{role.upper()}_PASSWORD")
        if not password:
            raise ConfigError(
                f"PLATFORM_DB_{role.upper()}_PASSWORD is not set (copy .env.example to .env and fill it in)"
            )
        return psycopg.connect(
            host=self.host,
            port=self.port,
            dbname=self.dbname,
            user=f"platform_{role}",
            password=password,
            autocommit=autocommit,
            connect_timeout=5,
            application_name=f"edl-platform-{role}",
        )

    def missing(self) -> list[str]:
        """The schema versions that have not been applied yet."""
        with self.connect("owner", autocommit=True) as conn:
            return [version for version, _ in migrations() if version not in _applied(conn)]

    def migrate(self) -> list[str]:
        """Apply every pending migration as the owner; returns their versions.

        Each file runs inside its own transaction, so a failing migration leaves the schema as
        it was.
        """
        newly: list[str] = []
        with self.connect("owner", autocommit=True) as conn:
            done = _applied(conn)
            for version, path in migrations():
                if version in done:
                    continue
                with conn.transaction():
                    conn.execute(path.read_text(encoding="utf-8"))
                    conn.execute("INSERT INTO platform_meta_schema (version) VALUES (%s)", (version,))
                newly.append(version)
        return newly


def migrations() -> list[tuple[str, Path]]:
    """(version, file) pairs in application order."""
    return [(path.stem, path) for path in sorted(SQL_DIR.glob("*.sql"))]


def _applied(conn: psycopg.Connection) -> set[str]:
    conn.execute(_VERSION_TABLE)
    return {row[0] for row in conn.execute("SELECT version FROM platform_meta_schema")}
