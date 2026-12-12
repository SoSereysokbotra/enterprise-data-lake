"""Apply or inspect the platform_meta schema (spec §18 M1).

    uv run python -m ingestion.metadata migrate     # apply pending migrations (as the owner)
    uv run python -m ingestion.metadata status      # list migrations and whether they are applied

Idempotent: applied files are recorded in platform_meta_schema and never run twice. Running
it as setup (before the first extraction) needs PLATFORM_DB_OWNER_PASSWORD in .env.
"""

from __future__ import annotations

import argparse
import sys

import psycopg

from ingestion.metadata import schema

EXIT_OK, EXIT_ERROR = 0, 1


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        prog="ingestion.metadata", description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("migrate", help="apply pending migrations as the schema owner")
    sub.add_parser("status", help="list migrations and whether they are applied")
    args = parser.parse_args(argv)

    connection = schema.Connection.from_env()
    try:
        if args.command == "migrate":
            newly = connection.migrate()
            print(
                f"platform_meta: {len(newly)} migration(s) applied"
                + (f": {', '.join(newly)}" if newly else " (already up to date)")
            )
        else:
            missing = connection.missing()
            for version, _ in schema.migrations():
                print(f"  {'pending' if version in missing else 'applied'}  {version}")
    except schema.ConfigError as err:
        print(f"error: {err}", file=sys.stderr)
        return EXIT_ERROR
    except psycopg.Error as err:
        print(
            f"error: platform_meta is not reachable on {connection.host}:{connection.port} "
            f"(start it with `docker compose --profile lake up -d`): {err}",
            file=sys.stderr,
        )
        return EXIT_ERROR
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
