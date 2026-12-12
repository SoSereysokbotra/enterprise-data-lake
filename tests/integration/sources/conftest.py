"""Fixtures for the source-database privilege tests (spec §4, §13).

Checks that the users created by infrastructure/postgres/init/01-roles.sh and
infrastructure/mongo/init/01-users.js can do exactly what §13 allows. Requires the
`sources` profile to be running:
    docker compose --profile sources up -d --wait
    uv run pytest -m integration tests/integration/sources
"""

from __future__ import annotations

import uuid

import psycopg
import pytest
from pymongo.errors import ServerSelectionTimeoutError

from source_dbs import CLAIMS_DB, PG_SOURCES, PgSource, mongo_client


@pytest.fixture(params=PG_SOURCES, ids=lambda s: s.dbname)
def pg(request) -> PgSource:
    source: PgSource = request.param
    try:
        source.connect("extract").close()
    except psycopg.OperationalError as exc:
        if "password authentication failed" in str(exc):
            pytest.fail(
                f"{source.dbname}: wrong password. The database volume was initialised with "
                f"different .env values; see infrastructure/compose/sources.yml. ({exc})"
            )
        pytest.fail(
            f"{source.dbname} not reachable; start it with: docker compose --profile sources up -d --wait ({exc})"
        )
    return source


@pytest.fixture
def pg_table(pg: PgSource):
    """A table created by the owner role, as a Flyway migration would; dropped afterwards."""
    name = f"_edl_privcheck_{uuid.uuid4().hex[:10]}"
    with pg.connect("owner") as conn:
        conn.execute(f"CREATE TABLE public.{name} (id BIGSERIAL PRIMARY KEY, val TEXT NOT NULL)")
        conn.execute(f"INSERT INTO public.{name} (val) VALUES ('seed')")
    yield name
    with pg.connect("owner") as conn:
        conn.execute(f"DROP TABLE IF EXISTS public.{name}")


@pytest.fixture(scope="session")
def claims_app():
    client = mongo_client("claims_app", "CLAIMS_DB_APP_PASSWORD")
    try:
        client.admin.command("ping")
    except ServerSelectionTimeoutError as exc:
        pytest.fail(f"claims-db not reachable; start it with: docker compose --profile sources up -d --wait ({exc})")
    yield client
    client.close()


@pytest.fixture(scope="session")
def claims_extract(claims_app):
    client = mongo_client("claims_extract", "CLAIMS_DB_EXTRACT_PASSWORD")
    yield client
    client.close()


@pytest.fixture
def mongo_collection(claims_app):
    """A scratch collection with one document, created by claims_app; dropped afterwards."""
    name = f"_edl_privcheck_{uuid.uuid4().hex[:10]}"
    claims_app[CLAIMS_DB][name].insert_one({"_id": "seed", "val": "seed"})
    yield name
    claims_app[CLAIMS_DB].drop_collection(name)
