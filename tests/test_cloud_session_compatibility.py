"""Normal authenticated-session behavior must survive stricter cloud ownership guards."""
import os
from pathlib import Path
import shutil
import subprocess

import pytest
from test_cloud_settings_integration import cloud_jvm

FIXTURE = Path(__file__).parent / "cloud/CloudSessionCompatibilityFixture.java"


@pytest.fixture(scope="module")
def session_jvm(cloud_jvm, tmp_path_factory):
    java, existing = cloud_jvm
    javac = shutil.which("javac")
    if not javac:
        pytest.skip("JDK required")
    target = tmp_path_factory.mktemp("cloud-session-compatibility")
    subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(existing), "-d", str(target), str(FIXTURE)], check=True)
    return java, target, existing


@pytest.mark.parametrize("scenario", ["profile-refresh-upload", "temporary-selection-switch",
                                      "same-uid-slots-cache", "fresh-session-restore"])
def test_cloud_session_compatibility(session_jvm, scenario):
    java, target, existing = session_jvm
    subprocess.run([java, "-ea", "-cp", os.pathsep.join(map(str, (target, existing))),
                    "CloudSessionCompatibilityFixture", scenario], timeout=20, check=True)
