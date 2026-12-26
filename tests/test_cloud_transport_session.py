"""Compile the real cloud transport, guarded resolver and gate with synthetic sessions.

All Telegram requests are recorded by fakes. The real project Gson parser
checks strict responses as well as which authenticated session can use them.
"""
import json
import os
from pathlib import Path
import shutil
import subprocess

import pytest


ROOT = Path(__file__).resolve().parents[1]
HELPERS = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers"
FIXTURE = ROOT / "tests/cloud/CloudTransportSessionFixture.json"


def test_session_pinned_cloud_transport(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    gson = next(Path.home().glob(".gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.14.0/*/gson-2.14.0.jar"), None)
    if not gson and os.environ.get("SETTINGS_TEST_GSON_JAR"):
        gson = Path(os.environ["SETTINGS_TEST_GSON_JAR"])
    if not gson or not gson.is_file():
        pytest.skip("Project Gson 2.14.0 required in Gradle cache or SETTINGS_TEST_GSON_JAR")
    files = []
    for name, source in json.loads(FIXTURE.read_text(encoding="utf-8")).items():
        path = tmp_path / "sources" / (name.replace(".", "/") + ".java")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source, encoding="utf-8")
        files.append(path)
    files += [HELPERS / filename for filename in
              ("CloudStorageHelper.java", "UserHelper.java", "CloudOperationGate.java")]
    output = tmp_path / "classes"
    output.mkdir()
    subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(gson), "-d", str(output), *map(str, files)],
                   check=True, timeout=30)
    subprocess.run([java, "-ea", "-cp", os.pathsep.join(map(str, (output, gson))),
                    "tw.nekomimi.nekogram.helpers.TransportHarness"],
                   check=True, timeout=20)
