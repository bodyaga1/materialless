"""Run real settings import/export against in-memory SharedPreferences with controlled commit failures.

Host-only: CLOUD_SETTINGS_TEST_CLASSPATH can supply the project's Gson and a JVM org.json jar.
"""
import os
import re
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
HELPERS = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers"


def test_cloud_settings_commit_and_privacy(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    deps = os.environ.get("CLOUD_SETTINGS_TEST_CLASSPATH")
    if not deps:
        cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
        gson = sorted(cache.glob("com.google.code.gson/gson/*/*/gson-[0-9]*.jar"))
        json = sorted(cache.glob("org.json/json/*/*/json-[0-9]*.jar"))
        if gson and json:
            deps = os.pathsep.join(map(str, (gson[-1], json[-1])))
    if not javac or not java or not deps:
        pytest.skip("JDK, Gson and org.json required (CLOUD_SETTINGS_TEST_CLASSPATH)")
    stubs = {}

    def stub(name, source):
        package, _, cls = name.rpartition(".")
        path = tmp_path / (name.replace(".", "/") + ".java")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(f"package {package};\n{source}", encoding="utf-8")
        stubs[name] = path

    stub("android.annotation.SuppressLint", "public @interface SuppressLint { String[] value(); }")
    stub("android.content.SharedPreferences", """
        public interface SharedPreferences {
            java.util.Map<String,?> getAll();
            Editor edit();
            interface Editor {
                Editor putBoolean(String key, boolean value); Editor putInt(String key, int value);
                Editor putLong(String key, long value); Editor putFloat(String key, float value);
                Editor putString(String key, String value); Editor putStringSet(String key, java.util.Set<String> value);
                Editor remove(String key); boolean commit();
            }
        }
    """)
    stub("android.content.Context", """
        public abstract class Context {
            public static final int MODE_PRIVATE = 0;
            public abstract SharedPreferences getSharedPreferences(String name, int mode);
        }
    """)
    stub("android.app.Activity", "public abstract class Activity extends android.content.Context {}")
    stub("android.content.Intent", "public class Intent { public Intent(Context c, Class<?> activity) {} }")
    stub("android.widget.LinearLayout", """
        public class LinearLayout {
            public static final int VERTICAL = 1;
            public LinearLayout(android.content.Context c) {} public void setOrientation(int i) {}
            public void addView(Object v, Object layout) {}
        }
    """)
    stub("org.telegram.messenger.ApplicationLoader", """
        public class ApplicationLoader { public static android.content.Context applicationContext; }
    """)
    stub("org.telegram.messenger.AndroidUtilities", """
        public class AndroidUtilities {
            public static int dp(float i) { return 0; } public static java.io.File getCacheDir() { return null; }
        }
    """)
    stub("org.telegram.messenger.LocaleController", """
        public class LocaleController { public static boolean isRTL; public static String getString(int n) { return ""; } }
    """)
    stub("org.telegram.messenger.PushListenerController", """
        public class PushListenerController {
            public static int reconciliations; public static void reconcilePushRegistration() { reconciliations++; }
        }
    """)
    stub("org.telegram.messenger.R", """
        public class R {
            public static class string {
                public static int ImportSettingsAlert, Import, NagramX, RestartAppToTakeEffect, OK, BackupSettings,
                    ExportSettingsIncludeApiKeys, ExportTheme, Cancel, CloudConfigNoSupportedSettings;
            }
            public static class drawable { public static int msg_photo_settings_solar; }
        }
    """)
    stub("org.telegram.ui.ActionBar.AlertDialog", """
        public class AlertDialog {
            public AlertDialog(android.content.Context c, int i) {} public void show() {}
            public void setTitle(String s) {} public void setMessage(String s) {}
            public void setPositiveButton(String s, java.util.function.BiConsumer<Object, Integer> f) {}
            public static class Builder extends AlertDialog {
                public Builder(android.content.Context c) { super(c, 0); }
                public void setView(Object v) {} public void setNegativeButton(String s, Object f) {}
            }
        }
    """)
    stub("org.telegram.ui.ActionBar.Theme", """
        public class Theme { public static class ResourcesProvider {} public static Object getSelectorDrawable(boolean b) { return null; } }
    """)
    stub("org.telegram.ui.Cells.CheckBoxCell", """
        public class CheckBoxCell {
            public static final int TYPE_CHECK_BOX_DEFAULT = 0;
            public CheckBoxCell(android.content.Context c, int i, org.telegram.ui.ActionBar.Theme.ResourcesProvider p) {}
            public void setBackground(Object b) {} public void setText(String a, String b, boolean c, boolean d) {}
            public void setPadding(int a, int b, int c, int d) {} public void setChecked(boolean a, boolean b) {}
            public boolean isChecked() { return false; } public void setOnClickListener(java.util.function.Consumer<Object> f) {}
        }
    """)
    stub("org.telegram.ui.Components.LayoutHelper", """
        public class LayoutHelper { public static int MATCH_PARENT; public static Object createLinear(int a, int b) { return null; } }
    """)
    stub("org.telegram.ui.LaunchActivity", "public class LaunchActivity {}")
    stub("kotlin.text.StringsKt", """
        public class StringsKt {
            public static String substringBeforeLast(String s, String sep, String fallback) {
                int i = s.lastIndexOf(sep); return i < 0 ? fallback : s.substring(0, i);
            }
        }
    """)
    for cls in ("app.exteraless.OpenExteraConfig", "app.exteraless.chats.ChatsConfig",
                "app.exteraless.icons.IconPacksConfig", "app.exteraless.glyph.GlyphConfig",
                "app.exteraless.pillstack.PillStackConfig", "app.exteraless.utils.UtilsConfig",
                "app.exteraless.appearance.AppearanceConfig", "app.exteraless.general.GeneralConfig"):
        stub(cls, f"public class {cls.split('.')[-1]} {{ public static java.util.Map<String,Integer> getConfigTypes() {{ return java.util.Map.of(); }} }}")
    stub("tw.nekomimi.nekogram.NekoConfig", """
        public class NekoConfig {
            public static java.util.Map<String,Integer> getConfigTypes() {
                return java.util.Map.of("DisableVibration", 1, "NewLoginDesign", 1, "TranscribeProviderGeminiApiKey", 8,
                    "TranscribeProviderOpenAiApiKey", 8, "ghostMode", 1);
            }
        }
    """)
    stub("xyz.nextalone.nagram.NaConfig", """
        public class NaConfig {
            public static final NaConfig INSTANCE = new NaConfig();
            public java.util.Map<String,Integer> getConfigTypes() { return java.util.Map.of(); }
            public record Key(String key) { public String getKey() { return key; } }
            public Key getPushServiceType() { return new Key("push"); }
            public Key getPushServiceTypeUnifiedSimple() { return new Key("pushSimple"); }
            public Key getPushServiceTypeUnifiedWebPushPrivateKey() { return new Key("pushPrivate"); }
            public Key getPushServiceTypeUnifiedWebPushPublicKey() { return new Key("pushPublic"); }
            public Key getPushServiceTypeUnifiedWebPushAuthSecret() { return new Key("pushSecret"); }
        }
    """)
    for cls, fields in {
        "tw.nekomimi.nekogram.config.ConfigItem": "public static final int configTypeBool=1, configTypeBoolLinkInt=2, configTypeInt=3, configTypeLong=4, configTypeFloat=5;",
        "tw.nekomimi.nekogram.DialogConfig": 'public static final String customForumTabPrefix="customForumTabs_";',
        "com.radolyn.ayugram.utils.AyuGhostPreferences":
            'public static final String ghostReadExclusionPrefix="ghostModeReadExclusion_",ghostTypingExclusionPrefix="ghostModeTypingExclusion_";',
        "com.radolyn.ayugram.messages.AyuSavePreferences": 'public static final String saveExclusionPrefix="saveDeletedExclusion_";',
        "tw.nekomimi.nekogram.helpers.LocalNameHelper":
            'public static final String chatNameOverridePrefix="chatNameOverride_", userNameOverridePrefix="userNameOverride_";',
        "xyz.nextalone.nagram.helper.BookmarksHelper": 'public static final String KEY_PREFIX="nax_bookmarks_";',
        "xyz.nextalone.nagram.helper.LocalPeerColorHelper": 'public static final String KEY_PREFIX="useLocalQuoteColorData_";',
        "xyz.nextalone.nagram.helper.LocalPremiumStatusHelper": 'public static final String KEY_PREFIX="useLocalEmojiStatusData_";',
        "app.exteraless.appearance.InterfaceFonts": "public static final int CUSTOM=5, LAST_CUSTOM=7, LAST_FAMILY=18, REGULAR=0, BOLD=2;",
        "app.exteraless.utils.FaveStickersBackup":
            'public static final String KEY="fave"; public static int restores; public static org.json.JSONObject export() { return new org.json.JSONObject(); } public static int restore(com.google.gson.JsonElement e, java.util.function.Consumer<Boolean> done) { restores++; return 0; }',
    }.items():
        stub(cls, f"public class {cls.split('.')[-1]} {{ {fields} }}")
    stub("tw.nekomimi.nekogram.utils.AlertUtil", """
        public class AlertUtil {
            public static void showConfirm(android.content.Context c, String a, int b, String d, boolean e, Runnable f) {}
            public static void showSimpleAlert(android.content.Context c, Exception e) {}
        }
    """)
    stub("tw.nekomimi.nekogram.utils.FileUtil", """
        public class FileUtil {
            public static String readUtf8String(java.io.File f) { return ""; }
            public static void writeUtf8String(String s, java.io.File f) {}
        }
    """)
    stub("tw.nekomimi.nekogram.utils.GsonUtil", """
        public class GsonUtil {
            public static com.google.gson.JsonObject toJsonObject(String s) {
                return com.google.gson.JsonParser.parseString(s).getAsJsonObject();
            }
        }
    """)
    stub("tw.nekomimi.nekogram.utils.ShareUtil", """
        public class ShareUtil { public static void shareFile(android.content.Context c, java.io.File f) {} }
    """)
    stub("tw.nekomimi.nekogram.helpers.AppRestartHelper", """
        public class AppRestartHelper {
            public static void triggerRebirth(android.content.Context c, android.content.Intent i) {}
        }
    """)
    # Compile the exact production settings paths, without unrelated Android
    # picker, restart, or URI/worker UI methods in the same source class.
    helper = (HELPERS / "SettingsBackupHelper.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(helper, signature) for signature in (
        "public static String backupSettingsJson(boolean isCloud, int indentSpaces)",
        "public static String backupSettingsJson(boolean isCloud, int indentSpaces, boolean includeApiKeys)",
        "private static SharedPreferences preferences(",
        "private static boolean validCloudValue(",
        "private static boolean validCloudFont(",
        "public static void importCloudSettings(String json, boolean includeApiKeys)",
        "static JsonObject parseCloudSettings(",
        "public static void importCloudSettings(JsonObject configJson)",
        "static final class CloudNoSupportedSettingsException",
        "public static final class CloudRestoreException",
        "static synchronized void applyCloudSettings(",
        "private static void putPreference(",
        "private static boolean portableFont(",
        "static final class CloudBackupSnapshot",
        "static CloudBackupSnapshot captureCloudBackup(",
        "static String serializeCloudBackup(CloudBackupSnapshot snapshot)",
        "private static String serializeCloudBackup(CloudBackupSnapshot snapshot, int indentSpaces)",
        "private static Map<String, Object> captureSection(",
        "private static Map<String, Map<String, Object>> capturePortableAppearance(",
        "private static void exportPortableAppearance(",
        "private static void writeSnapshotSection(",
        "private static boolean isPortableFontEntry(",
        "private static boolean isCompatibleRestoredValue(",
        "private static void spToJSON(String sp, JSONObject object, Function<String, Boolean> filter)",
        "private static void spToJSON(String sp, JSONObject object, Function<String, Boolean> filter, boolean includeApiKeys)",
        "private static boolean allowsExportEntry(",
        "private static String encodedBackupKey(",
        "public static void importSettings(JsonObject configJson)",
        "private static int importPreferenceSections(",
        "private static boolean isCompatibleConfigValue(",
        "private static boolean isDeviceSpecificPushKey(",
    ))
    methods += "\n" + re.search(r"(?m)^    private record CloudChange\([^\n]+\) \{\}$", helper).group(0)
    imports = """import static org.telegram.messenger.LocaleController.getString;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import com.google.gson.*;
import com.google.gson.stream.*;
import com.radolyn.ayugram.messages.AyuSavePreferences;
import com.radolyn.ayugram.utils.AyuGhostPreferences;
import java.io.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import kotlin.text.StringsKt;
import org.json.*;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.PushListenerController;
import org.telegram.messenger.R;
import tw.nekomimi.nekogram.DialogConfig;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import xyz.nextalone.nagram.NaConfig;
import xyz.nextalone.nagram.helper.*;
"""
    stub("tw.nekomimi.nekogram.helpers.SettingsBackupHelper",
         imports + "public final class SettingsBackupHelper {\n" + methods + "\n}\n")
    harness = Path(__file__).with_name("CloudSettingsRestoreHarness.java")
    subprocess.run([javac, "-cp", deps, "-d", str(tmp_path), *map(str, stubs.values()),
                    str(HELPERS / "SettingsBackupPolicy.java"), str(ROOT / "TMessagesProj/src/main/java/app/exteraless/features/AvatarShapeIds.java"), str(ROOT / "TMessagesProj/src/main/java/app/exteraless/settingslist/AvatarFrameValues.java"), str(ROOT / "TMessagesProj/src/main/java/app/exteraless/settingslist/AvatarPhotoCropValues.java"), str(harness)], check=True)
    subprocess.run([java, "-cp", os.pathsep.join((str(tmp_path), deps)),
                    "tw.nekomimi.nekogram.helpers.CloudSettingsRestoreHarness"], check=True)
