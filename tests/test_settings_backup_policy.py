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
        yes(SettingsBackupPolicy.allowsKey("mainconfig", "materialless_chat_backdrop", true));
        yes(SettingsBackupPolicy.allowsKey("mainconfig", "materialless_chat_backdrop", false));
        yes(SettingsBackupPolicy.expectedKind("mainconfig", "materialless_chat_backdrop") == SettingsBackupPolicy.Kind.INT);
        yes(SettingsBackupPolicy.cloudKind("mainconfig", "materialless_chat_backdrop", false) == SettingsBackupPolicy.Kind.INT);
        no(SettingsBackupPolicy.allowsKey("mainconfig", "materialless_chat_backdrop_long", true));
        no(SettingsBackupPolicy.allowsKey("mainconfig", "materialless_chat_backdrop_path", true));
        no(SettingsBackupPolicy.validCloudInt("materialless_chat_backdrop", -1));
        yes(SettingsBackupPolicy.validCloudInt("materialless_chat_backdrop", 0));
        yes(SettingsBackupPolicy.validCloudInt("materialless_chat_backdrop", 3));
        no(SettingsBackupPolicy.validCloudInt("materialless_chat_backdrop", 4));
        no(SettingsBackupPolicy.allowsKey("mainconfig", "autoNightLocationLatitude3_long", true));
        yes(SettingsBackupPolicy.allowsKey("mainconfig", "autoNightLocationLatitude3_long", false));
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
        no(SettingsBackupPolicy.allowsKey("aiConfig", "services", true));
        yes(SettingsBackupPolicy.allowsKey("aiConfig", "services", false));
        for (String key : new String[]{"ghostModeReadExclusion_1", "saveDeletedExclusion_1",
                "chatNameOverride_1", "nax_bookmarks_1", "TranscribeProviderCfAccountID",
                "TranscribeProviderOpenAiApiKey", "TranscribeProviderOpenAiApiBase", "LlmApiKey"}) {
            yes(SettingsBackupPolicy.allowsKey("nkmrcfg", key, false));
            no(SettingsBackupPolicy.allowsKey("nkmrcfg", key, true));
            yes(SettingsBackupPolicy.cloudKind("nkmrcfg", key, true) == null);
        }
        no(SettingsBackupPolicy.allowsKey("nkmrcfg", "TranscribeProviderGeminiApiKey", true));
        yes(SettingsBackupPolicy.cloudKind("nkmrcfg", "TranscribeProviderGeminiApiKey", true)
                == SettingsBackupPolicy.Kind.STRING);
        yes(SettingsBackupPolicy.cloudKind("materialless_features", "header_surface", false)
                == SettingsBackupPolicy.Kind.BOOL);
    }
}
''', encoding="utf-8")
    subprocess.run([javac, "-d", str(tmp_path), str(BASE / "SettingsBackupPolicy.java"), str(harness)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "tw.nekomimi.nekogram.helpers.BackupPolicyHarness"], check=True)
