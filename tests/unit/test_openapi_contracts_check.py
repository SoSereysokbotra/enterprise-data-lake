"""scripts/check_openapi_contracts.py: exported OpenAPI specs vs. contracts/ (spec §14)."""

from __future__ import annotations

import importlib.util
import sys
from pathlib import Path

SCRIPTS = Path(__file__).resolve().parents[2] / "scripts"


def load(name: str):
    spec = importlib.util.spec_from_file_location(name, SCRIPTS / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


def write(root: Path, relative: str, text: str) -> None:
    path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def test_openapi_check_reports_a_missing_export(tmp_path, monkeypatch, capsys):
    module = load("check_openapi_contracts")
    monkeypatch.setattr(module, "REPO_ROOT", tmp_path)
    assert module.main([]) == 1
    assert "is missing" in capsys.readouterr().err


def test_openapi_check_detects_a_change_and_update_accepts_it(tmp_path, monkeypatch, capsys):
    module = load("check_openapi_contracts")
    monkeypatch.setattr(module, "REPO_ROOT", tmp_path)
    for service, committed in module.SPECS.items():
        write(tmp_path, f"services/{service}/target/openapi/{service}-v1.yaml", "openapi: 3.1.0\n")
        write(tmp_path, committed.as_posix(), "openapi: 3.1.0\n")
    write(tmp_path, "services/claims-service/target/openapi/claims-service-v1.yaml", "openapi: 3.1.0\nnew: 1\n")

    assert module.main([]) == 1
    assert "+new: 1" in capsys.readouterr().err
    assert module.main(["--update"]) == 0
    assert module.main([]) == 0
