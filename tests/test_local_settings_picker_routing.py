"""Exercise actual settings picker routing with synthetic selected URIs only."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
NEKO = JAVA / "tw/nekomimi/nekogram/settings/NekoSettingsActivity.java"
OTHER = JAVA / "app/exteraless/settings/OpenExteraOtherActivity.java"
HELPER = JAVA / "tw/nekomimi/nekogram/helpers/SettingsBackupHelper.java"
ORIGIN = JAVA / "tw/nekomimi/nekogram/helpers/SettingsBackupPickerOrigin.java"
READER = JAVA / "tw/nekomimi/nekogram/helpers/LocalSettingsBackupReader.java"
FIXTURE = Path(__file__).parent / "settings/LocalSettingsPickerRoutingFixture.java"
RESULT = "public void onActivityResultFragment(int requestCode, int resultCode, Intent data)"


@pytest.fixture(scope="module")
def picker_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    neko, other = (path.read_text(encoding="utf-8") for path in (NEKO, OTHER))
    methods_neko = "\n".join(java_block(neko, name) for name in ("private void openFilePicker()", "private void clearPendingBackupPicker()", "public void onFragmentDestroy()", RESULT,
        "private static boolean isCurrentBackupRoute("))
    methods_other = "\n".join(java_block(other, name) for name in ("private void openEtgFilePicker()", "private void clearPendingEtgPicker()", "public void onFragmentDestroy()", RESULT,
        "private static boolean isCurrentEtgRoute(", "private static void confirmRoutedEtgImport("))
    origin = re.sub(r"(?m)^(?:package|import) .*;\n", "", ORIGIN.read_text(encoding="utf-8"))
    origin = origin.replace("public final class SettingsBackupPickerOrigin", "final class SettingsBackupPickerOrigin")
    fields_neko = "\n".join(re.findall(r"private SettingsBackupPickerOrigin<[^>]+> \w+;", neko))
    fields_other = "\n".join(re.findall(r"private SettingsBackupPickerOrigin<[^>]+> \w+;", other))
    source = FIXTURE.read_text(encoding="utf-8").replace("// NEKO_PICKER_FIELDS", fields_neko).replace("// OTHER_PICKER_FIELDS", fields_other)
    source = source.replace("// NEKO_PICKER_METHODS", methods_neko).replace("// OTHER_PICKER_METHODS", methods_other).replace("// PICKER_ORIGIN", origin)
    classifier = java_block(READER.read_text(encoding="utf-8"), "static boolean isJsonUri(")
    source = source.replace("// PRODUCTION_METADATA_CLASSIFIER", classifier)
    target = tmp_path_factory.mktemp("settings-picker-routing")
    path = target / FIXTURE.name
    path.write_text(source, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(target), str(path)], check=True)
    return java, target


@pytest.mark.parametrize("scenario", ["neko-json", "mixed-json", "mixed-etg", "cancel-and-invalid-results", "etg-provider-unavailable", "stale-picker-origin"])
def test_local_settings_picker_routing(picker_jvm, tmp_path, scenario):
    java, target = picker_jvm
    subprocess.run([java, "-ea", "-cp", str(target), "LocalSettingsPickerRoutingFixture", scenario, str(tmp_path)], check=True, timeout=10)


def test_legacy_file_import_entrypoints_remain():
    helper = HELPER.read_text(encoding="utf-8")
    for signature in ("public static void importSettings(Context context, File settingsFile)",
                      "public static void importSettingsConfirmed(Context context, File settingsFile)",
                      "public static void importSettings(JsonObject configJson)"):
        assert signature in helper
    neko = NEKO.read_text(encoding="utf-8")
    file_picker = java_block(neko, "private DocumentSelectActivity getDocumentSelectActivity(")
    assert "SettingsBackupHelper.importSettings(parent, new File(files.get(0)))" in file_picker
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text(encoding="utf-8")
    assert chat.count("SettingsBackupHelper.importSettings(getParentActivity(), finalLocFile)") >= 2
    # Both pre-existing .extera branches already ignored the synchronous bool;
    # only those consumers switch to the async File API, keeping old public APIs.
    assert "EtgBackupUi.confirmImportAsync(this, locFile)" in chat
    assert "EtgBackupUi.confirmImportAsync(ChatActivity.this, locFile)" in chat
    assert chat.count("EtgBackupUi.confirmImportAsync(") == 2
    etg_ui = (JAVA / "app/exteraless/backup/EtgBackupUi.java").read_text(encoding="utf-8")
    assert "public static boolean confirmImport(BaseFragment fragment, File file)" in etg_ui
    assert "public static boolean handleFileTap(BaseFragment fragment, File file, String documentName)" in etg_ui
    dispatch = "SettingsBackupPickerOrigin.dispatchActivityResult(this, requestCode, resultCode, data)"
    # Settings fragments can also be opened from a bubble or, through the
    # cache/profile screen, from Android's external Manage Space activity.
    for name in ("LaunchActivity", "BubbleActivity", "ExternalActionActivity"):
        host = (JAVA / f"org/telegram/ui/{name}.java").read_text(encoding="utf-8")
        result = java_block(host, "protected void onActivityResult(int requestCode, int resultCode, Intent data)")
        assert result.index("super.onActivityResult(") < result.index(dispatch), name
        if name == "ExternalActionActivity":
            # This host has no previous top-fragment result forwarding.
            assert "fragment.onActivityResultFragment(" not in result, name
        else:
            assert f"if ({dispatch}) return;" in result, name
            assert result.index(dispatch) < result.index("fragment.onActivityResultFragment("), name
            assert result.index(dispatch) < result.index("ThemeEditorView editorView"), name
        if name == "LaunchActivity":
            assert result.index(dispatch) < result.index("NotificationCenter.onActivityResultReceived")
        destroy = java_block(host, "protected void onDestroy()")
        assert "SettingsBackupPickerOrigin.onActivityDestroyed(this);" in destroy, name
