"""Portable backups use an allowlist and do not restore install-local state."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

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
        for(String key : new String[]{"materialless_chat_card_density","materialless_chat_card_radius"}) {
            yes(SettingsBackupPolicy.allowsKey("mainconfig",key,true));
            yes(SettingsBackupPolicy.allowsKey("mainconfig",key,false));
            yes(SettingsBackupPolicy.expectedKind("mainconfig",key)==SettingsBackupPolicy.Kind.INT);
            for(int i=0;i<3;i++) yes(SettingsBackupPolicy.validCloudInt(key,i));
            no(SettingsBackupPolicy.validCloudInt(key,-1));no(SettingsBackupPolicy.validCloudInt(key,3));
            no(SettingsBackupPolicy.inNumericDomain("mainconfig",key,new java.math.BigDecimal("3")));
        }
        no(SettingsBackupPolicy.allowsKey("mainconfig", "autoNightLocationLatitude3_long", true));
        yes(SettingsBackupPolicy.allowsKey("mainconfig", "autoNightLocationLatitude3_long", false));
        yes(SettingsBackupPolicy.expectedKind("mainconfig", "autoNightLocationLatitude3_long") == SettingsBackupPolicy.Kind.LONG);
        no(SettingsBackupPolicy.allowsKey("mainconfig", "proxy_pass", true));
        // Profile Studio preferences are keyed by both owner and signed peer, not global
        // settings. Portable MLP3 codes move appearance only without disclosing these IDs.
        for (String key : new String[]{"materialless_profile_studio_v1_123_777",
                "materialless_profile_studio_v1_123_-777_shape", "materialless_profile_studio_v1_123_777_frame",
                "materialless_chat_appearance_v1_123_-777", "materialless_chat_appearance_v1_123_8589934592"}) {
            no(SettingsBackupPolicy.allowsKey("mainconfig", key, true));
            no(SettingsBackupPolicy.allowsKey("mainconfig", key, false));
        }
        no(SettingsBackupPolicy.allowsKey("nkmrcfg", "plugin_enabled_payload", true));
        no(SettingsBackupPolicy.allowsKey("nkmrcfg", "pluginsUnsafeMode", true));
        yes(SettingsBackupPolicy.allowsKey("nkmrcfg", "OEAppearanceFloatingDock", true));
        yes(SettingsBackupPolicy.allowsKey("nkmrcfg", "OEAppearanceExteraMusicPlayer", false));
        yes(SettingsBackupPolicy.cloudKind("nkmrcfg", "OEAppearanceExteraMusicPlayer", false) == SettingsBackupPolicy.Kind.BOOL);
        no(SettingsBackupPolicy.allowsKey("nkmrcfg", "OEAppearanceExteraMusicPlayer_long", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "materialless_redesigns", true));
        no(SettingsBackupPolicy.allowsKey("materialless_features", "group_header_buttons", true));
        no(SettingsBackupPolicy.allowsKey("materialless_features", "group_header_buttons", false));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "expressive_settings", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "material_motion", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "large_settings_cards", true));
        for(boolean local : new boolean[]{true,false}) yes(SettingsBackupPolicy.allowsKey("materialless_features", "header_style", local));
        yes(SettingsBackupPolicy.expectedKind("materialless_features", "header_style") == SettingsBackupPolicy.Kind.INT);
        yes(SettingsBackupPolicy.cloudKind("materialless_features", "header_style", false) == SettingsBackupPolicy.Kind.INT);
        for(int style=0;style<3;style++) yes(SettingsBackupPolicy.validCloudInt("header_style",style));
        no(SettingsBackupPolicy.validCloudInt("header_style",-1));
        no(SettingsBackupPolicy.validCloudInt("header_style",3));
        for(boolean local : new boolean[]{true,false}) yes(SettingsBackupPolicy.allowsKey("materialless_features", "splash_style", local));
        yes(SettingsBackupPolicy.expectedKind("materialless_features", "splash_style") == SettingsBackupPolicy.Kind.INT);
        yes(SettingsBackupPolicy.cloudKind("materialless_features", "splash_style", false) == SettingsBackupPolicy.Kind.INT);
        for(int style=0;style<3;style++) yes(SettingsBackupPolicy.validCloudInt("splash_style",style));
        no(SettingsBackupPolicy.validCloudInt("splash_style",-1));
        no(SettingsBackupPolicy.validCloudInt("splash_style",3));
        no(SettingsBackupPolicy.allowsKey("materialless_features", "splash_style_long", false));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "composer_button_shape", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "composer_button_shape", false));
        yes(SettingsBackupPolicy.expectedKind("materialless_features", "composer_button_shape") == SettingsBackupPolicy.Kind.INT);
        yes(SettingsBackupPolicy.cloudKind("materialless_features", "composer_button_shape", false) == SettingsBackupPolicy.Kind.INT);
        yes(SettingsBackupPolicy.validCloudInt("composer_button_shape", 0));
        yes(SettingsBackupPolicy.validCloudInt("composer_button_shape", 39));
        no(SettingsBackupPolicy.validCloudInt("composer_button_shape", 9));
        no(SettingsBackupPolicy.validCloudInt("composer_button_shape", 54));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "profile_avatar_shape", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "profile_avatar_shape", false));
        yes(SettingsBackupPolicy.expectedKind("materialless_features", "profile_avatar_shape") == SettingsBackupPolicy.Kind.INT);
        yes(SettingsBackupPolicy.cloudKind("materialless_features", "profile_avatar_shape", false) == SettingsBackupPolicy.Kind.INT);
        no(SettingsBackupPolicy.allowsKey("materialless_features", "profile_avatar_shape_long", false));
        no(SettingsBackupPolicy.validCloudInt("profile_avatar_shape", -1));
        yes(SettingsBackupPolicy.validCloudInt("profile_avatar_shape", 0));
        yes(SettingsBackupPolicy.validCloudInt("profile_avatar_shape", 14));
        no(SettingsBackupPolicy.validCloudInt("profile_avatar_shape", 15));
        no(SettingsBackupPolicy.validCloudInt("profile_avatar_shape", 29));
        yes(SettingsBackupPolicy.validCloudInt("profile_avatar_shape", 30));
        yes(SettingsBackupPolicy.validCloudInt("profile_avatar_shape", 53));
        no(SettingsBackupPolicy.validCloudInt("profile_avatar_shape", 54));
        for(String key : new String[]{"profile_avatar_frame","profile_avatar_photo_crop"}) {
            yes(SettingsBackupPolicy.allowsKey("materialless_features", key, false));
            yes(SettingsBackupPolicy.cloudKind("materialless_features", key, false)==SettingsBackupPolicy.Kind.INT);
            yes(SettingsBackupPolicy.expectedKind("materialless_features", key)==SettingsBackupPolicy.Kind.INT);
            no(SettingsBackupPolicy.validCloudInt(key,-1));
            no(SettingsBackupPolicy.allowsKey("materialless_features", key+"_long", false));
        }
        yes(SettingsBackupPolicy.validCloudInt("profile_avatar_frame", 167772160));
        no(SettingsBackupPolicy.validCloudInt("profile_avatar_frame", 0));
        yes(SettingsBackupPolicy.validCloudInt("profile_avatar_photo_crop", 20200));
        yes(SettingsBackupPolicy.validCloudInt("profile_avatar_photo_crop", 8120600));
        no(SettingsBackupPolicy.validCloudInt("profile_avatar_photo_crop", 8120601));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "profile_avatar_palette", true));
        yes(SettingsBackupPolicy.allowsKey("materialless_features", "profile_avatar_palette", false));
        yes(SettingsBackupPolicy.cloudKind("materialless_features", "profile_avatar_palette", false)==SettingsBackupPolicy.Kind.BOOL);

        for(boolean cloud : new boolean[]{true,false}) {
            yes(SettingsBackupPolicy.allowsKey("materialless_features", "compact_seal_showcase", cloud));
            no(SettingsBackupPolicy.allowsKey("materialless_features", "compact_seal_showcase_long", cloud));
        }
        yes(SettingsBackupPolicy.expectedKind("materialless_features", "compact_seal_showcase")==SettingsBackupPolicy.Kind.BOOL);
        yes(SettingsBackupPolicy.cloudKind("materialless_features", "compact_seal_showcase", false)==SettingsBackupPolicy.Kind.BOOL);
        no(SettingsBackupPolicy.allowsKey("materialless_features", "other", true));
        no(SettingsBackupPolicy.allowsKey("materialless_fonts", "local_face", true));
        no(SettingsBackupPolicy.portableFont(-1, 5, 7, 18));
        no(SettingsBackupPolicy.portableFont(5, 5, 7, 18));
        no(SettingsBackupPolicy.portableFont(7, 5, 7, 18));
        yes(SettingsBackupPolicy.portableFont(0, 5, 7, 18));
        yes(SettingsBackupPolicy.portableFont(8, 5, 7, 18));
        no(SettingsBackupPolicy.portableFont(19, 5, 7, 18));
        // Exact endpoint values remain supported; only out-of-domain values are rejected.
        yes(SettingsBackupPolicy.inNumericDomain("mainconfig", "selectedAutoNightType", new java.math.BigDecimal("0")));
        yes(SettingsBackupPolicy.inNumericDomain("mainconfig", "selectedAutoNightType", new java.math.BigDecimal("3")));
        no(SettingsBackupPolicy.inNumericDomain("mainconfig", "selectedAutoNightType", new java.math.BigDecimal("4")));
        no(SettingsBackupPolicy.inNumericDomain("mainconfig", "selectedAutoNightType", new java.math.BigDecimal("-2147483648")));
        yes(SettingsBackupPolicy.inNumericDomain("mainconfig", "autoNightDayStartTime", new java.math.BigDecimal("1439")));
        no(SettingsBackupPolicy.inNumericDomain("mainconfig", "autoNightDayStartTime", new java.math.BigDecimal("1440")));
        no(SettingsBackupPolicy.inNumericDomain("mainconfig", "autoNightDayEndTime", new java.math.BigDecimal("-1")));
        yes(SettingsBackupPolicy.inNumericDomain("mainconfig", "autoNightBrighnessThreshold_float", new java.math.BigDecimal("1")));
        no(SettingsBackupPolicy.inNumericDomain("mainconfig", "autoNightBrighnessThreshold_float", new java.math.BigDecimal("3.4028235e38")));
        yes(SettingsBackupPolicy.inNumericDomain("mainconfig", "bubbleRadius", new java.math.BigDecimal("17")));
        no(SettingsBackupPolicy.inNumericDomain("mainconfig", "bubbleRadius", new java.math.BigDecimal("-2147483648")));
        yes(SettingsBackupPolicy.inNumericDomain("nkmrcfg", "OEAppearanceSectionRadius", new java.math.BigDecimal("28")));
        no(SettingsBackupPolicy.inNumericDomain("nkmrcfg", "OEAppearanceSectionRadius", new java.math.BigDecimal("29")));
        // Do not guess ranges for unrelated, supported historical fields.
        yes(SettingsBackupPolicy.inNumericDomain("mainconfig", "autoNightLocationLatitude3_long", new java.math.BigDecimal("-46000000000000000")));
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
    subprocess.run([javac, "-d", str(tmp_path), str(BASE / "SettingsBackupPolicy.java"), str(ROOT / "TMessagesProj/src/main/java/app/exteraless/features/AvatarShapeIds.java"), str(ROOT / "TMessagesProj/src/main/java/app/exteraless/settingslist/AvatarFrameValues.java"), str(ROOT / "TMessagesProj/src/main/java/app/exteraless/settingslist/AvatarPhotoCropValues.java"), str(harness)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "tw.nekomimi.nekogram.helpers.BackupPolicyHarness"], check=True)


def test_restore_paths_have_distinct_admission_policies():
    helper = (BASE / "SettingsBackupHelper.java").read_text(encoding="utf-8")
    decode = java_block(helper, "static JsonObject parseCloudSettings(")
    cloud = java_block(helper, "static synchronized void applyCloudSettings(")
    local = java_block(helper, "private static int importPreferenceSections(")
    # The worker handles raw JSON, including repeated keys; only the guarded
    # continuation may apply the exact allowlist with freshly checked consent.
    assert "reader.setStrictness(Strictness.STRICT)" in decode
    assert "if (values.has(key))" in decode
    assert "getSharedPreferences" not in decode and "applyCloudSettings(" not in decode
    assert cloud.index("SettingsBackupPolicy.cloudKind") < cloud.index("preferences(entry.getKey())")
    assert cloud.index("validCloudValue") < cloud.index("preferences(entry.getKey())")
    assert cloud.index("staged.isEmpty()") < cloud.index("preferences(entry.getKey())")
    assert "throw new CloudNoSupportedSettingsException()" in cloud
    no_settings = java_block(helper, "static final class CloudNoSupportedSettingsException")
    assert "R.string.CloudConfigNoSupportedSettings" in no_settings
    assert "FaveStickersBackup.restore" not in cloud
    assert "PushListenerController.reconcilePushRegistration()" not in cloud
    assert "SettingsBackupPolicy.inNumericDomain(section, key" in helper
    # Local files still accept known legacy keys, count unchanged valid
    # preferences, and only await stickers through the separate dispatcher.
    assert local.index("SettingsBackupPolicy.allowsSection") < local.index("getSharedPreferences(spName")
    assert local.index("SettingsBackupPolicy.allowsKey") < local.index("editor.putBoolean")
    assert "isCompatibleRestoredValue(spName, key, value)" in local
    assert "isPortableFontEntry(element.getValue().getAsJsonObject(), key, value)" in local
    assert "FaveStickersBackup.restore" not in local
    assert "acceptedInSection++" in local
    assert "if (acceptedInSection == 0) continue;" in local
    assert "acceptedEntries += acceptedInSection;" in local
    assert "exportPortableAppearance(configJson)" in helper
    assert '"materialless_features"' in helper and '"materialless_fonts"' in helper
    assert "SettingsBackupPolicy.portableFont" in helper
    assert "weight_" in helper
