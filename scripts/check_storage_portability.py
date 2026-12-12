"""Fail if application code imports a backend-specific storage SDK (spec §15.4.1, ADR-002).

    uv run python scripts/check_storage_portability.py

Only the S3 API is allowed outside infrastructure/ and scripts/init_*: switching the object
store backend must not change application code. This flags Python and Java imports of the
MinIO SDK or anything SeaweedFS-specific.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[1]
SKIP_DIRS = {".git", ".venv", "node_modules", "target", "data", "__pycache__", ".ruff_cache", ".mypy_cache"}
FORBIDDEN = re.compile(r"^\s*(?:import|from)\s+[\w.]*(?:minio|seaweed)", re.IGNORECASE | re.MULTILINE)
SOURCES = ("*.py", "*.java")


def allowed(path: Path) -> bool:
    relative = path.relative_to(REPO_ROOT)
    if relative.parts[0] == "infrastructure":
        return True
    return relative.parts[0] == "scripts" and relative.name.startswith("init_")


def offenders() -> list[str]:
    found = []
    for pattern in SOURCES:
        for path in REPO_ROOT.rglob(pattern):
            if SKIP_DIRS.intersection(path.relative_to(REPO_ROOT).parts) or allowed(path):
                continue
            text = path.read_text(encoding="utf-8", errors="replace")
            for match in FORBIDDEN.finditer(text):
                line = text.count("\n", 0, match.start()) + 1
                found.append(f"{path.relative_to(REPO_ROOT).as_posix()}:{line}: {match.group(0).strip()}")
    return sorted(found)


def main() -> int:
    found = offenders()
    for entry in found:
        print(entry, file=sys.stderr)
    if found:
        print(
            "\nbackend-specific storage SDK used outside infrastructure/ and scripts/init_*; "
            "use the S3 API (boto3, s3a://) instead (spec §15.4.1)",
            file=sys.stderr,
        )
        return 1
    print("ok: only the S3 API is used outside infrastructure/ and scripts/init_*")
    return 0


if __name__ == "__main__":
    sys.exit(main())
