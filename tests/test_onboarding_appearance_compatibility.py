"""Run actual onboarding appearance draft and write policy against ordinary existing choices."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
FIXTURE = Path(__file__).parent / "onboarding/OnboardingAppearanceCompatibilityFixture.java"

@pytest.fixture(scope="module")
def appearance_classes(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    src = (BASE / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(src, name) for name in (
        "private static int validFont(", "private static OnboardingPreferenceDraft readInitial(",
        "private boolean checkedBooleanWrite(", "public boolean apply()", "private static boolean applyThemeChoice(",
    ))
    methods += "\n" + "\n".join(next(line for line in src.splitlines() if f"public boolean {name}()" in line) for name in ("didFontApplyFail", "didFontApplyUnconfirmed", "didBooleanApplyFail", "didThemeApplyFail", "didApplyFail"))
    fields = "private boolean applied, restartRequired, fontApplyFailed, fontApplyUnconfirmed, booleanApplyFailed, themeApplyFailed;"
    dock = java_block((BASE.parent / "appearance/MainTabsUiHelper.java").read_text(encoding="utf-8"), "public static boolean isFloatingDock()")
    combined = FIXTURE.read_text(encoding="utf-8").replace("// PRODUCTION_FIELDS", fields).replace("// PRODUCTION_MEMBERS", methods).replace("// PRODUCTION_DOCK", dock)
    out = tmp_path_factory.mktemp("onboarding-appearance-compatibility")
    fixture = out / FIXTURE.name
    fixture.write_text(combined, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", out, fixture, BASE / "OnboardingPreferenceDraft.java"], check=True)
    return java, out

@pytest.mark.parametrize("scenario", ["classic", "enabled", "themes", "theme-identity", "actual-dock", "font-outcomes"])
def test_appearance_normal_compatibility(appearance_classes, scenario):
    java, out = appearance_classes
    subprocess.run([java, "-ea", "-cp", out, "app.exteraless.onboarding.OnboardingAppearanceCompatibilityFixture", scenario], check=True)
