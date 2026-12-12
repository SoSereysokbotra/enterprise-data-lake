"""scripts/check_storage_portability.py: only the S3 API outside infrastructure/ (spec §15.4.1)."""

from __future__ import annotations

import importlib.util
import sys
from pathlib import Path

import pytest

SCRIPTS = Path(__file__).resolve().parents[2] / "scripts"


def load(name: str):
    spec = importlib.util.spec_from_file_location(name, SCRIPTS / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


@pytest.fixture
def portability(tmp_path, monkeypatch):
    module = load("check_storage_portability")
    monkeypatch.setattr(module, "REPO_ROOT", tmp_path)
    return module, tmp_path


def write(root: Path, relative: str, text: str) -> None:
    path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def test_the_repository_uses_only_the_s3_api():
    assert load("check_storage_portability").offenders() == []


@pytest.mark.parametrize(
    "relative, text",
    [
        ("ingestion/x.py", "from minio import Minio\n"),
        ("generator/y.py", "import seaweedfs_client\n"),
        ("services/a/src/main/java/A.java", "package a;\nimport io.minio.MinioClient;\n"),
    ],
)
def test_backend_sdks_are_flagged_in_application_code(portability, relative, text):
    module, root = portability
    write(root, relative, text)
    assert len(module.offenders()) == 1


@pytest.mark.parametrize("relative", ["infrastructure/storage/tool.py", "scripts/init_backend.py"])
def test_backend_sdks_are_allowed_in_infrastructure_and_init_scripts(portability, relative):
    module, root = portability
    write(root, relative, "from minio import Minio\n")
    assert module.offenders() == []


def test_mentioning_a_backend_is_not_importing_it(portability):
    module, root = portability
    write(root, "ingestion/z.py", '"""SeaweedFS is the active backend; we never import minio."""\nimport boto3\n')
    assert module.offenders() == []
