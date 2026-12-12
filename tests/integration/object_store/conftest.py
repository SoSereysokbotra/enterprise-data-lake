"""Fixtures for the object-store conformance suite (spec §15.4.1; ADR-002, ADR-024).

Endpoint-agnostic: talks to whatever S3 endpoint .env points at, using only the S3 API.
Requires the `lake` profile to be running:
    uv run scripts/init_storage_identities.py
    docker compose --profile lake up -d --wait
    uv run scripts/init_object_store.py
    uv run pytest -m integration tests/integration/object_store
"""

from __future__ import annotations

import os
import uuid
from pathlib import Path

import boto3
import pytest
import yaml
from botocore.config import Config
from botocore.exceptions import EndpointConnectionError
from dotenv import load_dotenv

REPO_ROOT = Path(__file__).resolve().parents[3]
load_dotenv(REPO_ROOT / ".env")

MATRIX = yaml.safe_load((REPO_ROOT / "infrastructure" / "storage" / "access-matrix.yaml").read_text(encoding="utf-8"))
CONFORMANCE_PREFIX = "_conformance"


def endpoint_url() -> str:
    return os.environ.get("S3_ENDPOINT_HOST") or os.environ["S3_ENDPOINT"]


def make_client(access_key: str | None, secret_key: str | None, **config):
    kwargs = {}
    if access_key is None:  # anonymous
        from botocore import UNSIGNED

        kwargs["config"] = Config(signature_version=UNSIGNED, s3={"addressing_style": "path"}, **config)
    else:
        kwargs.update(
            aws_access_key_id=access_key,
            aws_secret_access_key=secret_key,
            config=Config(s3={"addressing_style": "path"}, retries={"max_attempts": 2}, **config),
        )
    return boto3.client(
        "s3", endpoint_url=endpoint_url(), region_name=os.environ.get("S3_REGION", "us-east-1"), **kwargs
    )


def component_client(env_id: str):
    ak, sk = os.environ.get(f"S3_ACCESS_KEY_{env_id}"), os.environ.get(f"S3_SECRET_KEY_{env_id}")
    if not ak or not sk:
        pytest.fail(f"S3_ACCESS_KEY_{env_id} / S3_SECRET_KEY_{env_id} not set in .env")
    return make_client(ak, sk)


@pytest.fixture(scope="session")
def admin():
    client = make_client(os.environ["S3_ADMIN_ACCESS_KEY"], os.environ["S3_ADMIN_SECRET_KEY"])
    try:
        client.list_buckets()
    except EndpointConnectionError:
        pytest.fail(
            f"object store not reachable at {endpoint_url()}; start it with: docker compose --profile lake up -d --wait"
        )
    return client


@pytest.fixture(scope="session")
def bucket_names() -> dict[str, str]:
    return {var: os.environ[var] for var in MATRIX["buckets"]}


@pytest.fixture(scope="session")
def run_prefix() -> str:
    """Unique key prefix per test run, so runs never collide and clean-up is targeted."""
    return f"{CONFORMANCE_PREFIX}/{uuid.uuid4().hex[:10]}/"


@pytest.fixture(scope="session")
def seeded(admin, bucket_names, run_prefix):
    """Put one seed object in every layer bucket; remove everything under run_prefix afterwards."""
    present = {b["Name"] for b in admin.list_buckets()["Buckets"]}
    missing = [b for b in bucket_names.values() if b not in present]
    if missing:
        pytest.fail(f"buckets missing: {missing}; run: uv run scripts/init_object_store.py")
    seed_key = f"{run_prefix}seed.txt"
    for bucket in bucket_names.values():
        admin.put_object(Bucket=bucket, Key=seed_key, Body=b"seed")
    yield seed_key
    for bucket in bucket_names.values():
        delete_prefix(admin, bucket, run_prefix)


def delete_prefix(client, bucket: str, prefix: str) -> None:
    paginator = client.get_paginator("list_objects_v2")
    for page in paginator.paginate(Bucket=bucket, Prefix=prefix):
        keys = [{"Key": o["Key"]} for o in page.get("Contents", [])]
        for i in range(0, len(keys), 1000):
            client.delete_objects(Bucket=bucket, Delete={"Objects": keys[i : i + 1000], "Quiet": True})
