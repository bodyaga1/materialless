"""Exercise actual SAF picker callbacks with synthetic Activity/session and provider boundaries."""
import re
import shutil
import subprocess
from pathlib import Path

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
FIXTURE = ROOT / "tests/settings/SettingsBackupPickerLifecycleFixture.java"


def test_settings_backup_picker_lifecycle(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    neko = (JAVA / "tw/nekomimi/nekogram/settings/NekoSettingsActivity.java").read_text(encoding="utf-8")
    mixed = (JAVA / "app/exteraless/settings/OpenExteraOtherActivity.java").read_text(encoding="utf-8")
    origin = (JAVA / "tw/nekomimi/nekogram/helpers/SettingsBackupPickerOrigin.java").read_text(encoding="utf-8")
    origin = re.sub(r"public final class SettingsBackupPickerOrigin", "final class SettingsBackupPickerOrigin", origin)
    origin = re.sub(r"(?m)^(?:package|import) .*;\n", "", origin)
    fields = lambda source: "\n".join(re.findall(r"(?m)^    private SettingsBackupPickerOrigin<[^>]+> \w+;", source))
    neko_members = fields(neko) + "\n" + "\n".join(java_block(neko, name) for name in (
        "private void openFilePicker()", "private void clearPendingBackupPicker()", "public void onFragmentDestroy()", "public void onActivityResultFragment(", "private static boolean isCurrentBackupRoute("))
    mixed_members = fields(mixed) + "\n" + "\n".join(java_block(mixed, name) for name in (
        "private void openEtgFilePicker()", "private void clearPendingEtgPicker()", "public void onFragmentDestroy()", "public void onActivityResultFragment(",
        "private static boolean isCurrentEtgRoute(", "private static void confirmRoutedEtgImport("))
    fixture = FIXTURE.read_text(encoding="utf-8").replace("//PRODUCTION_ORIGIN", origin).replace(
        "//PRODUCTION_NEKO", neko_members).replace("//PRODUCTION_MIXED", mixed_members)
    path = tmp_path / "SettingsBackupPickerLifecycleFixture.java"
    path.write_text(fixture, encoding="utf-8")
    cache = tmp_path / "cache"
    cache.mkdir()
    subprocess.run([javac, "-encoding", "UTF-8", "-d", tmp_path, path], check=True)
    subprocess.run([java, "-ea", "-cp", tmp_path, "SettingsBackupPickerLifecycleFixture", cache], check=True)


def test_settings_backup_picker_keeps_legacy_file_import():
    neko = (JAVA / "tw/nekomimi/nekogram/settings/NekoSettingsActivity.java").read_text(encoding="utf-8")
    selection = java_block(neko, "private DocumentSelectActivity getDocumentSelectActivity(")
    assert "SettingsBackupHelper.importSettings(parent, new File(files.get(0)))" in selection
    assert "importSettingsFromUri" not in selection
    assert "Intent.ACTION_GET_CONTENT" in java_block(neko, "private void openFilePicker()")
    mixed = (JAVA / "app/exteraless/settings/OpenExteraOtherActivity.java").read_text(encoding="utf-8")
    assert "Intent.ACTION_GET_CONTENT" in java_block(mixed, "private void openEtgFilePicker()")
    for result in (java_block(neko, "public void onActivityResultFragment("), java_block(mixed, "public void onActivityResultFragment(")):
        assert "openInputStream" not in result and "new File(" not in result and "MediaController.getFileName" not in result
    etg = java_block(mixed, "private static void confirmRoutedEtgImport(")
    assert "EtgBackupUi.confirmImportAsync(origin, uri," in etg
    assert "openInputStream" not in etg and "new File(" not in etg and "confirmEtgUri" not in mixed
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text(encoding="utf-8")
    assert chat.count("EtgBackupUi.confirmImportAsync(") == 2
    assert "EtgBackupUi.confirmImport(" not in chat
    legacy = (JAVA / "app/exteraless/backup/EtgBackupUi.java").read_text(encoding="utf-8")
    file_entry = java_block(legacy, "public static boolean confirmImport(BaseFragment fragment, File file)")
    assert "confirmImportAsync(fragment, file)" in file_entry and "return false" in file_entry and "return true" in file_entry
    assert "readBackup" not in file_entry  # never parse a user-selected file synchronously
    file_async = java_block(legacy, "public static void confirmImportAsync(BaseFragment fragment, File file)")
    assert "SettingsBackupHelper.prepareEtgImport(activity, file, stillCurrent," in file_async
    assert "confirmPreparedImport(origin, stillCurrent, preview)" in file_async
    assert "return matches && confirmImport(fragment, file)" in java_block(legacy, "public static boolean handleFileTap(")


def test_settings_picker_dispatch_precedes_top_fragment_routing():
    launch = (JAVA / "org/telegram/ui/LaunchActivity.java").read_text(encoding="utf-8")
    body = java_block(launch, "protected void onActivityResult(int requestCode")
    dispatch = "SettingsBackupPickerOrigin.dispatchActivityResult(this, requestCode, resultCode, data)"
    assert body.index("super.onActivityResult(requestCode, resultCode, data)") < body.index(dispatch) < body.index("fragment.onActivityResultFragment(")
    assert "if (" + dispatch + ") return;" in body
    assert "SettingsBackupPickerOrigin.onActivityDestroyed(this)" in java_block(launch, "protected void onDestroy()")
    import xml.etree.ElementTree as ET
    values = []
    for directory in ("values", "values-ru-rRU"):
        strings = ET.parse(ROOT / "TMessagesProj/src/main/res" / directory / "strings_neko.xml").getroot()
        entries = [item for item in strings.findall("string") if item.attrib.get("name") == "LocalConfigRestorePickerUnavailable"]
        assert len(entries) == 1 and entries[0].text.strip()
        values.append(entries[0].text)
    assert values[0] != values[1]
