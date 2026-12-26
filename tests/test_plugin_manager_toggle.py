"""Exercise the manager switch after an unsuccessful plugin load."""

import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block
from plugin_version_fixture import versions_for_fixture

ROOT = Path(__file__).resolve().parents[1]
PLUGINS = ROOT / "TMessagesProj/src/main/java/app/exteraless/plugins"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginManagerToggle(unittest.TestCase):
    def test_tapping_failed_plugin_retries_the_visible_off_switch(self):
        manager = (PLUGINS / "ui/PluginsActivity.java").read_text(encoding="utf-8")
        plugin = (PLUGINS / "Plugin.java").read_text(encoding="utf-8")
        helper = (PLUGINS / "PluginInstallHelper.java").read_text(encoding="utf-8")
        policy = (PLUGINS / "PluginVersionRequirements.java").read_text(encoding="utf-8")
        controller = (PLUGINS / "PluginsController.java").read_text(encoding="utf-8")
        minimum = policy[policy.index("    private static final Pattern APP_MINIMUM") :
                         policy.index("    private PluginVersionRequirements()")]
        harness = r"""
import java.io.File;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

class PluginsActivity {
    static final class Plugin {
        String id = "test", loadError, path, sdkVersion;
        boolean enabled;
        // STATE
    }

    static final class Activity {
        boolean finishing, destroyed;
        boolean isFinishing() { return finishing; }
        boolean isDestroyed() { return destroyed; }
    }

    static final class AndroidUtilities {
        static final List<Runnable> delayed = new ArrayList<>();
        static void runOnUIThread(Runnable r, long delay) { delayed.add(r); }
        static void drain() { for (Runnable r : new ArrayList<>(delayed)) r.run(); delayed.clear(); }
    }

    static final class R {
        static final class string {
            static final int PluginEnableFailed=1, PluginDisablePending=2, PluginDisableFailed=3;
        }
        static final class raw { static final int chats_infotip=4; }
    }

    static final class LocaleController {
        static String formatString(int key, String pluginId) { return key + ":" + pluginId; }
    }
    static final class FileLog {
        static final List<String> warnings = new ArrayList<>();
        static void w(String message) { warnings.add(message); }
    }
    static final class BulletinFactory {
        final PluginsActivity fragment; String message;
        BulletinFactory(PluginsActivity fragment) { this.fragment = fragment; }
        static BulletinFactory of(PluginsActivity fragment) { return new BulletinFactory(fragment); }
        BulletinFactory createErrorBulletin(String text) { message = "error:" + text; return this; }
        BulletinFactory createSimpleBulletin(int icon, String text) { message = text; return this; }
        void show() { fragment.messages.add(message); }
    }

    static final class PluginsConstants {
        static final String APP_COMPAT_VERSION = "@APP_COMPAT_VERSION@", SDK_VERSION = "@SDK_VERSION@";
    }

    static final class PluginVersionRequirements {
        // POLICY
    }

    static final class PluginInstallHelper {
        static int reviews;
        static File lastFile;
        static void confirmAndInstall(Activity activity, File file) {
            reviews++;
            lastFile = file;
        }
        // REVIEW
    }

    static final class PluginsController {
        // COMPARATOR
        static final PluginsController INSTANCE = new PluginsController();
        Plugin plugin = new Plugin();
        final Map<String, String> knownPaths = new HashMap<>();
        File managedDir;
        boolean engine = true, failLoad, recovery, deferDisable, rejectEnable, disableUnfinished;
        Consumer<String> pending;
        int calls, updates;
        boolean requested;
        static PluginsController getInstance() { return INSTANCE; }
        boolean isEngineEnabled() { return engine && !recovery; }
        boolean isReplacementRecoveryUnavailable() { return recovery; }
        boolean isPluginDisableUnfinished(String id) { return disableUnfinished; }
        File getPluginsDir() { return managedDir; }
        // REGISTRY
        Plugin getPlugin(String id) { return plugin; }
        void setPluginEnabled(String id, boolean enabled, Consumer<String> callback) {
            calls++;
            requested = enabled;
            if (enabled && rejectEnable) { callback.accept(id); return; }
            if (!enabled && deferDisable) { pending = callback; return; }
            plugin.enabled = enabled;
            plugin.loadError = enabled && failLoad ? "requires app >=@FUTURE_APP_VERSION@" : null;
            callback.accept(plugin.loadError != null ? id : null);
        }
        void completeDisable(boolean success) {
            Consumer<String> callback = pending; pending = null;
            if (success) { plugin.enabled = false; disableUnfinished = false; }
            callback.accept(success ? null : plugin.id);
        }
    }

    int shownErrors;
    final Activity activity = new Activity();
    boolean isFinished, paused;
    Object fragmentView = new Object(), listView = new Object();
    final List<String> messages = new ArrayList<>();
    final Map<String, Object> pendingPluginDisables = new HashMap<>();
    Activity getParentActivity() { return activity; }
    boolean isPaused() { return paused; }
    void showPluginInfo(Plugin plugin) { shownErrors++; }
    void refreshPlugins() { }
    void updateRows() { PluginsController.INSTANCE.updates++; }

    // TOGGLE

    public static void main(String[] args) throws Exception {
        PluginsActivity manager = new PluginsActivity();
        PluginsController c = PluginsController.INSTANCE;
        Plugin p = c.plugin;
        c.managedDir = Files.createDirectory(Path.of(args[0], "plugins")).toFile();

        manager.togglePlugin(p);
        assert c.requested && p.isEnabled();
        manager.togglePlugin(p);
        assert !c.requested && !p.isEnabled();

        c.failLoad = true;
        manager.togglePlugin(p);
        assert c.requested && p.enabled && !p.isEnabled();
        assert manager.shownErrors == 1;
        manager.togglePlugin(p);
        assert c.requested && p.enabled && !p.isEnabled();
        assert manager.shownErrors == 2;

        c.failLoad = false;
        manager.togglePlugin(p);
        assert c.requested && p.isEnabled();
        manager.togglePlugin(p);
        assert !c.requested && !p.isEnabled();

        c.engine = false;
        manager.togglePlugin(p);
        assert c.calls == 6 && c.updates == 6;
        AndroidUtilities.drain();
        assert manager.messages.isEmpty() : "completed toggles should not announce pending";

        // A plugin already on disk can reach the same file-review flow without
        // silently enabling, inventing an upstream version or granting permissions.
        Path installed = c.managedDir.toPath().resolve("oldname.py");
        Path unrelated = Path.of(args[0], "unrelated.py");
        Files.writeString(installed, "# synthetic legacy source");
        Files.writeString(unrelated, "# unrelated source");
        p.path = installed.toString();
        c.engine = true;
        p.loadError = "requires app >=@FUTURE_APP_VERSION@";
        p.enabled = true;
        // A plausible mutable Plugin.path is insufficient without registration.
        assert !PluginInstallHelper.showAppVersionReviewIfNeeded(manager.activity, p);
        assert PluginInstallHelper.reviews == 0;
        // Even a registered path outside the managed directory cannot be reviewed.
        c.knownPaths.put(p.id, unrelated.toString());
        assert !PluginInstallHelper.showAppVersionReviewIfNeeded(manager.activity, p);
        assert PluginInstallHelper.reviews == 0;
        c.knownPaths.put(p.id, installed.toString());
        c.recovery = true;
        assert !PluginInstallHelper.showAppVersionReviewIfNeeded(manager.activity, p);
        c.recovery = false;
        // The visible model can be modified; only the actual registered source
        // is authorized for the exact-file review (including a legacy name).
        p.path = unrelated.toString();
        manager.togglePlugin(p);
        assert c.calls == 6 && PluginInstallHelper.reviews == 1;
        assert PluginInstallHelper.lastFile.equals(installed.toFile());

        p.loadError = "requires app ==@FUTURE_APP_VERSION@";
        manager.togglePlugin(p);
        assert c.calls == 7 && PluginInstallHelper.reviews == 1;
        p.loadError = "requires app <@APP_COMPAT_VERSION@";
        manager.togglePlugin(p);
        assert c.calls == 8 && PluginInstallHelper.reviews == 1;
        p.loadError = "requires sdk >=@FUTURE_SDK_VERSION@";
        p.sdkVersion = ">=@FUTURE_SDK_VERSION@";
        manager.togglePlugin(p);
        assert c.calls == 9 && PluginInstallHelper.reviews == 1;
        p.loadError = "requires app >=@FUTURE_APP_VERSION@";
        assert !PluginInstallHelper.showAppVersionReviewIfNeeded(manager.activity, p);
        p.sdkVersion = null;
        manager.activity.finishing = true;
        assert !PluginInstallHelper.showAppVersionReviewIfNeeded(manager.activity, p);
        manager.activity.finishing = false;
        Files.delete(installed);
        assert !PluginInstallHelper.showAppVersionReviewIfNeeded(manager.activity, p);
        assert PluginInstallHelper.reviews == 1;

        // Busy lifecycle: disable remains pending; a newly durable OFF row
        // does not allow an enable request before the terminal disable result.
        p.loadError = null;
        p.enabled = true;
        c.deferDisable = true;
        int before = c.calls, updates = c.updates;
        manager.togglePlugin(p);
        assert c.calls == before + 1 && c.pending != null && manager.messages.isEmpty();
        AndroidUtilities.drain();
        assert manager.messages.equals(List.of(R.string.PluginDisablePending + ":test"));
        p.enabled = false;
        manager.togglePlugin(p);
        assert c.calls == before + 1 && !c.requested : "tap re-enabled a pending disable";
        int notices = manager.messages.size();
        c.completeDisable(true);
        assert c.updates == updates + 1 && !p.enabled && manager.messages.size() == notices
                && manager.pendingPluginDisables.isEmpty();

        // If a disable cannot complete, do not claim that it did (or that its
        // durable state was lost). Leave the actual row state to the registry.
        p.enabled = true;
        manager.togglePlugin(p);
        c.completeDisable(false);
        assert p.enabled && manager.messages.get(manager.messages.size()-1).equals(
                "error:" + R.string.PluginDisableFailed + ":test");
        assert manager.pendingPluginDisables.isEmpty();
        notices = manager.messages.size();
        AndroidUtilities.drain();
        assert manager.messages.size() == notices : "completed failure announced as pending";

        // A terminal failure may have persisted OFF but failed to unload or
        // finalize. The marker must turn the apparent OFF tap into a disable
        // retry, including from a fresh manager without local pending state.
        c.disableUnfinished = true;
        p.enabled = false;
        PluginsActivity reopened = new PluginsActivity();
        reopened.togglePlugin(p);
        assert !c.requested && c.pending != null : "incomplete durable OFF tried to enable";
        c.completeDisable(true);
        AndroidUtilities.drain();
        assert !c.disableUnfinished && reopened.messages.isEmpty();

        p.enabled = true;
        // Old delayed status cannot announce the next request, even for the same ID.
        manager.togglePlugin(p);
        c.completeDisable(true);
        p.enabled = true;
        manager.togglePlugin(p);
        notices = manager.messages.size();
        AndroidUtilities.drain();
        assert manager.messages.size() == notices + 1 : "old timeout announced the next request";
        manager.paused = true;
        updates = c.updates;
        notices = manager.messages.size();
        int warnings = FileLog.warnings.size();
        c.completeDisable(false);
        assert c.updates == updates && manager.messages.size() == notices
                && FileLog.warnings.size() == warnings + 1 && manager.pendingPluginDisables.isEmpty();

        manager.paused = false;
        manager.togglePlugin(p);
        manager.activity.destroyed = true;
        warnings = FileLog.warnings.size();
        AndroidUtilities.drain();
        c.completeDisable(false);
        assert manager.messages.size() == notices && FileLog.warnings.size() == warnings + 1;
        manager.activity.destroyed = false;

        // An actual enable load error retains the plugin info path, but an
        // admission rejection without a load error is no longer silent.
        p.enabled = false;
        c.rejectEnable = true;
        manager.togglePlugin(p);
        assert manager.messages.get(manager.messages.size()-1).equals(
                "error:" + R.string.PluginEnableFailed + ":test");
    }
}
"""
        harness = harness.replace("// STATE", java_block(plugin, "public boolean isEnabled("))
        harness = harness.replace("// TOGGLE", "\n".join(java_block(manager, signature) for signature in (
            "private void togglePlugin(", "private boolean canShowPluginToggleResult(",
            "private void requestPluginDisable(", "private void showPluginDisablePending(",
        )))
        harness = harness.replace("// REVIEW", java_block(helper, "public static boolean showAppVersionReviewIfNeeded("))
        harness = harness.replace("// REGISTRY", java_block(controller, "File registeredPluginSourceForReview("))
        harness = harness.replace("// POLICY", minimum + java_block(policy, "static boolean canApproveAppMinimum("))
        harness = harness.replace("// COMPARATOR", "\n".join(java_block(controller, signature) for signature in (
            "public static boolean checkVersionConstraint(", "private static int compareVersions(", "private static int parseVersionPart(",
        )))
        with tempfile.TemporaryDirectory() as directory:
            file = Path(directory) / "PluginsActivity.java"
            file.write_text(versions_for_fixture(harness), encoding="utf-8")
            subprocess.run(["java", "-ea", str(file), directory], check=True)
