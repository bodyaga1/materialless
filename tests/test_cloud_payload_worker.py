"""Exercise the actual bounded cloud payload worker (no Android or Telegram)."""
from pathlib import Path
import shutil
import subprocess

import pytest


ROOT = Path(__file__).resolve().parents[1]
WORKER = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers/CloudPayloadWorker.java"
FIXTURE = ROOT / "tests/settings/CloudPayloadWorkerFixture.java"


def test_bounded_cloud_payload_worker(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    subprocess.run(
        [javac, "-encoding", "UTF-8", "-d", str(tmp_path), str(WORKER), str(FIXTURE)],
        check=True,
    )
    subprocess.run(
        [java, "-ea", "-cp", str(tmp_path),
         "tw.nekomimi.nekogram.helpers.CloudPayloadWorkerFixture"],
        check=True, timeout=30,
    )
