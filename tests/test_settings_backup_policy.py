"""Portable backups use an allowlist and do not restore install-local state."""
from pathlib import Path
import shutil
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers"


def test_backup_policy_against_java(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    harness = tmp_path / "BackupPolicyHarness.java"
    harness.write_text(r'''
package tw.nekomimi.nekogram.helpers;
public class BackupPolicyHarness {
    static void yes(boolean value) { if (!value) throw new AssertionError(); }
    static void no(boolean value) { yes(!value); }
    public static void main(String[] args) {
        for (String section : new String[]{"materialless_onboarding", "exteraless_plugins", "exteraless_plugin_grants", "plugin_settings_p", "userconfig1", "mainconfig1", "nekocloud", "../userconfing"}) {
            no(SettingsBackupPolicy.allowsSection(section, true));
            no(SettingsBackupPolicy.allowsSection(section, false));
        }
        yes(SettingsBackupPolicy.allowsSection("nkmrcfg", true));
        yes(SettingsBackupPolicy.allowsSection("themeconfig", false));
        no(SettingsBackupPolicy.allowsSection("themeconfig", true));
        for (String key : new String[]{"passcodeHash", "passcodeHash1", "passcodeType", "passcodeSalt", "currentUser", "useFingerprint", "autoLockIn"}) {
            no(SettingsBackupPolicy.allowsKey("userconfing", key, true));
        }
        yes(SettingsBackupPolicy.allowsKey("userconfing", "saveIncomingPhotos", true));
        no(SettingsBackupPolicy.allowsKey("mainconfig", "theme", true));
        yes(SettingsBackupPolicy.allowsKey("mainconfig", "theme", false));
        yes(SettingsBackupPolicy.allowsKey("mainconfig", "exteraless_chat_cards", true));
        yes(SettingsBackupPolicy.expectedKind("mainconfig", "exteraless_chat_cards") == SettingsBackupPolicy.Kind.BOOL);
        yes(SettingsBackupPolicy.allowsKey("mainconfig", "autoNightLocationLatitude3_long", true));
        yes(SettingsBackupPolicy.expectedKind("mainconfig", "autoNightLocationLatitude3_long") == SettingsBackupPolicy.Kind.LONG);
        no(SettingsBackupPolicy.allowsKey("mainconfig", "proxy_pass", true));
        no(SettingsBackupPolicy.allowsKey("nkmrcfg", "plugin_enabled_payload", true));
        no(SettingsBackupPolicy.allowsKey("nkmrcfg", "pluginsUnsafeMode", true));
        yes(SettingsBackupPolicy.allowsKey("nkmrcfg", "OEAppearanceFloatingDock", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "materialless_redesigns", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "expressive_settings", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "material_motion", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "large_settings_cards", true));
        no(SettingsBackupPolicy.allowsKey("materialless_features", "other", true));
        no(SettingsBackupPolicy.allowsKey("materialless_fonts", "local_face", true));
        no(SettingsBackupPolicy.portableFont(-1, 5, 7, 18));
        no(SettingsBackupPolicy.portableFont(5, 5, 7, 18));
        no(SettingsBackupPolicy.portableFont(7, 5, 7, 18));
        yes(SettingsBackupPolicy.portableFont(0, 5, 7, 18));
        yes(SettingsBackupPolicy.portableFont(8, 5, 7, 18));
        no(SettingsBackupPolicy.portableFont(19, 5, 7, 18));
        no(SettingsBackupPolicy.allowsKey("aiConfig", "history", true));
        yes(SettingsBackupPolicy.allowsKey("aiConfig", "services", true));
    }
}
''', encoding="utf-8")
    subprocess.run([javac, "-d", str(tmp_path), str(BASE / "SettingsBackupPolicy.java"), str(harness)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "tw.nekomimi.nekogram.helpers.BackupPolicyHarness"], check=True)


def test_cloud_restore_applies_policy_before_preferences():
    helper = (BASE / "SettingsBackupHelper.java").read_text(encoding="utf-8")
    cloud = (BASE / "CloudSettingsHelper.java").read_text(encoding="utf-8")
    assert "SettingsBackupHelper.importCloudSettings(GsonUtil.toJsonObject(json))" in cloud
    loop = helper[helper.index("for (Map.Entry<String, JsonElement> element : configJson.entrySet())"):]
    assert loop.index("SettingsBackupPolicy.allowsSection") < loop.index("getSharedPreferences(spName")
    assert loop.index("SettingsBackupPolicy.allowsKey") < loop.index("editor.putBoolean")
    assert "isCompatibleRestoredValue(spName, key, value)" in loop
    assert "isPortableFontEntry(element.getValue().getAsJsonObject(), key, value)" in loop
    assert "if (!cloud) app.exteraless.utils.FaveStickersBackup.restore" in loop
    assert "exportPortableAppearance(configJson)" in helper
    assert '"materialless_features"' in helper and '"materialless_fonts"' in helper
    assert "SettingsBackupPolicy.portableFont" in helper
    assert "weight_" in helper
