"""Unit tests for scripts/init_storage_identities.py (ADR-024 generator)."""

from __future__ import annotations

import copy
import importlib.util
from pathlib import Path

import pytest

REPO_ROOT = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location(
    "init_storage_identities", REPO_ROOT / "scripts" / "init_storage_identities.py"
)
gen = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gen)

MATRIX = {
    "buckets": ["BUCKET_LANDING", "BUCKET_BRONZE"],
    "components": [
        {"id": "file_drop", "env_id": "FILE_DROP", "access": {"BUCKET_LANDING": ["write"]}},
        {"id": "trino", "env_id": "TRINO", "access": {"BUCKET_BRONZE": ["read"]}},
        {
            "id": "ingestion",
            "env_id": "INGESTION",
            "access": {"BUCKET_LANDING": ["read", "write"], "BUCKET_BRONZE": ["read", "write"]},
        },
    ],
}
ENV = {
    "BUCKET_LANDING": "landing",
    "BUCKET_BRONZE": "bronze",
    "S3_ADMIN_ACCESS_KEY": "adm",
    "S3_ADMIN_SECRET_KEY": "adm-secret",
    "S3_ACCESS_KEY_FILE_DROP": "fd",
    "S3_SECRET_KEY_FILE_DROP": "fd-secret",
    "S3_ACCESS_KEY_TRINO": "tr",
    "S3_SECRET_KEY_TRINO": "tr-secret",
    "S3_ACCESS_KEY_INGESTION": "in",
    "S3_SECRET_KEY_INGESTION": "in-secret",
}


def actions_of(result: dict, name: str) -> list[str]:
    return next(i["actions"] for i in result["identities"] if i["name"] == name)


def test_permissions_map_to_bucket_scoped_actions():
    result = gen.render_seaweedfs(MATRIX, ENV)
    assert actions_of(result, "file_drop") == ["Write:landing"]  # write only: no Read/List
    assert actions_of(result, "trino") == ["Read:bronze", "List:bronze"]  # read = get + list
    assert actions_of(result, "ingestion") == [
        "Read:landing",
        "List:landing",
        "Write:landing",
        "Read:bronze",
        "List:bronze",
        "Write:bronze",
    ]


def test_bucket_names_come_from_environment():
    env = dict(ENV, BUCKET_LANDING="custom-landing")
    assert actions_of(gen.render_seaweedfs(MATRIX, env), "file_drop") == ["Write:custom-landing"]


def test_admin_identity_first_and_unscoped():
    admin = gen.render_seaweedfs(MATRIX, ENV)["identities"][0]
    assert admin["name"] == "admin"
    assert "Admin" in admin["actions"]
    assert all(":" not in a for a in admin["actions"])


def test_every_component_gets_own_credentials():
    result = gen.render_seaweedfs(MATRIX, ENV)
    creds = {i["name"]: i["credentials"][0]["accessKey"] for i in result["identities"]}
    assert creds == {"admin": "adm", "file_drop": "fd", "trino": "tr", "ingestion": "in"}


def test_output_is_deterministic():
    assert gen.render_seaweedfs(MATRIX, ENV) == gen.render_seaweedfs(MATRIX, ENV)


@pytest.mark.parametrize(
    "missing", ["S3_ACCESS_KEY_TRINO", "S3_SECRET_KEY_FILE_DROP", "S3_ADMIN_SECRET_KEY", "BUCKET_BRONZE"]
)
def test_missing_environment_variable_is_an_error(missing):
    env = {k: v for k, v in ENV.items() if k != missing}
    with pytest.raises(gen.ConfigError, match=missing):
        gen.render_seaweedfs(MATRIX, env)


def test_duplicate_access_keys_are_rejected():
    env = dict(ENV, S3_ACCESS_KEY_TRINO="fd")
    with pytest.raises(gen.ConfigError, match="unique"):
        gen.render_seaweedfs(MATRIX, env)


def test_unknown_bucket_is_rejected():
    matrix = copy.deepcopy(MATRIX)
    matrix["components"][0]["access"] = {"BUCKET_NOPE": ["write"]}
    with pytest.raises(gen.ConfigError, match="unknown bucket"):
        gen.render_seaweedfs(matrix, ENV)


def test_invalid_permission_is_rejected():
    matrix = copy.deepcopy(MATRIX)
    matrix["components"][1]["access"] = {"BUCKET_BRONZE": ["admin"]}
    with pytest.raises(gen.ConfigError, match="invalid permissions"):
        gen.render_seaweedfs(matrix, ENV)


def test_real_matrix_is_valid():
    """The committed access matrix must always pass validation."""
    gen.validate_matrix(gen.load_matrix())
