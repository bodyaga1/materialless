"""Exercise the actual managed host ownership guards without Android or plugins."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"
FIXTURE = ROOT / "tests/onboarding/OnboardingPickerHostFixture.java"


def test_onboarding_picker_host_guards(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    fixture = FIXTURE.read_text(encoding="utf-8")
    for host, marker in (
        ("LaunchActivity", "//PRODUCTION_LAUNCH"),
        ("BubbleActivity", "//PRODUCTION_BUBBLE"),
        ("ExternalActionActivity", "//PRODUCTION_EXTERNAL"),
    ):
        source = (JAVA / f"{host}.java").read_text(encoding="utf-8")
        method = java_block(source, "public boolean allowsOnboardingPickerResult(BaseFragment owner)")
        assert fixture.count(marker) == 1
        fixture = fixture.replace(marker, method)
    path = tmp_path / "OnboardingPickerHostFixture.java"
    path.write_text(fixture, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", tmp_path, path], check=True)
    subprocess.run([java, "-ea", "-cp", tmp_path, "OnboardingPickerHostFixture"], check=True)
