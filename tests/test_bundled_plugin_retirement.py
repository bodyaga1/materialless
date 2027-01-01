"""Bundled plugin assets must be retired without altering legacy installed state."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
SOURCE = MAIN / "java/app/exteraless/plugins/BundledPlugins.java"
LEGACY_IDS = ("hide_shortcuts", "hide_via_bot", "in_app_notifications")


class BundledPluginRetirementTest(unittest.TestCase):
    def test_retired_assets_are_not_packaged(self):
        for plugin_id in LEGACY_IDS:
            with self.subTest(plugin_id=plugin_id):
                self.assertFalse((MAIN / "assets/bundled_plugins" / (plugin_id + ".plugin")).exists())

    def test_retired_bundled_registry_has_only_compatibility_bridge(self):
        source = SOURCE.read_text()
        for dead_api in ("Entry[] ALL", "void install(", "void setEnabled(", "Plugin installed(", "boolean isEnabled(", "getAssets()", "confirmAndInstall("):
            with self.subTest(dead_api=dead_api):
                self.assertNotIn(dead_api, source)

    @unittest.skipUnless(shutil.which("java"), "Java source launcher required")
    def test_installed_legacy_hide_via_bot_behavior_is_unchanged(self):
        # Execute the real production method against controlled native preference,
        # installed-plugin state and controller state at the host boundary.
        source = SOURCE.read_text()
        method = java_block(source, "public static boolean hideViaBot()")
        key = 'private static final String HIDE_VIA_BOT = "hide_via_bot";'
        self.assertIn(key, source)
        runner = """
class BridgeProbe {
    static class app { static class exteraless { static class features {
        static class BuiltInFeatures {
            static boolean nativeValue;
            static boolean hideViaBot() { return nativeValue; }
        }
    } } }
    static class Plugin {
        boolean enabled, loaded;
        boolean isEnabled() { return enabled; }
    }
    static class PluginsController {
        static final PluginsController instance = new PluginsController();
        boolean master, safe; Plugin plugin;
        int reads;
        static PluginsController getInstance() { return instance; }
        boolean isEngineEnabled() { return master; }
        boolean isSafeMode() { return safe; }
        Plugin getPlugin(String id) {
            if (!id.equals("hide_via_bot")) throw new AssertionError(id);
            ++reads;
            return plugin;
        }
    }
""" + key + "\n" + method + """
    static void expect(boolean expected) {
        if (hideViaBot() != expected) throw new AssertionError("unexpected attribution presentation");
    }
    public static void main(String[] args) {
        var c = PluginsController.instance;
        for (int mask=0;mask<64;mask++) {
            boolean nativeValue=(mask&1)!=0, master=(mask&2)!=0, safe=(mask&4)!=0;
            boolean present=(mask&8)!=0, enabled=(mask&16)!=0, loaded=(mask&32)!=0;
            app.exteraless.features.BuiltInFeatures.nativeValue=nativeValue;
            c.master=master; c.safe=safe; c.plugin=present?new Plugin():null; c.reads=0;
            if (present) {c.plugin.enabled=enabled; c.plugin.loaded=loaded;}
            expect(nativeValue || (master && !safe && present && enabled && loaded));
            if ((nativeValue || !master || safe) && c.reads != 0) throw new AssertionError("legacy lookup despite native or runtime gate");
        }
    }
}
"""
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "BridgeProbe.java"
            path.write_text(runner)
            result = subprocess.run(["java", str(path)], text=True, capture_output=True)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
