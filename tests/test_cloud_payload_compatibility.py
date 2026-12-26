"""Preserve legacy cloud wire format, consent and main-thread apply across worker handoff."""
import os
from pathlib import Path
import shutil
import subprocess

import pytest
from test_cloud_settings_integration import cloud_jvm

FIXTURE = Path(__file__).parent / "cloud/CloudPayloadCompatibilityFixture.java"


@pytest.fixture(scope="module")
def payload_jvm(cloud_jvm, tmp_path_factory):
    java, existing = cloud_jvm
    target = tmp_path_factory.mktemp("cloud-payload-compatibility")
    javac = shutil.which("javac")
    if not javac:
        pytest.skip("JDK required")
    subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(existing), "-d", str(target), str(FIXTURE)], check=True)
    return java, target, existing


@pytest.mark.parametrize("scenario", ["upload-wire", "legacy-plain", "legacy-gzip", "legacy-other-marker",
                                      "queued-upload-consent", "stale-after-decode", "revoked-before-worker", "revoked-before-dispatch",
                                      "revoked-then-reenabled"])
def test_cloud_payload_compatibility(payload_jvm, scenario):
    java, target, existing = payload_jvm
    subprocess.run([java, "-ea", "-cp", os.pathsep.join(map(str, (target, existing))),
                    "CloudPayloadCompatibilityFixture", scenario], timeout=20, check=True)
