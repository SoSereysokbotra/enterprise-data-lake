"""PostgreSQL source roles do exactly what spec §13 allows, on all three source databases.

<db>_owner    DDL in public (Flyway)
<db>_app      DML on the owner's tables, incl. sequences; no DDL
<db>_extract  SELECT only; read-only even if a write grant were added by mistake
"""

from __future__ import annotations

import psycopg
import pytest
from psycopg import errors

pytestmark = pytest.mark.integration


# ---- owner ----


def test_owner_owns_database_and_public_schema(pg):
    with pg.connect("owner") as conn:
        db_owner = conn.execute(
            "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = current_database()"
        ).fetchone()[0]
        schema_owner = conn.execute(
            "SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'public'"
        ).fetchone()[0]
    assert db_owner == f"{pg.prefix}_owner"
    assert schema_owner == f"{pg.prefix}_owner"


def test_roles_are_not_superusers_and_cannot_create_roles_or_databases(pg):
    with pg.connect("owner") as conn:
        rows = conn.execute(
            "SELECT rolname, rolsuper, rolcreaterole, rolcreatedb, rolreplication "
            "FROM pg_roles WHERE rolname = ANY(%s)",
            ([f"{pg.prefix}_{r}" for r in ("owner", "app", "extract")],),
        ).fetchall()
    assert len(rows) == 3
    for name, *flags in rows:
        assert flags == [False, False, False, False], name


# ---- app ----


def test_app_can_read_and_write_owner_tables(pg, pg_table):
    with pg.connect("app") as conn:
        new_id = conn.execute(f"INSERT INTO public.{pg_table} (val) VALUES ('a') RETURNING id").fetchone()[0]
        conn.execute(f"UPDATE public.{pg_table} SET val = 'b' WHERE id = %s", (new_id,))
        assert conn.execute(f"SELECT val FROM public.{pg_table} WHERE id = %s", (new_id,)).fetchone() == ("b",)
        conn.execute(f"DELETE FROM public.{pg_table} WHERE id = %s", (new_id,))


@pytest.mark.parametrize(
    "ddl",
    [
        "CREATE TABLE public.{t}_app_made (id INT)",
        "ALTER TABLE public.{t} ADD COLUMN extra INT",
        "DROP TABLE public.{t}",
        "TRUNCATE public.{t}",
    ],
)
def test_app_cannot_change_schema(pg, pg_table, ddl):
    with pg.connect("app") as conn, pytest.raises(errors.InsufficientPrivilege):
        conn.execute(ddl.format(t=pg_table))


# ---- extract ----


def test_extract_can_read_owner_tables(pg, pg_table):
    with pg.connect("extract") as conn:
        assert conn.execute(f"SELECT val FROM public.{pg_table}").fetchall() == [("seed",)]


def test_extract_sessions_are_read_only_by_default(pg, pg_table):
    with pg.connect("extract") as conn:
        assert conn.execute("SHOW default_transaction_read_only").fetchone() == ("on",)
        with pytest.raises(errors.ReadOnlySqlTransaction):
            conn.execute(f"INSERT INTO public.{pg_table} (val) VALUES ('x')")


@pytest.mark.parametrize(
    "sql",
    [
        "INSERT INTO public.{t} (val) VALUES ('x')",
        "UPDATE public.{t} SET val = 'x'",
        "DELETE FROM public.{t}",
        "CREATE TABLE public.{t}_extract_made (id INT)",
    ],
)
def test_extract_has_no_write_grants_even_in_a_read_write_transaction(pg, pg_table, sql):
    with pg.connect("extract") as conn:
        conn.execute("SET SESSION CHARACTERISTICS AS TRANSACTION READ WRITE")
        with pytest.raises(errors.InsufficientPrivilege):
            conn.execute(sql.format(t=pg_table))


# ---- database-level isolation ----


@pytest.mark.parametrize("role", ["app", "extract"])
@pytest.mark.parametrize("other_db", ["postgres", "template1"])
def test_service_roles_cannot_connect_to_other_databases(pg, role, other_db):
    with pytest.raises(psycopg.OperationalError, match="permission denied"):
        pg.connect(role, dbname=other_db).close()


# ---- server settings ----


def test_wal_level_matches_cdc_plan(pg):
    with pg.connect("extract") as conn:
        wal_level = conn.execute("SHOW wal_level").fetchone()[0]
    assert wal_level == ("logical" if pg.cdc else "replica")


def test_server_timezone_is_utc(pg):
    with pg.connect("extract") as conn:
        assert conn.execute("SHOW timezone").fetchone()[0] in ("UTC", "Etc/UTC")
