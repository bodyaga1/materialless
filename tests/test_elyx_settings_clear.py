"""Regression: Elyx settings must remove keys, not store JSON null values."""
import importlib.util
import json
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
PYTHON = ROOT / "TMessagesProj/src/main/python"
JAVA = ROOT / "TMessagesProj/src/main/java/app/exteraless/plugins"


class LegacyBridge:
    def __init__(self):
        self.by_plugin = {"demo": {"count": "42", "nested": '{"list": [1, 2]}'},
                          "other": {"saved": "true"}}
        self.reloads, self.clears, self.replacements = [], [], []

    def exportSettings(self, plugin_id):
        return json.dumps(self.by_plugin.get(plugin_id, {}))

    def getSetting(self, plugin_id, key):
        return self.by_plugin.get(plugin_id, {}).get(key)

    def setSetting(self, plugin_id, key, value, reload_settings):
        self.by_plugin.setdefault(plugin_id, {})[key] = value

    def replaceSettings(self, plugin_id, json_value):
        self.replacements.append(plugin_id)
        self.by_plugin[plugin_id] = json.loads(json_value)

    def reloadSettingsScreen(self, plugin_id):
        self.reloads.append(plugin_id)


class CurrentBridge(LegacyBridge):
    def clearSettings(self, plugin_id, reload_settings):
        self.clears.append(plugin_id)
        self.by_plugin[plugin_id].clear()
        if reload_settings:
            self.reloadSettingsScreen(plugin_id)


