"""Fresh appearance seeding touches only six absent UI preferences on a clean install."""
from pathlib import Path
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


def test_clean_install_defaults(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    stubs = {
        "android/app/Application.java": """
package android.app;
public class Application {
    public static String process = "test.materialless";
    public static String getProcessName() { return process; }
}
""",
        "android/os/Build.java": """
package android.os;
public class Build { public static class VERSION { public static int SDK_INT = 35; } }
""",
        "android/os/UserManager.java": """
package android.os;
public class UserManager {
    public boolean unlocked = true;
    public boolean isUserUnlocked() { return unlocked; }
}
""",
        "android/content/pm/ApplicationInfo.java": """
package android.content.pm;
public class ApplicationInfo { public String dataDir; }
""",
        "android/content/pm/PackageInfo.java": """
package android.content.pm;
public class PackageInfo { public long firstInstallTime = 100, lastUpdateTime = 100; }
""",
        "android/content/pm/PackageManager.java": """
package android.content.pm;
public class PackageManager {
    public final PackageInfo info = new PackageInfo();
    public PackageInfo getPackageInfo(String packageName, int flags) { return info; }
}
""",
        "android/content/SharedPreferences.java": """
package android.content;
import java.util.Map;
public interface SharedPreferences {
    Map<String,?> getAll();
    boolean contains(String key);
    Editor edit();
    interface Editor {
        Editor putBoolean(String key, boolean value);
        Editor putInt(String key, int value);
        boolean commit();
    }
}
""",
        "android/content/Context.java": """
package android.content;
import android.content.pm.*;
import java.io.File;
public abstract class Context {
    public static final int MODE_PRIVATE = 0;
    public abstract String getPackageName();
    public abstract PackageManager getPackageManager();
    public abstract ApplicationInfo getApplicationInfo();
    public abstract File getNoBackupFilesDir();
    public abstract <T> T getSystemService(Class<T> type);
    public abstract boolean isDeviceProtectedStorage();
    public abstract SharedPreferences getSharedPreferences(String name, int mode);
}
""",
        "android/util/Log.java": """
package android.util;
public class Log {
    public static int w(String tag, String message) { return 0; }
    public static int w(String tag, String message, Throwable error) { return 0; }
}
""",
        "android/util/AtomicFile.java": """
package android.util;
import java.io.*;
import java.nio.file.*;
public class AtomicFile {
    private final File base, pending;
    public static int writes, failAt;
    public AtomicFile(File base) {
        this.base = base;
        pending = new File(base.getPath() + ".new");
    }
    public FileInputStream openRead() throws IOException { return new FileInputStream(base); }
    public FileOutputStream startWrite() throws IOException {
        if (++writes == failAt) throw new IOException("injected marker failure");
        return new FileOutputStream(pending);
    }
    public void finishWrite(FileOutputStream out) {
        try {
            out.close();
            Files.move(pending.toPath(), base.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { throw new RuntimeException(e); }
    }
    public void failWrite(FileOutputStream out) {
        try { out.close(); Files.deleteIfExists(pending.toPath()); } catch (IOException ignored) {}
    }
}
""",
        "app/exteraless/onboarding/FreshDefaultsHarness.java": """
package app.exteraless.onboarding;
import android.app.Application;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.util.AtomicFile;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class FreshDefaultsHarness {
    private static final String FEATURES = "materialless_features", MSL = "msl_settings_list", HAT = "materialless_hat";
    private static final String MARKER = "materialless_appearance_defaults_v1";
    private static final Map<String, Map<String,Object>> EXPECTED = Map.of(
        FEATURES, Map.of("expressive_settings", true, "input_plate", true, "profile_dropdown_motion", false, "splash_speed", 0),
        MSL, Map.of("enabled", false), HAT, Map.of("enabled", false));
    static int commits, failAt;
    static class TestContext extends Context {
        final File data;
        final ApplicationInfo applicationInfo = new ApplicationInfo();
        final PackageManager manager = new PackageManager();
        final UserManager userManager = new UserManager();
        final Map<String, Prefs> opened = new HashMap<>();
        boolean protectedStorage;
        TestContext(File data) {
            this.data = data;
            applicationInfo.dataDir = data.getAbsolutePath();
        }
        public String getPackageName() { return "test.materialless"; }
        public PackageManager getPackageManager() { return manager; }
        public ApplicationInfo getApplicationInfo() { return applicationInfo; }
        public File getNoBackupFilesDir() {
            File dir = new File(data, "no_backup");
            dir.mkdirs();
            return dir;
        }
        public <T> T getSystemService(Class<T> type) { return type.cast(userManager); }
        public boolean isDeviceProtectedStorage() { return protectedStorage; }
        public Prefs getSharedPreferences(String name, int mode) {
            return opened.computeIfAbsent(name, n -> new Prefs(new File(data, "shared_prefs/" + n + ".xml")));
        }
        String marker() throws IOException {
            File file = new File(getNoBackupFilesDir(), MARKER);
            return file.exists() ? Files.readString(file.toPath()) : "";
        }
    }
    static class Prefs implements SharedPreferences {
        final File file;
        final Map<String,Object> values = new HashMap<>();
        @SuppressWarnings("unchecked")
        Prefs(File file) {
            this.file = file;
            if (file.exists()) {
                try (ObjectInputStream in = new ObjectInputStream(new FileInputStream(file))) {
                    values.putAll((Map<String,Object>) in.readObject());
                } catch (Exception e) { throw new IllegalStateException(e); }
            }
        }
        public Map<String,?> getAll() { return new HashMap<>(values); }
        public boolean contains(String key) { return values.containsKey(key); }
        public Editor edit() {
            return new Editor() {
                final Map<String,Object> changed = new HashMap<>();
                public Editor putBoolean(String key, boolean value) { changed.put(key, value); return this; }
                public Editor putInt(String key, int value) { changed.put(key, value); return this; }
                public boolean commit() {
                    values.putAll(changed); // Android updates memory even when commit returns false.
                    if (++commits == failAt) return false;
                    file.getParentFile().mkdirs();
                    try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(file))) {
                        out.writeObject(values);
                    } catch (IOException e) { throw new IllegalStateException(e); }
                    return true;
                }
            };
        }
    }
    static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); }
    static void restart() throws Exception {
        var field = FreshAppearanceDefaults.class.getDeclaredField("attempted");
        field.setAccessible(true);
        field.setBoolean(null, false);
        Application.process = "test.materialless";
        commits = failAt = AtomicFile.writes = AtomicFile.failAt = 0;
    }
    static TestContext clean() throws Exception {
        restart();
        File dir = Files.createTempDirectory("fresh-defaults").toFile();
        for (String folder : new String[]{"shared_prefs", "files", "databases", "no_backup", "cache", "code_cache"}) {
            new File(dir, folder).mkdirs();
        }
        return new TestContext(dir);
    }
    static void noWrites(TestContext ctx, String message) throws Exception {
        FreshAppearanceDefaults.initialize(ctx);
        check(commits == 0 && ctx.marker().isEmpty(), message);
    }
    static void allExpected(TestContext ctx) {
        EXPECTED.forEach((section, values) -> check(values.equals(ctx.getSharedPreferences(section, 0).getAll()), "incorrect defaults: " + section));
        String[] files = new File(ctx.data, "shared_prefs").list();
        check(files != null && files.length == 3, "unexpected preferences file");
    }
    static void touch(TestContext ctx, String relative) throws IOException {
        File f = new File(ctx.data, relative); f.getParentFile().mkdirs(); Files.writeString(f.toPath(), "old");
    }
    public static void main(String[] args) throws Exception {
        TestContext ctx = clean();
        // OS-created/cache directories don't indicate an existing user.
        touch(ctx, "cache/temp");
        FreshAppearanceDefaults.initialize(ctx);
        allExpected(ctx);
        check("done:100".equals(ctx.marker()) && commits == 3, "clean install did not save exactly three sections");
        // Wizard completion/skip is independent; explicit baseline already exists at attach time.
        ctx.getSharedPreferences(FEATURES, 0).edit().putBoolean("expressive_settings", false).commit();
        File data = ctx.data;
        restart(); ctx = new TestContext(data);
        FreshAppearanceDefaults.initialize(ctx);
        check(Boolean.FALSE.equals(ctx.getSharedPreferences(FEATURES, 0).getAll().get("expressive_settings")) && commits == 0,
            "completed install reset a user choice");

        ctx = clean(); ctx.manager.info.lastUpdateTime = 200;
        noWrites(ctx, "updated install seeded");
        ctx = clean(); ctx.manager.info.firstInstallTime = 0; ctx.manager.info.lastUpdateTime = 0;
        noWrites(ctx, "unknown package metadata seeded");
        for (String path : new String[]{"shared_prefs/materialless_features.xml", "shared_prefs/nkmrcfg.xml",
                "shared_prefs/userconfing.xml", "shared_prefs/userconfig4.xml", "shared_prefs/logininfo2.xml",
                "shared_prefs/materialless_onboarding.xml", "files/restored-font.ttf", "databases/cache.db", "no_backup/old-state"}) {
            ctx = clean(); touch(ctx, path);
            noWrites(ctx, "restored/existing state seeded: " + path);
        }
        ctx = clean(); Application.process = "test.materialless:nagramx";
        noWrites(ctx, "restart helper seeded");
        ctx = clean(); Application.process = "test.materialless:widgets";
        noWrites(ctx, "isolated widget process seeded");
        ctx = clean(); ctx.userManager.unlocked = false;
        noWrites(ctx, "locked user seeded");
        ctx = clean(); ctx.protectedStorage = true;
        noWrites(ctx, "device-protected storage seeded");

        ctx = clean();
        AtomicFile.failAt = 1;
        noWrites(ctx, "preferences written before durable marker");

        ctx = clean();
        failAt = 2;  // A later section fails on disk but the memory map has been changed.
        FreshAppearanceDefaults.initialize(ctx);
        check("pending:100".equals(ctx.marker()) && commits == 2, "partial write falsely declared complete");
        // Discard the failed in-memory preference write and resume in a new main process.
        data = ctx.data;
        restart(); ctx = new TestContext(data);
        FreshAppearanceDefaults.initialize(ctx);
        allExpected(ctx);
        check("done:100".equals(ctx.marker()), "safe partial-write recovery failed");

        ctx = clean(); failAt = 1;
        FreshAppearanceDefaults.initialize(ctx);
        check("pending:100".equals(ctx.marker()), "failed first commit was marked done");
        data = ctx.data;
        restart(); ctx = new TestContext(data);
        ctx.getSharedPreferences(FEATURES, 0).edit().putBoolean("profile_dropdown_motion", true).commit();
        FreshAppearanceDefaults.initialize(ctx);
        check(Boolean.TRUE.equals(ctx.getSharedPreferences(FEATURES, 0).getAll().get("profile_dropdown_motion")),
            "partial retry overwrote existing typed user choice");
        check("done:100".equals(ctx.marker()), "partial retry did not complete remaining defaults");

        for (String path : new String[]{"shared_prefs/materialless_onboarding.xml", "shared_prefs/logininfo2.xml",
                "shared_prefs/userconfig4.xml", "files/restored-state", "databases/user-state"}) {
            ctx = clean(); failAt = 1;
            FreshAppearanceDefaults.initialize(ctx);
            data = ctx.data; restart(); ctx = new TestContext(data); touch(ctx, path);
            FreshAppearanceDefaults.initialize(ctx);
            check(commits == 0 && "pending:100".equals(ctx.marker()), "retry modified progressed/activated state: " + path);
        }

        ctx = clean(); AtomicFile.failAt = 2;
        FreshAppearanceDefaults.initialize(ctx);
        allExpected(ctx); check("pending:100".equals(ctx.marker()), "unconfirmed completion marker accepted");
        data = ctx.data; restart(); ctx = new TestContext(data);
        FreshAppearanceDefaults.initialize(ctx);
        check(commits == 0 && "done:100".equals(ctx.marker()), "retry rewrote already-saved settings");
        ctx = clean();
        Files.writeString(new File(ctx.getNoBackupFilesDir(), MARKER).toPath(), "pending:99");
        FreshAppearanceDefaults.initialize(ctx);
        check(commits == 0, "marker from another installation was reused");
    }
}
""",
    }
    files = []
    for name, contents in stubs.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(contents, encoding="utf-8")
        files.append(str(path))
    source = JAVA / "app/exteraless/onboarding/FreshAppearanceDefaults.java"
    subprocess.run([javac, "-d", str(tmp_path), *files, str(source)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "app.exteraless.onboarding.FreshDefaultsHarness"], check=True)


def test_seeding_precedes_app_initialization_and_does_not_depend_on_wizard():
    application = (JAVA / "org/telegram/messenger/ApplicationLoader.java").read_text(encoding="utf-8")
    attach = application[application.index("protected void attachBaseContext(Context base)"):application.index("public static ILocationServiceProvider")]
    assert attach.index("super.attachBaseContext(base)") < attach.index("FreshAppearanceDefaults.initialize(base)")
    assert attach.index("FreshAppearanceDefaults.initialize(base)") < attach.index("applicationContext = getApplicationContext()")
    source = (JAVA / "app/exteraless/onboarding/FreshAppearanceDefaults.java").read_text(encoding="utf-8")
    assert "UserConfig" not in source and "NekoConfig" not in source and "ConnectionsManager" not in source
    assert "login_pending" not in source  # existing login/onboarding files gate initialization; no auth writes
