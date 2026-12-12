"""Ground-truth manifest of a generator run (spec §4.6.6, §4.6.8).

One JSON Lines file per run in ``data/generator/manifests/`` (git-ignored):

* a ``run`` line: command, profile, seed, as-of date, write path, start time;
* one ``defect`` line per injected defect: which record, which field, the value written
  and how the platform is expected to handle it;
* ``written`` lines: the identity ranges each table received through the legacy path, so
  a test can tell which rows came from where without listing every row;
* an ``end`` line: row counts and the end time.

DQ tests (M2) compare their results with these files.
"""

from __future__ import annotations

import json
from dataclasses import asdict
from datetime import UTC, date, datetime
from pathlib import Path
from typing import Any

from generator.world import Defect

MANIFEST_DIR = Path(__file__).resolve().parents[1] / "data" / "generator" / "manifests"


class Manifest:
    def __init__(self, command: str, *, path: str, directory: Path = MANIFEST_DIR, **run: Any):
        started = datetime.now(UTC)
        self.run_id = f"{started:%Y%m%dT%H%M%S%fZ}-{command}"
        directory.mkdir(parents=True, exist_ok=True)
        self.file = directory / f"{self.run_id}.jsonl"
        self._handle = self.file.open("w", encoding="utf-8", newline="\n")
        self._write(
            {"type": "run", "run_id": self.run_id, "command": command, "path": path, "started_at": started, **run}
        )

    def defects(self, defects: list[Defect], *, path: str) -> None:
        for d in defects:
            self._write({"type": "defect", "path": path, **asdict(d)})

    def written(self, entity: str, ranges: list[tuple[Any, Any]]) -> None:
        self._write({"type": "written", "entity": entity, "ranges": [list(r) for r in ranges]})

    def close(self, counts: dict[str, int], **extra: Any) -> None:
        self._write({"type": "end", "finished_at": datetime.now(UTC), "counts": counts, **extra})
        self._handle.close()

    def _write(self, entry: dict[str, Any]) -> None:
        self._handle.write(json.dumps(entry, default=_json_default, ensure_ascii=False) + "\n")
        self._handle.flush()


def read_manifest(path: Path) -> list[dict[str, Any]]:
    with path.open(encoding="utf-8") as handle:
        return [json.loads(line) for line in handle if line.strip()]


def _json_default(value: Any) -> Any:
    if isinstance(value, (datetime, date)):
        return value.isoformat()
    raise TypeError(f"not JSON serialisable: {type(value).__name__}")


def compress_ranges(values: list[int]) -> list[tuple[int, int]]:
    """[1, 2, 3, 7, 8] -> [(1, 3), (7, 8)]."""
    ranges: list[tuple[int, int]] = []
    for value in sorted(values):
        if ranges and value == ranges[-1][1] + 1:
            ranges[-1] = (ranges[-1][0], value)
        else:
            ranges.append((value, value))
    return ranges
