"""Exercise the complete ETG key table, codec and parser with actual project Gson."""
import os
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from kotlin_harness import cached_jar

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
BACKUP = JAVA / "app/exteraless/backup"
FIXTURE = Path(__file__).parent / "settings/EtgBackupCompatibilityFixture.java"


def _stub_sources(target, production):
    """Only replace Android and concrete config storage; compile the entire real mapping table."""
    sources = []
    def add(qualified, body):
        package, _, name = qualified.rpartition(".")
        path = target / "stubs" / Path(*package.split(".")) / f"{name}.java"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(f"package {package};\n{body}\n", encoding="utf-8")
        sources.append(path)

    add("android.text.TextUtils", """public final class TextUtils {
    public static boolean isEmpty(CharSequence value) { return value == null || value.length() == 0; }
}""")
    add("android.net.Uri", """import java.io.File;
public final class Uri { public final File file; public Uri(File file) { this.file = file; } }""")
    add("android.content.ContentResolver", """import android.net.Uri;
import java.io.*;
public final class ContentResolver {
    public InputStream openInputStream(Uri uri) throws FileNotFoundException { return new FileInputStream(uri.file); }
}""")
    add("android.content.Context", """import java.util.*;
public class Context {
    public static final int MODE_PRIVATE = 0;
    private final Map<String, SharedPreferences> prefs = new HashMap<>();
    public SharedPreferences getSharedPreferences(String name, int mode) { tw.nekomimi.nekogram.config.ConfigItem.assertOwner(); return prefs.computeIfAbsent(name, unused -> new SharedPreferences()); }
}""")
    add("android.app.Activity", "public class Activity extends android.content.Context {}")
    add("android.content.SharedPreferences", """import java.util.*;
public final class SharedPreferences {
    final Map<String,Object> values = new HashMap<>();
    public int getInt(String key, int fallback) { tw.nekomimi.nekogram.config.ConfigItem.assertOwner(); return (Integer)values.getOrDefault(key, fallback); }
    public boolean getBoolean(String key, boolean fallback) { tw.nekomimi.nekogram.config.ConfigItem.assertOwner(); return (Boolean)values.getOrDefault(key, fallback); }
    public Editor edit() { tw.nekomimi.nekogram.config.ConfigItem.assertOwner(); return new Editor(this); }
    public static final class Editor {
        final SharedPreferences owner; final Map<String,Object> pending = new HashMap<>();
        Editor(SharedPreferences owner) { this.owner = owner; }
        public Editor putInt(String key, int value) { pending.put(key, value); return this; }
        public Editor putBoolean(String key, boolean value) { pending.put(key, value); return this; }
        public void apply() { owner.values.putAll(pending); }
    }
}""")
    add("org.telegram.messenger.ApplicationLoader", "public final class ApplicationLoader { public static final android.content.Context applicationContext = new android.content.Context(); }")
    add("org.telegram.messenger.FileLog", "public final class FileLog { public static void e(Object... ignored) {} }")
    add("org.telegram.messenger.Utilities", "public final class Utilities { public static String generateRandomString(int count) { return \"TEST\"; } }")
    add("org.telegram.messenger.SharedConfig", """public final class SharedConfig {
    public static int mediaColumnsCount = 3, bubbleRadius = 10, fontSize = 16, swipe;
    public static boolean fontSizeIsDefault = true;
    public static void updateChatListSwipeSetting(int value) { swipe = value; }
    public static void setMediaColumnsCount(int value) { mediaColumnsCount = value; }
}""")
    add("tw.nekomimi.nekogram.config.ConfigItem", """import java.util.*;
public final class ConfigItem {
    private final String name;
    private Object value;
    private int writes;
    public static String failKey;
    private static Thread owner;
    private static final List<ConfigItem> all = new ArrayList<>();
    public static void markOwner() { owner = Thread.currentThread(); }
    public static void assertOwner() { if (owner != null && Thread.currentThread() != owner) throw new AssertionError("config access on background preview worker"); }
    public ConfigItem(String name) { assertOwner(); this.name = name; all.add(this); }
    public boolean Bool() { assertOwner(); return value instanceof Boolean && (Boolean)value; }
    public int Int() { assertOwner(); return value instanceof Number ? ((Number)value).intValue() : 0; }
    public float Float() { assertOwner(); return value instanceof Number ? ((Number)value).floatValue() : 0; }
    public String String() { assertOwner(); return value instanceof String ? (String)value : ""; }
    private void save(Object data) { assertOwner(); if (name.equals(failKey)) throw new IllegalStateException("synthetic storage failure"); value = data; writes++; }
    public void setConfigBool(boolean data) { save(data); }
    public void setConfigInt(int data) { save(data); }
    public void setConfigFloat(float data) { save(data); }
    public void setConfigString(String data) { save(data); }
    public int getWrites() { return writes; }
    public static void resetWrites() { for (ConfigItem item : all) item.writes = 0; }
    public static int totalWrites() { int count = 0; for (ConfigItem item : all) count += item.writes; return count; }
}""")
    # Generate only the ConfigItem field declarations referenced by the real
    # mapping table. No table keys, ranges, remaps or appliers are copied to
    # the fixture; the production entries()/isExpected()/applyBackup() execute.
    configs = ("app.exteraless.OpenExteraConfig", "app.exteraless.appearance.AppearanceConfig",
               "app.exteraless.chats.ChatsConfig", "app.exteraless.general.GeneralConfig",
               "app.exteraless.icons.IconPacksConfig", "app.exteraless.pillstack.PillStackConfig",
               "app.exteraless.utils.UtilsConfig", "tw.nekomimi.nekogram.NekoConfig")
    specials = {
        "ChatsConfig": """    public static final int BOTTOM_BUTTON_HIDE = 0;
    private static int stickerTimeMode;
    public static int stickerTimeMode() { return stickerTimeMode; }
    public static void setStickerTimeMode(int value) { stickerTimeMode = value; }""",
        "NekoConfig": "    public static final int DIALOG_FILTER_EXCLUDE_NONE = 0, DIALOG_FILTER_EXCLUDE_ALL = 2;",
        "AppearanceConfig": """    public static void ensureLoaded() { ConfigItem.assertOwner(); }
    public static int feedSource() { ensureLoaded(); return feedSource.Int(); }""",
    }
    for qualified in configs:
        name = qualified.rsplit(".", 1)[-1]
        fields = set(re.findall(rf"\b{name}\.([A-Za-z_]\w*)", production))
        methods = set(re.findall(rf"\b{name}\.([A-Za-z_]\w*)\s*\(", production))
        fields -= methods | {"init", "DIALOG_FILTER_EXCLUDE_NONE", "DIALOG_FILTER_EXCLUDE_ALL", "BOTTOM_BUTTON_HIDE"}
        if name == "AppearanceConfig":
            # The actual MainMenuLayout uses this persisted string; the ETG
            # mapping accesses it indirectly through the real drawer class.
            # Kotlin exposes feedSource as both a Java field and a getter.
            fields.update(("mainMenuLayout", "feedSource"))
        declarations = "\n".join(f'    public static final ConfigItem {f} = new ConfigItem("{name}.{f}");' for f in sorted(fields))
        add(qualified, "import tw.nekomimi.nekogram.config.ConfigItem;\n" + f"public final class {name} {{\n" +
            "    public static void init() { ConfigItem.assertOwner(); }\n" + declarations + "\n" + specials.get(name, "") + "\n}")
    getters = sorted(set(re.findall(r"\bNaConfig\.INSTANCE\.(get\w+)\(\)", production)))
    declarations = "\n".join(f'    private final ConfigItem field_{name} = new ConfigItem("NaConfig.{name}");\n'
                             f"    public ConfigItem {name}() {{ return field_{name}; }}" for name in getters)
    add("xyz.nextalone.nagram.NaConfig", "import tw.nekomimi.nekogram.config.ConfigItem;\n"
        "public final class NaConfig { public static final NaConfig INSTANCE = new NaConfig();\n" + declarations + "\n}")
    # Match the real MainTabsLayout getter, backed by the same synthetic
    # NaConfig field used by the ETG bottomNavigationBarMode entry.
    add("org.telegram.ui.MainTabsLayout", """public final class MainTabsLayout {
    public static boolean isBottomNavigationHidden() {
        return xyz.nextalone.nagram.NaConfig.INSTANCE.getHideBottomNavigationBar().Bool();
    }
}""")
    # Exercise the actual drawer registry, parser, persistence and normalization
    # instead of a permissive fake that kept nonexistent IDs and overlaps.
    sources.extend([JAVA / "app/exteraless/drawer/MainMenuItem.java",
                    JAVA / "app/exteraless/drawer/MainMenuLayout.java"])
    constants = sorted(set(re.findall(r"\bPluginsConstants\.([A-Z_]\w*)", production)))
    add("app.exteraless.plugins.PluginsConstants", "public final class PluginsConstants {\n" + "\n".join(
        f'    public static final String {name} = "{name}";' for name in constants) + "\n}")
    return sources