class ElyxClearSettingsTest(unittest.TestCase):
    def _load_settings_module(self):
        sys.path.insert(0, str(PYTHON))
        self.addCleanup(sys.path.remove, str(PYTHON))
        spec = importlib.util.spec_from_file_location("elyx_clear_test", PYTHON / "elyx_runtime/settings.py")
        self.module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(self.module)

    def _run_host_case_in_child(self):
        # plugin_settings imports the real loader on a host without Chaquopy;
        # the loader installs process-global import hooks. Never do that in the
        # shared pytest interpreter used by the SDK's mocked-bridge tests.
        if __name__ != "__main__":
            subprocess.run(
                [sys.executable, "-B", str(Path(__file__).resolve()),
                 f"{type(self).__name__}.{self._testMethodName}"],
                check=True,
            )
            return True
        self._load_settings_module()
        return False

    def test_clearing_restores_defaults_and_preserves_other_plugins(self):
        if self._run_host_case_in_child():
            return
        for bridge_type in (CurrentBridge, LegacyBridge):
            with self.subTest(bridge=bridge_type.__name__):
                bridge = bridge_type()
                self.module.PythonBridge = bridge
                c = self.module.SettingsController("demo")
                self.assertEqual(c.get_setting("count", 7), 42)
                c.clear_settings()
                self.assertEqual(c.get_settings(), {})
                self.assertEqual(c.get_setting("count", 7), 7)
                self.assertEqual(self.module.SettingsController("other").get_settings(), {"saved": True})
                self.assertEqual(bridge.reloads, ["demo"])
                if bridge_type is CurrentBridge:
                    self.assertEqual(bridge.clears, ["demo"])
                    self.assertEqual(bridge.replacements, [])
                else:
                    self.assertEqual(bridge.replacements, ["demo"])
                    self.assertEqual(bridge.clears, [])

    def test_host_fallback_is_plugin_local(self):
        if self._run_host_case_in_child():
            return
        self.module.PythonBridge = None
        demo = self.module.SettingsController("demo")
        other = self.module.SettingsController("other")
        demo.set("count", 42)
        other.set("count", 9)
        demo.clear_settings()
        self.assertEqual(demo.get_settings(), {})
        self.assertEqual(demo.get_setting("count", 7), 7)
        self.assertEqual(other.get_setting("count"), 9)

    @unittest.skipUnless(shutil.which("java"), "Java source launcher required")
    def test_java_bridge_clear_respects_reload_flag(self):
        controller = (JAVA / "PluginsController.java").read_text(encoding="utf-8")
        bridge = (JAVA / "PythonBridge.java").read_text(encoding="utf-8")
        methods = "\n".join(java_block(controller, signature) for signature in (
            "public void clearPluginSettingsPreferences(String pluginId)",
            "public void clearPluginSettingsPreferences(String pluginId, boolean reloadSettings)",
            "private void requireSettingsMutation(String pluginId)",
        ))
        harness = """
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class ElyxClearBridgeTest {
    static class Prefs {
        final Map<String, String> values = new HashMap<>();
        Prefs edit() { return this; }
        Prefs clear() { values.clear(); return this; }
        void apply() {}
    }
    static class PythonPluginsEngine {
        static final PythonPluginsEngine INSTANCE = new PythonPluginsEngine();
        final List<String> invalidated = new ArrayList<>();
        static PythonPluginsEngine getInstance() { return INSTANCE; }
        void invalidateSettingsMirror(String pluginId) { invalidated.add(pluginId); }
    }
    static class Controller {
        Object appContext = new Object();
        final Object replacementSettingsMonitor = new Object();
        boolean settingsAvailable = true;
        boolean isPluginSettingsMutationAvailable(String pluginId) { return settingsAvailable; }
        final Map<String, Prefs> data = new HashMap<>();
        final List<String> reloaded = new ArrayList<>();
        Prefs pluginPrefs(String pluginId) { return data.computeIfAbsent(pluginId, k -> new Prefs()); }
        void reloadSettingsScreen(String pluginId) { reloaded.add(pluginId); }
        // CONTROLLER_METHODS
    }
    static class PythonBridge {
        static final Controller instance = new Controller();
        static Controller controller() { return instance; }
        // BRIDGE_METHOD
    }
    public static void main(String[] args) {
        Controller c = PythonBridge.controller();
        c.pluginPrefs("demo").values.put("count", "42");
        c.pluginPrefs("other").values.put("count", "7");
        PythonBridge.clearSettings("demo", false);
        assert c.pluginPrefs("demo").values.isEmpty();
        assert c.pluginPrefs("other").values.get("count").equals("7");
        assert c.reloaded.isEmpty();
        assert PythonPluginsEngine.INSTANCE.invalidated.equals(List.of("demo"));

        c.pluginPrefs("demo").values.put("count", "42");
        PythonBridge.clearSettings("demo", true);
        assert c.pluginPrefs("demo").values.isEmpty();
        assert c.reloaded.equals(List.of("demo"));

        c.pluginPrefs("demo").values.put("count", "42");
        c.clearPluginSettingsPreferences("demo");
        assert c.pluginPrefs("demo").values.isEmpty();
        assert c.reloaded.equals(List.of("demo", "demo"));
        assert PythonPluginsEngine.INSTANCE.invalidated.equals(List.of("demo", "demo", "demo"));
        c.pluginPrefs("demo").values.put("count", "42");
        c.settingsAvailable = false;
        try {
            PythonBridge.clearSettings("demo", true);
            throw new AssertionError("Busy plugin settings clear should be rejected");
        } catch (IllegalStateException expected) {
            assert c.pluginPrefs("demo").values.get("count").equals("42");
            assert c.reloaded.equals(List.of("demo", "demo"));
            assert PythonPluginsEngine.INSTANCE.invalidated.equals(List.of("demo", "demo", "demo"));
        }
    }
}
"""
        java = harness.replace("// CONTROLLER_METHODS", methods).replace(
            "// BRIDGE_METHOD", java_block(bridge, "public static void clearSettings(String pluginId,"))
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "ElyxClearBridgeTest.java"
            path.write_text(java, encoding="utf-8")
            subprocess.run(["java", "-ea", str(path)], check=True)


if __name__ == "__main__":
    unittest.main()
