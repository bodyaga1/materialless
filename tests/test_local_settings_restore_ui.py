"""Exercise the actual local restore UI adapter with queued synthetic results.

The settings/sticker persistence contract is tested separately; this fixture
models UI callbacks, lifecycle, dialogs and restart requests without Android.
"""
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
HELPER = JAVA / "tw/nekomimi/nekogram/helpers/SettingsBackupHelper.java"
FIXTURE = ROOT / "tests/settings/LocalRestoreUiFixture.java"


def _members(source):
    start = source.index("    private static LocalRestoreUi activeLocalRestore;")
    end = source.index("    public static void importSettings(JsonObject configJson)", start)
    return source[start:end]


def test_local_restore_ui_outcomes(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    source = HELPER.read_text(encoding="utf-8")
    fixture = FIXTURE.read_text(encoding="utf-8")
    combined = fixture.replace("//PRODUCTION_RESULT", java_block(source, "public enum LocalRestoreResult"))
    combined = combined.replace("//PRODUCTION", _members(source))
    names = sorted(set(re.findall(r"R\.string\.(\w+)", combined)))
    combined = combined.replace("//RESOURCES", "\n".join(
        f"static final int {name} = {i};" for i, name in enumerate(names, 1)))
    path = tmp_path / "LocalRestoreUiFixture.java"
    path.write_text(combined, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", tmp_path, path], check=True)
    subprocess.run([java, "-ea", "-cp", tmp_path, "LocalRestoreUiFixture"], check=True)


def test_local_restore_ui_resources():
    body = _members(HELPER.read_text(encoding="utf-8"))
    new_keys = set(re.findall(r"R\.string\.(LocalConfigRestore\w+)", body))
    assert new_keys == {
        "LocalConfigRestoreBusy", "LocalConfigRestorePending", "LocalConfigRestoreInvalidFile",
        "LocalConfigRestoreFailed", "LocalConfigRestoreStickersFailed",
        "LocalConfigRestorePartiallyCompleted", "LocalConfigRestoreCompleted",
        "LocalConfigRestoreReading", "LocalConfigRestoreReadTimeout", "LocalConfigRestoreReadBusy", "LocalConfigRestoreReadFailed",
    }
    # The common no-compatible setting detail is intentionally reused.
    needed = new_keys | {"CloudConfigNoSupportedSettings"}
    localized = []
    for directory in ("values", "values-ru-rRU"):
        path = ROOT / "TMessagesProj/src/main/res" / directory / "strings_neko.xml"
        elements = ET.parse(path).getroot().findall("string")
        found = {}
        for key in needed:
            entries = [entry for entry in elements if entry.get("name") == key]
            assert len(entries) == 1, (directory, key)
            text = "".join(entries[0].itertext()).strip()
            assert text, (directory, key)
            found[key] = text
        localized.append(found)
    for key in needed:
        assert localized[0][key] != localized[1][key], key
