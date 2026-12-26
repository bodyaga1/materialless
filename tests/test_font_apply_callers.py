"""Actual standalone font editor and system-font reset callers gate all completion on checked Apply."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SETTINGS = ROOT / "TMessagesProj/src/main/java/app/exteraless/settings"
FIX = Path(__file__).parent / "onboarding/FontApplyCallersFixture.java"

@pytest.fixture(scope="module")
def font_caller_classes(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    editor = (SETTINGS / "MaterialFontsActivity.java").read_text(encoding="utf-8")
    reset = (SETTINGS / "OpenExteraAppearanceActivity.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(editor, name) for name in (
        "private void applySelectedFont()", "private void fontApplyError(", "private void error()"))
    start = reset.index("        Boolean value = null;", reset.index("boolean clearTypefaces = false;"))
    end = reset.index("\n    }\n\n    private class ListAdapter", start)
    code = FIX.read_text(encoding="utf-8").replace("// PRODUCTION_EDITOR", methods).replace("// PRODUCTION_RESET", reset[start:end])
    out = tmp_path_factory.mktemp("font-apply-callers")
    path = out / FIX.name
    path.write_text(code, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(path)], check=True, timeout=30)
    return java, out

@pytest.mark.parametrize("locale", ["ru", "en"])
@pytest.mark.parametrize("scenario", ["loading", "invalid-low", "invalid-high", "rejected", "unconfirmed", "throw-weight", "throw-apply", "format-error", "success", "success-other", "retry", "destroyed-during-apply"])
def test_standalone_font_apply_callers(font_caller_classes, scenario, locale):
    java, out = font_caller_classes
    subprocess.run([java, "-ea", "-cp", str(out), "FontApplyCallersFixture", "editor", scenario, locale], check=True, timeout=15)

@pytest.mark.parametrize("scenario", ["success", "success-off", "toggle-false", "toggle-false-memory", "toggle-throw", "toggle-throw-memory", "toggle-read-fail", "toggle-initial-read-fail", "rejected", "unconfirmed", "throw-weight", "throw-apply", "clear-throw", "refresh-throw", "detached", "unrelated"])
def test_system_font_toggle_checked_reset(font_caller_classes, scenario):
    java, out = font_caller_classes
    subprocess.run([java, "-ea", "-cp", str(out), "FontApplyCallersFixture", "row", scenario], check=True, timeout=15)

def test_checked_font_handlers_wired_to_actual_buttons():
    editor = (SETTINGS / "MaterialFontsActivity.java").read_text(encoding="utf-8")
    reset = (SETTINGS / "OpenExteraAppearanceActivity.java").read_text(encoding="utf-8")
    assert "apply.setOnClickListener(v -> applySelectedFont())" in editor
    assert "setLoading(false)" in editor and "if (result == null) { error(); return; }" in editor
    pos = reset.index("if (position == useSystemFontsRow) {", reset.index("boolean clearTypefaces = false;"))
    assert "item = NekoConfig.typeface;\n            restart = true;\n            clearTypefaces = true;" in reset[pos:pos+200]