@pytest.fixture(scope="module")
def etg_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
    gson = cached_jar(cache, "com.google.code.gson", "gson", "2.14.0")
    if not gson and os.environ.get("SETTINGS_TEST_GSON_JAR"):
        candidate = Path(os.environ["SETTINGS_TEST_GSON_JAR"])
        if candidate.name == "gson-2.14.0.jar" and candidate.is_file():
            gson = candidate
    if not gson:
        pytest.skip("Project Gson 2.14.0 required in Gradle cache or SETTINGS_TEST_GSON_JAR")
    output = tmp_path_factory.mktemp("etg-backup-compatibility")
    production = (BACKUP / "EtgBackup.java").read_text(encoding="utf-8")
    sources = [BACKUP / "EtgBackup.java", BACKUP / "InvisibleEncryptor.java",
               JAVA / "app/exteraless/drawer/MainMenuReorder.java", FIXTURE]
    reader = BACKUP / "EtgBackupReader.java"
    if reader.exists():
        sources.append(reader)
    sources.extend(_stub_sources(output, production))
    subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(gson), "-d", str(output), *map(str, sources)], check=True)
    return java, os.pathsep.join(map(str, (output, gson)))


@pytest.mark.parametrize("scenario", ["legacy-format", "file-uri-format", "known-apply", "feed-source", "prepared-parity", "remap-import-policy", "remap-export-canonical",
                    "menu-import-parity", "menu-navigation-parity", "menu-failure-parity", "menu-reorder-roundtrip"])
def test_etg_backup_compatibility(etg_jvm, tmp_path, scenario):
    java, classpath = etg_jvm
    subprocess.run([java, "-ea", "-Xmx512m", "-cp", classpath,
                    "app.exteraless.backup.EtgBackupCompatibilityFixture", scenario, str(tmp_path)], check=True, timeout=30)
