# /// script
# requires-python = ">=3.12,<3.13"
# dependencies = ["boto3>=1.35", "python-dotenv>=1.0"]
# ///
"""Create the lake's buckets through the S3 API (spec §6.1, §15.4.1; ADR-002, ADR-024).

Portable: uses only the S3 API (boto3), never a backend-specific SDK.
Idempotent: buckets that already exist are left untouched, so running it again is harmless.

Usage (from the repository root, with the `lake` profile running):
    uv run scripts/init_object_store.py

Configuration comes from the environment, or from `.env` if present:
    S3_ENDPOINT_HOST     endpoint as seen from the host (e.g. http://127.0.0.1:9000);
                         falls back to S3_ENDPOINT (the in-network address)
    S3_REGION, S3_PATH_STYLE_ACCESS
    S3_ADMIN_ACCESS_KEY, S3_ADMIN_SECRET_KEY   bootstrap credentials; no component uses them
    BUCKET_LANDING, BUCKET_BRONZE, BUCKET_SILVER, BUCKET_GOLD, BUCKET_PLATFORM
"""

from __future__ import annotations

import os
import sys
import time

import boto3
from botocore.config import Config
from botocore.exceptions import ClientError, EndpointConnectionError
from dotenv import load_dotenv

BUCKET_VARS = ("BUCKET_LANDING", "BUCKET_BRONZE", "BUCKET_SILVER", "BUCKET_GOLD", "BUCKET_PLATFORM")
READY_TIMEOUT_S = 60


def require(name: str) -> str:
    value = os.environ.get(name, "").strip()
    if not value:
        sys.exit(f"error: environment variable {name} is not set (see .env.example)")
    return value


def make_client():
    endpoint = os.environ.get("S3_ENDPOINT_HOST", "").strip() or require("S3_ENDPOINT")
    path_style = os.environ.get("S3_PATH_STYLE_ACCESS", "true").strip().lower() == "true"
    client = boto3.client(
        "s3",
        endpoint_url=endpoint,
        region_name=os.environ.get("S3_REGION", "us-east-1"),
        aws_access_key_id=require("S3_ADMIN_ACCESS_KEY"),
        aws_secret_access_key=require("S3_ADMIN_SECRET_KEY"),
        config=Config(s3={"addressing_style": "path" if path_style else "auto"}, retries={"max_attempts": 3}),
    )
    return client, endpoint


def wait_until_ready(client, endpoint: str) -> None:
    deadline = time.monotonic() + READY_TIMEOUT_S
    while True:
        try:
            client.list_buckets()
            return
        except EndpointConnectionError:
            if time.monotonic() > deadline:
                sys.exit(f"error: object store at {endpoint} not reachable after {READY_TIMEOUT_S}s")
            time.sleep(2)
        except ClientError as err:
            code = err.response.get("Error", {}).get("Code", "unknown")
            sys.exit(
                f"error: object store at {endpoint} rejected the admin credentials ({code}); "
                "check S3_ADMIN_ACCESS_KEY / S3_ADMIN_SECRET_KEY"
            )


def ensure_bucket(client, name: str, existing: set[str]) -> str:
    if name in existing:
        return "exists"
    try:
        client.create_bucket(Bucket=name)
        return "created"
    except ClientError as err:
        code = err.response.get("Error", {}).get("Code", "")
        if code in ("BucketAlreadyOwnedByYou", "BucketAlreadyExists"):
            return "exists"
        raise


def main() -> int:
    load_dotenv()  # no-op when .env is absent; real environment variables take precedence
    buckets = [require(var) for var in BUCKET_VARS]
    if len(set(buckets)) != len(buckets):
        sys.exit(f"error: bucket names must be distinct, got {buckets}")

    client, endpoint = make_client()
    wait_until_ready(client, endpoint)

    existing = {b["Name"] for b in client.list_buckets().get("Buckets", [])}
    for name in buckets:
        print(f"{name:<10} {ensure_bucket(client, name, existing)}")

    # Verify: every configured bucket must now be listed.
    present = {b["Name"] for b in client.list_buckets().get("Buckets", [])}
    missing = [b for b in buckets if b not in present]
    if missing:
        print(f"error: buckets missing after init: {missing}", file=sys.stderr)
        return 1
    print(f"ok: all {len(buckets)} buckets present at {endpoint}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
