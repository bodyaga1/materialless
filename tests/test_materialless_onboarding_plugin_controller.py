"""Use the real migration installation method with controllable filesystem and permission stubs."""
import re
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
CONTROLLER = ROOT / "TMessagesProj/src/main/java/app/exteraless/plugins/PluginsController.java"

HARNESS = r"""
import java.io.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

public class MigrationControllerTest {
    // PRODUCTION_CONSTANT
    static final Pattern PLUGIN_ID = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,31}$");
    static final String ENABLED_KEY = "plugin_enabled_";
    private final Map<String, String> knownPaths = new HashMap<>();
    private final Map<String, Plugin> plugins = new HashMap<>();
    private final Preferences preferences = new Preferences();
    private final Executor fileExecutor = Runnable::run;
    private final ReentrantLock lifecycleMutation = new ReentrantLock();
    private String replacingPluginId;

    static boolean recovering, changeStage, lateForeign;
    static boolean refuse, engineStarted = true, engineThrows, archiveSafe = true, failCopy, failPlacement, failCommit;
    static String parsedId = "hello";
    static boolean invalidMetadata, sawMetadata, sawIsolation, callbackCalled, okResult;
    static String errorResult;
    final File directory;

    MigrationControllerTest(File directory) { this.directory = directory; }

    interface InstallCallback { void onResult(boolean ok, String error, Plugin plugin); }
    static class Plugin {
        String id, path, loadError;
        boolean enabled = true;
    }
    static class PluginSinkGate {
        static boolean refuseFromPlugin(String method, boolean ignored) { return refuse; }
    }
    static class PluginConstants {
    }
    static class PluginsConstants {
        static final String PLUGIN_EXT = ".plugin";
        static final String PLUGIN_EXT_PY = ".py";
        static final String PLUGIN_EXT_EAF = ".eaf";
        static final String PLUGIN_EXT_ELYX = ".elyx";
        static final String KEY_PLUGIN_ENABLED_PREFIX = ENABLED_KEY;
    }

    static class PluginPermissions {
        static final Set<String> records = new HashSet<>();
        static boolean hasRecord(String id) { return records.contains(id); }
        static List<String> getStored(String id) {
            return !records.contains(id) ? null : PluginTrustLevel.isolated.contains(id)
                    ? Collections.emptyList() : Arrays.asList("network");
        }
        static void clear(String id) { records.remove(id); }
    }
    static class PluginTrustLevel {
        static final Set<String> isolated = new HashSet<>();
        static final int ISOLATED = 0;
        static int getLevel(String id) { return isolated.contains(id) ? ISOLATED : 1; }
        static void clear(String id) { isolated.remove(id); }
    }
    static class PythonPluginsEngine {
        static final PythonPluginsEngine single = new PythonPluginsEngine();
        static PythonPluginsEngine getInstance() { return single; }
        boolean isMigrationSafeArchive(String path) { return archiveSafe; }
    }
    static class FileLog { static void e(String message, Exception error) {} }
    static class PluginVersionRequirements {
        static String fingerprint(File f) throws Exception {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(java.nio.file.Files.readAllBytes(f.toPath())));
        }
        static boolean matchesReview(File f,String digest) throws Exception {return digest.equals(fingerprint(f));}
    }
    static class PluginReplacementState {
        static final Disk DISK=new Disk();
        static class Disk {
            boolean publishMigration(File staged,File dest) throws IOException {
                if(failPlacement)throw new IOException("placement failed");
                try {java.nio.file.Files.createLink(dest.toPath(),staged.toPath());return true;}
                catch(java.nio.file.FileAlreadyExistsException e){return false;}
            }
            void syncDirectory(File dir) throws IOException {}
        }
    }

    class Preferences {
        private final Map<String, Boolean> values = new HashMap<>();
        boolean contains(String key) { return values.containsKey(key); }
        boolean getBoolean(String key, boolean defaultValue) { return values.getOrDefault(key, defaultValue); }
        Editor edit() { return new Editor(); }
        class Editor {
            final Map<String, Boolean> puts = new HashMap<>();
            final Set<String> removals = new HashSet<>();
            Editor putBoolean(String key, boolean value) {
                removals.remove(key); puts.put(key, value); return this;
            }
            Editor remove(String key) { puts.remove(key); removals.add(key); return this; }
            boolean commit() {
                if (failCommit) return false;
                apply(); return true;
            }
            void apply() {
                for (String key : removals) values.remove(key);
                values.putAll(puts);
            }
        }
    }

    File getPluginsDir() { return directory; }
    Plugin getPlugin(String id) { return plugins.get(id); }
    boolean hasCanonicalFile(String id) {
        for (String extension : new String[]{".py", ".plugin", ".elyx", ".eaf"}) {
            if (new File(directory, id + extension).isFile()) return true;
        }
        return false;
    }
    boolean awaitEngineStarted() {
        if (engineThrows) throw new java.util.concurrent.RejectedExecutionException("synthetic startup scheduling rejection");
        return engineStarted;
    }
    boolean isReplacementRecoveryUnavailable(){return recovering;}
    void unlockLifecycleMutation(){lifecycleMutation.unlock();}
    static boolean hasCanonicalEntry(File dir,String id) throws IOException {
        var names=dir.list();if(names==null)throw new IOException("cannot list");
        for(String ext:new String[]{".py",".plugin",".elyx",".eaf"})if(Arrays.asList(names).contains(id+ext))return true;
        return false;
    }
    Plugin readPluginMetadata(File source, boolean cache) throws IOException {
        check(!cache&&source.getName().startsWith(".migration-"),"metadata must read only uncached staging bytes");
        if(changeStage)java.nio.file.Files.write(source.toPath(),new byte[]{99});
        return readPluginMetadata(source);
    }
    Plugin readPluginMetadata(File source) {
        sawMetadata = true;
        Plugin p = new Plugin();
        p.id = parsedId;
        if (invalidMetadata) p.loadError = "invalid metadata";
        return p;
    }
    void copyFile(File source, File staged) throws IOException {
        if (failCopy) throw new IOException("copy failed");
        java.nio.file.Files.copy(source.toPath(), staged.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
    void markUnconsented(String id) {
        if (!Boolean.FALSE.equals(preferences.values.get(ENABLED_KEY + id))) {
            throw new AssertionError("Persist the disabled flag before marking trust");
        }
        if (hasCanonicalFile(id)) {
            throw new AssertionError("Disabled flag and isolated trust must predate publish");
        }
        sawIsolation = true;
        PluginPermissions.records.add(id);
        PluginTrustLevel.isolated.add(id);
        if(lateForeign)try {
            java.nio.file.Files.write(new File(directory,id+".plugin").toPath(),new byte[]{55});
        }catch(IOException e){throw new RuntimeException(e);}
    }
    static void deliver(InstallCallback callback, boolean ok, String error, Plugin plugin) {
        if (callback != null) callback.onResult(ok, error, plugin);
    }

    // PRODUCTION_INSTALL

    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        File root = new File(args[1]);
        File dir = new File(root, "plugins");
        check(dir.mkdir(), "Create plugin directory");
        MigrationControllerTest host = new MigrationControllerTest(dir);
        String expectedId = null, extension = ".plugin";
        File existing = new File(dir, "hello.py");
        boolean expectSuccess = false;
        CountDownLatch releaseBusy = new CountDownLatch(1), locked = new CountDownLatch(1);
        Thread busyOwner=null;
        switch (args[0]) {
            case "success":
                expectSuccess = true;
                break;
            case "archive":
                extension = ".elyx";
                expectSuccess = true;
                break;
            case "unsafe-archive":
                extension = ".eaf";
                archiveSafe = false;
                break;
            case "caller-plugin":
                refuse = true;
                break;
            case "bad-extension":
                extension = ".zip";
                break;
            case "engine-fail":
                engineStarted = false;
                break;
            case "engine-throw":
                engineThrows = true;
                break;
            case "invalid":
                invalidMetadata = true;
                break;
            case "id-mismatch":
                expectedId = "other";
                break;
            case "bad-id":
                parsedId = "../bad";
                break;
            case "orphan-reservation":
            case "orphan-reservation-isolated":
                host.preferences.values.put(ENABLED_KEY + "hello", false);
                host.preferences.values.put("migration_pending_hello", true);
                if ("orphan-reservation-isolated".equals(args[0])) {
                    PluginTrustLevel.isolated.add("hello");
                    PluginPermissions.records.add("hello");
                }
                expectSuccess = true;
                break;
            case "duplicate":
                java.nio.file.Files.write(existing.toPath(), new byte[]{42});
                break;
            case "registered":
                Plugin installed = new Plugin();
                installed.id = "hello";
                host.plugins.put(installed.id, installed);
                break;
            case "prior-permission":
                PluginPermissions.records.add("hello");
                break;
            case "prior-setting":
                host.preferences.values.put(ENABLED_KEY + "hello", true);
                break;
            case "recovering":
                recovering=true;
                break;
            case "busy":
                busyOwner=new Thread(()->{host.lifecycleMutation.lock();try{locked.countDown();releaseBusy.await();}catch(InterruptedException e){throw new RuntimeException(e);}finally{host.lifecycleMutation.unlock();}});
                busyOwner.start();locked.await();
                break;
            case "changed-stage":
                changeStage=true;
                break;
            case "late-foreign":
                lateForeign=true;
                break;
            case "copy-fail":
                failCopy = true;
                break;
            case "commit-fail":
                failCommit = true;
                break;
            case "placement-fail":
                failPlacement = true;
                break;
            default:
                throw new AssertionError(args[0]);
        }
        File source = new File(root, "selected" + extension);
        byte[] sourceBytes = new byte[]{1, 2, 3};
        java.nio.file.Files.write(source.toPath(), sourceBytes);
        host.installPluginForMigration(source, expectedId, (ok, error, plugin) -> {
            check(!callbackCalled, "Deliver exactly one install callback");
            callbackCalled = true;
            okResult = ok;
            errorResult = error;
            if (ok) check(plugin != null && !plugin.enabled, "New plugin result must be disabled");
        });
        releaseBusy.countDown();if(busyOwner!=null)busyOwner.join();
        check(!host.lifecycleMutation.isLocked(),"Lifecycle lock leaked");
        check(callbackCalled && okResult == expectSuccess, "Unexpected migration result: " + errorResult);
        check(source.isFile(), "Never delete a selected source file");
        check(Arrays.equals(sourceBytes, java.nio.file.Files.readAllBytes(source.toPath())), "Source must not change");
        for (File file : dir.listFiles()) {
            check(!file.getName().startsWith(".migration-"), "Cleanup temporary install file");
        }
        if (expectSuccess) {
            check(sawMetadata && sawIsolation, "Validate metadata and isolate before publish");
            check(!host.preferences.values.containsKey("migration_pending_hello"), "Committed plugin has no pending reservation");
            check(Boolean.FALSE.equals(host.preferences.values.get(ENABLED_KEY + "hello")),
                    "Disabled flag must be persisted");
            check(PluginTrustLevel.isolated.contains("hello"), "Imported code must stay isolated");
            Plugin p = host.plugins.get("hello");
            check(p != null && !p.enabled && host.knownPaths.containsKey("hello"), "Register disabled plugin");
            check(Arrays.equals(sourceBytes, java.nio.file.Files.readAllBytes(new File(p.path).toPath())),
                    "Published bytes must match staged source");
            callbackCalled = false;
            host.installPluginForMigration(source, expectedId, (ok, error, plugin) -> {
                check(!ok && MIGRATION_ALREADY_PRESENT.equals(error), "Second import must not replace");
                callbackCalled = true;
            });
            check(callbackCalled && host.plugins.get("hello") == p, "Duplicate preserves prior plugin");
        } else {
            if ("unsafe-archive".equals(args[0]) || "caller-plugin".equals(args[0])
                    || "engine-fail".equals(args[0]) || "engine-throw".equals(args[0]) || "bad-extension".equals(args[0])) {
                check(!sawMetadata, "Blocked inputs must not reach metadata reader");
            }
            boolean engineUnavailable = "engine-fail".equals(args[0]) || "engine-throw".equals(args[0]);
            check(MIGRATION_ENGINE_UNAVAILABLE.equals(errorResult) == engineUnavailable,
                    "Only startup failure produces the migration engine-unavailable sentinel");
            if ("duplicate".equals(args[0])) {
                check(MIGRATION_ALREADY_PRESENT.equals(errorResult), "Existing disk plugin must be skipped");
                check(Arrays.equals(new byte[]{42}, java.nio.file.Files.readAllBytes(existing.toPath())),
                        "Installed plugin must not be overwritten");
            } else if ("late-foreign".equals(args[0])) {
                check(MIGRATION_ALREADY_PRESENT.equals(errorResult),"Late canonical entry must be skipped");
                check(Arrays.equals(new byte[]{55},java.nio.file.Files.readAllBytes(new File(dir,"hello.plugin").toPath())),"Late canonical entry unchanged");
                check(dir.listFiles().length==1&&!host.plugins.containsKey("hello"),"Only foreign source remains");
                check(Boolean.FALSE.equals(host.preferences.values.get(ENABLED_KEY+"hello")),"Late canonical entry remains conservatively disabled");
                return;
            } else {
                check(dir.listFiles().length == 0, "Failed migration must publish no files");
            }
            if ("prior-setting".equals(args[0])) {
                check(Boolean.TRUE.equals(host.preferences.values.get(ENABLED_KEY + "hello")),
                        "Existing setting must not be overwritten");
            } else {
                check(!host.preferences.values.containsKey(ENABLED_KEY + "hello"), "Failure must leave no new state");
            }
            if ("prior-permission".equals(args[0])) {
                check(PluginPermissions.records.contains("hello"), "Existing grants must be untouched");
            } else {
                check(!PluginPermissions.records.contains("hello"), "Failed migration must not retain grants");
            }
            check(!PluginTrustLevel.isolated.contains("hello"), "Failed migration must not retain new trust state");
        }
    }
}
"""


