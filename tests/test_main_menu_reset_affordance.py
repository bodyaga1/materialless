"""The editor's Reset affordance tracks explicit menu customization, not visible-list equality."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
EDITOR = JAVA / "app/exteraless/settings/OpenExteraAppNavigationActivity.java"
DRAWER = JAVA / "app/exteraless/drawer"
FIXTURE = ROOT / "tests/settings/MainMenuResetFixture.java"


def test_main_menu_reset_affordance(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    editor = EDITOR.read_text(encoding="utf-8")
    editor_methods = "\n".join(java_block(editor, name) for name in (
        "private void resetMenuLayout()", "private void updateResetButtonVisibility("))
    layout = (DRAWER / "MainMenuLayout.java").read_text(encoding="utf-8")
    item = (DRAWER / "MainMenuItem.java").read_text(encoding="utf-8")
    layout = re.sub(r"(?m)^(?:package|import) .*;\n", "", layout).replace("public final class MainMenuLayout", "final class MainMenuLayout")
    item = re.sub(r"(?m)^(?:package|import) .*;\n", "", item).replace("public enum MainMenuItem", "enum MainMenuItem")
    source = FIXTURE.read_text(encoding="utf-8").replace("//PRODUCTION_LAYOUT", layout).replace("//PRODUCTION_ITEM", item).replace("//PRODUCTION_EDITOR", editor_methods)
    path = tmp_path / FIXTURE.name
    path.write_text(source, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", tmp_path, path], check=True)
    subprocess.run([java, "-ea", "-cp", tmp_path, "MainMenuResetFixture"], check=True)


def test_explicit_customization_selects_the_actual_overflow_menu_path():
    # The uncustomized overflow is a separate legacy menu, even if a saved
    # visible list happens to equal the drawer's default item order.
    dialogs = (JAVA / "org/telegram/ui/DialogsActivity.java").read_text(encoding="utf-8")
    assert "if (MainMenuLayout.isCustomized()) {\n                MainMenuHelper.addConfiguredItemOptions(" in dialogs
    editor = EDITOR.read_text(encoding="utf-8")
    method = java_block(editor, "private void updateResetButtonVisibility(")
    assert "MainMenuLayout.isCustomized()" in method
    assert "getDefaultLayout()" not in method
