"""Compare the services' exported OpenAPI specs with the committed ones in contracts/ (spec §14).

    ./mvnw -B -ntp verify                                   # in services/: writes target/openapi/*.yaml
    uv run python scripts/check_openapi_contracts.py        # fails on any difference (CI)
    uv run python scripts/check_openapi_contracts.py --update   # accept the new specs, then commit them

A changed API is a contract change for every consumer (the Python extractors, the simulator,
and from M2 the Claims API consumer contract test). It has to show up as a diff in
contracts/ in the same pull request, so it is reviewed rather than slipping through.
"""

from __future__ import annotations

import argparse
import difflib
import shutil
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[1]

# service -> committed spec, next to the data contracts of the same source system
SPECS = {
    "customer-service": Path("contracts/crm/customer-service-v1.yaml"),
    "policy-service": Path("contracts/policy/policy-service-v1.yaml"),
    "payment-service": Path("contracts/payment/payment-service-v1.yaml"),
    "claims-service": Path("contracts/claims/claims-service-v1.yaml"),
}


def exported(service: str) -> Path:
    return REPO_ROOT / "services" / service / "target" / "openapi" / f"{service}-v1.yaml"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--update", action="store_true", help="copy the exported specs over the committed ones")
    args = parser.parse_args(argv)

    problems = 0
    for service, committed_rel in SPECS.items():
        source, committed = exported(service), REPO_ROOT / committed_rel
        if not source.is_file():
            print(
                f"error: {source.relative_to(REPO_ROOT)} is missing; run `./mvnw -B -ntp verify` in services/ "
                "(the *ApiIT integration tests export it)",
                file=sys.stderr,
            )
            problems += 1
            continue
        new = source.read_text(encoding="utf-8")
        old = committed.read_text(encoding="utf-8") if committed.is_file() else ""
        if new == old:
            print(f"ok       {committed_rel.as_posix()}")
            continue
        if args.update:
            committed.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, committed)
            print(f"updated  {committed_rel.as_posix()}")
            continue
        problems += 1
        print(f"CHANGED  {committed_rel.as_posix()}", file=sys.stderr)
        sys.stderr.writelines(
            difflib.unified_diff(
                old.splitlines(keepends=True),
                new.splitlines(keepends=True),
                fromfile=f"{committed_rel.as_posix()} (committed)",
                tofile=f"{source.relative_to(REPO_ROOT).as_posix()} (exported)",
            )
        )
    if problems and not args.update:
        print(
            "\nThe services' API differs from contracts/. If the change is intended, run "
            "`uv run python scripts/check_openapi_contracts.py --update` and commit contracts/ "
            "in the same pull request.",
            file=sys.stderr,
        )
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