@pytest.fixture(scope="module")
def install_classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = CONTROLLER.read_text(encoding="utf-8")
    constant = "\n    ".join(re.search(
        rf'public static final String {name} = "[^"]+";', source).group()
        for name in ("MIGRATION_ALREADY_PRESENT", "MIGRATION_ENGINE_UNAVAILABLE"))
    method = java_block(source, "public void installPluginForMigration(")
    out = tmp_path_factory.mktemp("migration-controller")
    harness = out / "MigrationControllerTest.java"
    harness.write_text(HARNESS.replace("// PRODUCTION_CONSTANT", constant).replace("// PRODUCTION_INSTALL", method),
                       encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), str(harness)], check=True)
    return out


@pytest.mark.parametrize("scenario", [
    "success", "archive", "unsafe-archive", "caller-plugin", "bad-extension", "engine-fail", "engine-throw",
    "invalid", "id-mismatch", "bad-id", "duplicate", "registered", "prior-permission",
    "prior-setting", "orphan-reservation", "orphan-reservation-isolated", "copy-fail", "commit-fail", "placement-fail",
    "recovering", "busy", "changed-stage", "late-foreign",
])
def test_migration_install_is_disabled_and_non_destructive(install_classes, tmp_path, scenario):
    subprocess.run(["java", "-ea", "-cp", str(install_classes), "MigrationControllerTest",
                    scenario, str(tmp_path)], check=True)
