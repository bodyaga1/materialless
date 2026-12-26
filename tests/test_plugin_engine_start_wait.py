"""Exercise the real monotonic engine-start waiter with controlled receipts/clock."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block


ROOT = Path(__file__).resolve().parents[1]
CONTROLLER = ROOT / "TMessagesProj/src/main/java/app/exteraless/plugins/PluginsController.java"
FIXTURE = ROOT / "tests/onboarding/PluginEngineStartWaitFixture.java"


def test_engine_start_wait(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    wait = java_block(CONTROLLER.read_text(encoding="utf-8"), "private boolean awaitEngineStarted(")
    harness = tmp_path / "PluginEngineStartWaitFixture.java"
    harness.write_text(FIXTURE.read_text(encoding="utf-8").replace("// PRODUCTION_WAIT", wait),
                       encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(tmp_path), str(harness)],
                   check=True, timeout=30)
    subprocess.run([java, "-ea", "-cp", str(tmp_path), "PluginEngineStartWaitFixture"],
                   check=True, timeout=10)
