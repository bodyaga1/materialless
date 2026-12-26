"""Run actual LaunchActivity cloud handoffs against synthetic session reset races."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
LAUNCH = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java"
FIXTURE = ROOT / "tests/onboarding/CloudLaunchSessionFixture.java"


def test_queued_cloud_handoffs_retain_account_session(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    source = LAUNCH.read_text(encoding="utf-8")
    methods = "\n".join(java_block(source, name) for name in (
        "public void maybeOpenOnboardingCloud(", "public boolean openCloudSettingsFromSetup(",
        "public boolean canOpenCloudSettingsFromSetup(", "public boolean allowsOnboardingPickerResult(",
    ))
    path = tmp_path / "CloudLaunchSessionFixture.java"
    path.write_text(FIXTURE.read_text(encoding="utf-8").replace("// PRODUCTION", methods), encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", tmp_path, path], check=True)
    subprocess.run([java, "-ea", "-cp", tmp_path, "CloudLaunchSessionFixture"], check=True)
