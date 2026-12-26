"""Exercise production reload and execution guards without launching a Python plugin."""

from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
PLUGINS = ROOT / "TMessagesProj/src/main/java/app/exteraless/plugins"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginSafeModeReload(unittest.TestCase):
    def test_reload_and_engine_both_respect_disabled_modes(self):
        controller = (PLUGINS / "PluginsController.java").read_text(encoding="utf-8")
        engine = (PLUGINS / "PythonPluginsEngine.java").read_text(encoding="utf-8")
        load = java_block(controller, "private boolean loadPluginInternal(")
        load = load[:load.index("        String result = PythonPluginsEngine")].lstrip()
        methods = java_block(controller, "private static boolean isMetadataIdentity(") + "\n" + java_block(controller, "public boolean isRuntimeDispatchAllowed()") + "\n" + java_block(controller, "boolean canLoadPlugin(") + "\n" + java_block(controller, "private boolean isPluginRuntimeEnabled(") + "\n" + java_block(controller, "private ReloadResult reloadPluginLocked(String id)").replace("private ReloadResult reloadPluginLocked(", "public ReloadResult reloadPlugin(", 1)
        methods += "\n" + load + "p.loaded = true; loads++; return true; }\n"
        direct = java_block(engine, "public String loadPlugin(")
        direct = direct[:direct.index("        retireSettingsRuntime(")].lstrip()
        direct += ' attempts++; return "loaded"; }'
        harness = r"""
import java.io.File;
import java.util.*;

class SafeModeReload {
    static class Plugin {
        String id = "demo", path = "/installed/demo.py", name, description, author, version, icon, appVersion, sdkVersion, loadError, loadDebug;
        boolean enabled = true, loaded, permissionsDeclared, beta;
        List<String> requirements, permissions;
        Map<String, String[]> requires;
    }
    static class PluginsConstants {
        static final String KEY_PLUGIN_ENABLED_PREFIX = "enabled_";
    }
    static class SharedPreferences {
        boolean enabled = true;
        boolean getBoolean(String key, boolean fallback) { return enabled; }
    }
    static class PluginReplacementState {static boolean isForcedDisabled(SharedPreferences prefs,String id){return false;}}
    static class FileLog {
        static void w(String message) {}
    }
    static class PluginSinkGate {
        static boolean refuseForeign(String id, String action) { return false; }
        static boolean refuseFromPlugin(String action, boolean trusted) { return false; }
    }
    static class PythonPluginsEngine {
        static final PythonPluginsEngine instance = new PythonPluginsEngine();
        static PythonPluginsEngine getInstance() { return instance; }
        int attempts, unloads;
        boolean isStarted() { return true; }
        void unload(Plugin plugin) { plugin.loaded = false; unloads++; }
        // ENGINE
    }
    enum ReloadResult { RELOADED, DISABLED, MODE_BLOCKED, FAILED, NOT_FOUND }
    static class PluginsController {
        static final java.util.regex.Pattern PLUGIN_ID=java.util.regex.Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,31}$");
        static final PluginsController instance = new PluginsController();
        static PluginsController getInstance() { return instance; }
        final SharedPreferences preferences = new SharedPreferences();
        final Plugin p = new Plugin(), metadata = new Plugin();
        final Map<String, String> knownPaths = Map.of(p.id, p.path);
        int reads, loads;
        boolean master = true, safe, enableSafeOnRead, unloadPending, unloadingAll;
        boolean isReplacementRecoveryUnavailable() { return false; }
        boolean isEngineEnabled() { return master; }
        boolean isSafeMode() { return safe; }
        Plugin getPlugin(String id) { return p; }
        Plugin restoreDetached(String id) { throw new AssertionError("not detached"); }
        void unregisterPluginHooks(String id) {}
        String checkRequiredPlugins(Plugin plugin) { return null; }
        Plugin readPluginMetadata(File path) {
            reads++;
            if (enableSafeOnRead) safe = true;
            return metadata;
        }
        // CONTROLLER
    }
    public static void main(String[] args) {
        PluginsController c = PluginsController.getInstance();
        PythonPluginsEngine e = PythonPluginsEngine.getInstance();
        Plugin p = c.p;

        c.safe = true;
        c.reloadPlugin(p.id);
        assert c.reads == 0 && c.loads == 0 && e.unloads == 0;
        assert !c.loadPluginInternal(p);
        assert e.loadPlugin(p).contains("blockedByMode") && e.attempts == 0;
        c.safe = false;

        p.enabled = false;
        c.reloadPlugin(p.id);
        assert c.reads == 0 && !c.loadPluginInternal(p);
        assert e.loadPlugin(p).contains("blockedByMode");
        p.enabled = true;
        c.preferences.enabled = false;
        c.reloadPlugin(p.id);
        assert c.reads == 0 && !c.loadPluginInternal(p);
        assert e.loadPlugin(p).contains("blockedByMode");
        c.preferences.enabled = true;

        c.master = false;
        c.reloadPlugin(p.id);
        assert c.reads == 0 && !c.loadPluginInternal(p);
        assert e.loadPlugin(p).contains("blockedByMode");
        c.master = true;
        assert e.attempts == 0;

        c.metadata.appVersion = ">=13.1.1";
        c.metadata.sdkVersion = ">=1.4.0";
        c.metadata.requires = Map.of("library", new String[]{"2.0", null});
        c.metadata.beta = true;
        p.loaded = true;
        c.reloadPlugin(p.id);
        assert e.unloads == 1 && c.reads == 2 && c.loads == 1 && p.loaded;
        assert p.appVersion.equals(c.metadata.appVersion) && p.sdkVersion.equals(c.metadata.sdkVersion);
        assert p.requires == c.metadata.requires && p.beta;
        assert e.loadPlugin(p).equals("loaded") && e.attempts == 1;

        p.loaded = false;
        c.enableSafeOnRead = true;
        assert !c.loadPluginInternal(p);
        assert c.loads == 1;
    }
}
"""
        harness = harness.replace("// CONTROLLER", methods).replace("// ENGINE", direct)
        with tempfile.TemporaryDirectory() as directory:
            file = Path(directory) / "SafeModeReload.java"
            file.write_text(harness, encoding="utf-8")
            subprocess.run(["java", "-ea", str(file)], check=True)
