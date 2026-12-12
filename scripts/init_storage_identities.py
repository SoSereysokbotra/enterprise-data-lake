# /// script
# requires-python = ">=3.12,<3.13"
# dependencies = ["pyyaml>=6", "python-dotenv>=1.0"]
# ///
"""Generate the object store's identities from the access matrix (spec §6.1, §13; ADR-024).

infrastructure/storage/access-matrix.yaml is the single source of truth. This script turns
it, plus the keys in .env, into the ACTIVE backend's identity config. Generated files hold
secrets, so they are written to a git-ignored `generated/` folder and must never be
hand-edited.

Usage (from the repository root, BEFORE starting the `lake` profile):
    uv run scripts/init_storage_identities.py
    docker compose --profile lake up -d --force-recreate seaweedfs   # pick up changes

Backend-specific code is allowed here (scripts/init_*), never in application code (ADR-002).
"""

from __future__ import annotations

import json
import os
import sys
from collections.abc import Mapping
from pathlib import Path
from typing import Any

import yaml
from dotenv import load_dotenv

REPO_ROOT = Path(__file__).resolve().parent.parent
MATRIX_PATH = REPO_ROOT / "infrastructure" / "storage" / "access-matrix.yaml"
OUTPUT_PATHS = {"seaweedfs": REPO_ROOT / "infrastructure" / "storage" / "seaweedfs" / "generated" / "s3.json"}

PERMISSIONS = {"read", "write"}
# SeaweedFS bucket-scoped actions. "read" means get + list; "write" means put + delete.
SEAWEEDFS_ACTIONS: dict[str, tuple[str, ...]] = {"read": ("Read", "List"), "write": ("Write",)}
SEAWEEDFS_ADMIN_ACTIONS = ["Admin", "Read", "List", "Tagging", "Write"]


class ConfigError(Exception):
    """The matrix or the environment is invalid; the message says what to fix."""


def load_matrix(path: Path = MATRIX_PATH) -> dict[str, Any]:
    with path.open(encoding="utf-8") as fh:
        return yaml.safe_load(fh)


def validate_matrix(matrix: Mapping[str, Any]) -> None:
    buckets = matrix.get("buckets") or []
    if not buckets:
        raise ConfigError("access matrix: 'buckets' is empty")
    seen_ids: set[str] = set()
    seen_env: set[str] = set()
    for comp in matrix.get("components") or []:
        cid, env_id = comp.get("id"), comp.get("env_id")
        if not cid or not env_id:
            raise ConfigError(f"access matrix: component needs 'id' and 'env_id': {comp}")
        if cid in seen_ids or env_id in seen_env:
            raise ConfigError(f"access matrix: duplicate component id or env_id: {cid}/{env_id}")
        seen_ids.add(cid)
        seen_env.add(env_id)
        for bucket_var, perms in (comp.get("access") or {}).items():
            if bucket_var not in buckets:
                raise ConfigError(f"access matrix: {cid} references unknown bucket {bucket_var}")
            if not perms or not set(perms) <= PERMISSIONS:
                raise ConfigError(f"access matrix: {cid}.{bucket_var} has invalid permissions {perms}")


def _require(env: Mapping[str, str], name: str) -> str:
    value = (env.get(name) or "").strip()
    if not value:
        raise ConfigError(f"environment variable {name} is not set (see .env.example)")
    return value


def render_seaweedfs(matrix: Mapping[str, Any], env: Mapping[str, str]) -> dict[str, Any]:
    """Return SeaweedFS's s3.json content: one admin identity plus one per component."""
    validate_matrix(matrix)
    bucket_names = {var: _require(env, var) for var in matrix["buckets"]}

    identities: list[dict[str, Any]] = [
        {
            "name": "admin",
            "credentials": [
                {"accessKey": _require(env, "S3_ADMIN_ACCESS_KEY"), "secretKey": _require(env, "S3_ADMIN_SECRET_KEY")}
            ],
            "actions": SEAWEEDFS_ADMIN_ACTIONS,
        }
    ]
    for comp in matrix["components"]:
        actions: list[str] = []
        for bucket_var, perms in comp["access"].items():
            for perm in sorted(perms):  # deterministic output
                actions += [f"{a}:{bucket_names[bucket_var]}" for a in SEAWEEDFS_ACTIONS[perm]]
        identities.append(
            {
                "name": comp["id"],
                "credentials": [
                    {
                        "accessKey": _require(env, f"S3_ACCESS_KEY_{comp['env_id']}"),
                        "secretKey": _require(env, f"S3_SECRET_KEY_{comp['env_id']}"),
                    }
                ],
                "actions": actions,
            }
        )

    access_keys = [i["credentials"][0]["accessKey"] for i in identities]
    duplicates = {k for k in access_keys if access_keys.count(k) > 1}
    if duplicates:
        raise ConfigError(f"access keys must be unique per identity; duplicated: {sorted(duplicates)}")
    return {"identities": identities}


RENDERERS = {"seaweedfs": render_seaweedfs}


def main() -> int:
    load_dotenv(REPO_ROOT / ".env")
    backend = os.environ.get("STORAGE_BACKEND", "seaweedfs").strip()
    if backend not in RENDERERS:
        print(
            f"error: no identity generator for STORAGE_BACKEND={backend!r} (supported: {sorted(RENDERERS)})",
            file=sys.stderr,
        )
        return 1
    try:
        content = RENDERERS[backend](load_matrix(), os.environ)
    except ConfigError as err:
        print(f"error: {err}", file=sys.stderr)
        return 1

    out = OUTPUT_PATHS[backend]
    out.parent.mkdir(parents=True, exist_ok=True)
    if out.is_dir():
        # Docker creates an empty directory at a missing bind-mount source. Remove it if empty.
        if any(out.iterdir()):
            print(f"error: {out} is a non-empty directory; remove it manually", file=sys.stderr)
            return 1
        out.rmdir()
        print(f"note: removed empty directory left by Docker at {out.relative_to(REPO_ROOT).as_posix()}")
    out.write_text(json.dumps(content, indent=2) + "\n", encoding="utf-8")
    names = [i["name"] for i in content["identities"]]
    print(f"wrote {out.relative_to(REPO_ROOT).as_posix()} ({len(names)} identities: {', '.join(names)})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
