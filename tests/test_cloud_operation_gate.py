"""Run the production CloudOperationGate against deterministic request interleavings."""
from pathlib import Path
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]
GATE = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers/CloudOperationGate.java"
TEST = ROOT / "tests/cloud/CloudOperationGateTest.java"


def test_cloud_operation_gate(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    subprocess.run(["javac", "-d", str(tmp_path), str(GATE), str(TEST)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path),
                    "tw.nekomimi.nekogram.helpers.CloudOperationGateTest"], check=True)
