"""Run production controllers with a deterministic UI queue and a stub launcher."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SOURCES = (
    "app/exteraless/proxy/ProxyPingController.java",
    "app/exteraless/shortcuts/QuickToggleActivity.java",
)

STUBS = {
    "android/os/Bundle": "public class Bundle {}",
    "android/os/SystemClock": """
        public class SystemClock { public static long elapsedRealtime() { return 456; } }
    """,
    "android/content/Intent": """
        public record Intent(String action) { public String getAction() { return action; } }
    """,
    "android/app/Activity": """
        import android.content.Intent;
        import android.os.Bundle;
        public class Activity {
            public Intent intent;
            public int finishes;
            protected void onCreate(Bundle bundle) {}
            public Intent getIntent() { return intent; }
            public Object getApplicationContext() { return this; }
            public void finish() { finishes++; }
        }
    """,
    "android/app/AlertDialog": """
        import java.util.function.BiConsumer;
        import java.util.function.Consumer;
        public class AlertDialog {
            public static final int BUTTON_POSITIVE=-1;
            public static AlertDialog shown;
            public BiConsumer<Object,Integer> positive, negative; public Consumer<Object> cancel;
            public static class Button { public void setFilterTouchesWhenObscured(boolean value){} }
            public Button getButton(int which){return new Button();}
            public void show(){shown=this;}
            public static class Builder {
                final AlertDialog dialog=new AlertDialog();
                public Builder(Activity a){}
                public Builder setTitle(CharSequence v){return this;}
                public Builder setMessage(CharSequence v){return this;}
                public Builder setNegativeButton(CharSequence v,BiConsumer<Object,Integer> cb){dialog.negative=cb;return this;}
                public Builder setPositiveButton(CharSequence v,BiConsumer<Object,Integer> cb){dialog.positive=cb;return this;}
                public Builder setOnCancelListener(Consumer<Object> cb){dialog.cancel=cb;return this;}
                public AlertDialog create(){return dialog;}
            }
        }
    """,
    "android/widget/Toast": """
        public class Toast {
            public static final int LENGTH_SHORT = 0;
            public static int shown;
            public static Toast makeText(Object context, CharSequence text, int length) {
                if (text == null) throw new AssertionError("missing toast text");
                return new Toast();
            }
            public void show() { shown++; }
        }
    """,
    "org/telegram/ui/Components/ForegroundDetector": """
        import java.util.ArrayList;
        public class ForegroundDetector {
            private static final ForegroundDetector INSTANCE = new ForegroundDetector();
            public static ForegroundDetector getInstance() { return INSTANCE; }
            public interface Listener {
                void onBecameForeground();
                void onBecameBackground();
            }
            public final ArrayList<Listener> listeners = new ArrayList<>();
            private boolean foreground;
            public void addListener(Listener l) { listeners.add(l); }
            public boolean isForeground() { return foreground; }
            public void setForeground(boolean value) {
                if (foreground == value) return;
                foreground = value;
                for (Listener listener : listeners) {
                    if (value) listener.onBecameForeground();
                    else listener.onBecameBackground();
                }
            }
        }
    """,
    "org/telegram/messenger/AndroidUtilities": """
        import java.util.ArrayList;
        public class AndroidUtilities {
            public static final ArrayList<Runnable> pending = new ArrayList<>();
            public static boolean autoLock;
            public static boolean needShowPasscode(boolean reset) {
                if (reset) throw new AssertionError("shortcut must not reset background state");
                return autoLock;
            }
            public static void runOnUIThread(Runnable action, long delay) {
                if (delay != 10000) throw new AssertionError("unexpected poll interval");
                pending.add(action);
            }
            public static void cancelRunOnUIThread(Runnable action) { pending.removeIf(r -> r == action); }
            public static void tick() { pending.remove(0).run(); }
        }
    """,
    "org/telegram/messenger/SharedConfig": """
        public class SharedConfig {
            public static boolean proxyEnabled, appLocked, isWaitingForPasscodeEnter, persistedLock;
            public static ProxyInfo currentProxy, savedProxy;
            public static int proxyReads, loads;
            public static boolean isProxyEnabled() {
                proxyReads++;
                if (savedProxy != null) {
                    currentProxy = savedProxy;
                    savedProxy = null;
                }
                return proxyEnabled && currentProxy != null;
            }
            public static void loadConfig() { if (loads++ == 0) appLocked |= persistedLock; }
            public static class ProxyInfo {
                public long ping, availableCheckTime;
                public boolean available;
            }
        }
    """,
    "org/telegram/messenger/NotificationCenter": """
        import java.util.ArrayList;
        public class NotificationCenter {
            private static final NotificationCenter GLOBAL = new NotificationCenter();
            public static final int proxySettingsChanged = 1, proxyPingUpdated = 2;
            public interface NotificationCenterDelegate {
                void didReceivedNotification(int id, int account, Object... args);
            }
            public final ArrayList<NotificationCenterDelegate> observers = new ArrayList<>();
            public int updates, lastPing;
            public static NotificationCenter getGlobalInstance() { return GLOBAL; }
            public void addObserver(NotificationCenterDelegate d, int id) {
                if (id != proxySettingsChanged) throw new AssertionError("unexpected subscription");
                observers.add(d);
            }
            public void postNotificationName(int id, Object... args) {
                if (id == proxyPingUpdated) { updates++; lastPing = (int) args[0]; }
                else for (NotificationCenterDelegate d : observers) d.didReceivedNotification(id, -1, args);
            }
        }
    """,
    "org/telegram/tgnet/ConnectionsManager": """
        public class ConnectionsManager {
            public static int reads, value = 35, lastAccount;
            public static int native_getCurrentPingTime(int account) {
                reads++;
                lastAccount = account;
                return value;
            }
        }
    """,
    "org/telegram/messenger/UserConfig": "public class UserConfig { public static int selectedAccount; }",
    "org/telegram/messenger/ApplicationLoader": """
        public class ApplicationLoader {
            public static int initializations;
            public static boolean lockDuringInitialization;
            public static void postInitApplication() {
                initializations++;
                if (lockDuringInitialization) SharedConfig.isWaitingForPasscodeEnter = true;
            }
        }
    """,
    "org/telegram/messenger/FileLog": """
        public class FileLog { public static void e(Throwable e) { throw new AssertionError(e); } }
    """,
    "org/telegram/messenger/LocaleController": """
        public class LocaleController { public static String getString(int resource) { return "state" + resource; } }
    """,
    "org/telegram/messenger/R": """
        public class R { public static class string {
            public static final int GhostModeEnabled = 1, GhostModeDisabled = 2,
                PluginsSafeModeEnabledNow = 3, PluginsSafeModeDisabledNow = 4, GhostMode=5, PluginsSafeMode=6, AreYouSure=7, Cancel=8, Disable=9, Enable=10;
        } }
    """,
    "app/exteraless/plugins/PluginsController": """
        public class PluginsController {
            public static final PluginsController INSTANCE = new PluginsController();
            public static PluginsController getInstance() { return INSTANCE; }
            public int restarts;
            public boolean safe;
            public boolean isSafeMode() { return safe; }
            public void restart(boolean value) { restarts++; safe = value; }
        }
    """,
    "tw/nekomimi/nekogram/NekoConfig": """
        public class NekoConfig {
            public static int toggles;
            private static boolean ghostMode;
            public static void toggleGhostMode() { toggles++; ghostMode = !ghostMode; }
            public static boolean isGhostModeActive() { return ghostMode; }
        }
    """,
}

HARNESS = """
    import android.content.Intent;
    import android.widget.Toast;
    import app.exteraless.plugins.PluginsController;
    import app.exteraless.proxy.ProxyPingController;
    import app.exteraless.shortcuts.QuickToggleActivity;
    import org.telegram.messenger.*;
    import org.telegram.tgnet.ConnectionsManager;
    import org.telegram.ui.Components.ForegroundDetector;
    import tw.nekomimi.nekogram.NekoConfig;

    public class Harness extends QuickToggleActivity {
        static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
        static void expectPending(int count) {
            check(AndroidUtilities.pending.size() == count, "scheduled count must be " + count);
        }
        static void proxy() {
            ForegroundDetector foreground = ForegroundDetector.getInstance();
            NotificationCenter center = NotificationCenter.getGlobalInstance();
            ProxyPingController.init();
            ProxyPingController.init();
            expectPending(0);
            check(foreground.listeners.size() == 1 && center.observers.size() == 1
                && SharedConfig.proxyReads == 0, "background startup has no poll or duplicate listeners");
            foreground.setForeground(true);
            expectPending(0);
            SharedConfig.proxyEnabled = true;
            center.postNotificationName(NotificationCenter.proxySettingsChanged);
            expectPending(0); // enabled without a selected proxy
            SharedConfig.ProxyInfo first = SharedConfig.savedProxy = new SharedConfig.ProxyInfo();
            center.postNotificationName(NotificationCenter.proxySettingsChanged);
            expectPending(1); // lazy configured proxy read
            UserConfig.selectedAccount = 2;
            AndroidUtilities.tick();
            check(first.ping == 35 && first.available && first.availableCheckTime == 456
                && center.lastPing == 35 && center.updates == 1 && ConnectionsManager.lastAccount == 2,
                "update only the configured proxy using the selected account");
            expectPending(1);
            ForegroundDetector.getInstance().setForeground(false);
            expectPending(0);
            center.postNotificationName(NotificationCenter.proxySettingsChanged);
            expectPending(0); // background preference change never starts polling
            foreground.setForeground(true);
            expectPending(1);
            SharedConfig.ProxyInfo second = SharedConfig.currentProxy = new SharedConfig.ProxyInfo();
            center.postNotificationName(NotificationCenter.proxySettingsChanged);
            center.postNotificationName(NotificationCenter.proxySettingsChanged);
            expectPending(1); // replace rather than accumulate timers
            ConnectionsManager.value = 0;
            AndroidUtilities.tick();
            check(!second.available && center.updates == 1, "do not publish a nonpositive sample");
            expectPending(1);
            ConnectionsManager.value = 60;
            UserConfig.selectedAccount = 3;
            AndroidUtilities.tick();
            check(second.ping == 60 && first.ping == 35 && center.updates == 2
                && ConnectionsManager.lastAccount == 3, "use the new active proxy and account");
            SharedConfig.proxyEnabled = false;
            center.postNotificationName(NotificationCenter.proxySettingsChanged);
            expectPending(0);
            SharedConfig.proxyEnabled = true;
            center.postNotificationName(NotificationCenter.proxySettingsChanged);
            expectPending(1);
            int reads = ConnectionsManager.reads;
            SharedConfig.currentProxy = null; // late/missing notification: guard also at delivery
            AndroidUtilities.tick();
            check(ConnectionsManager.reads == reads, "no native read without a selected proxy");
            expectPending(0);
        }

        static void shortcut(String mode, String gate) {
            Harness activity = new Harness();
            String action = mode.equals("ghost") ? ACTION_GHOST_MODE : ACTION_SAFE_MODE;
            activity.intent = switch (gate) {
                case "unknown" -> new Intent("unrecognized");
                case "missing" -> null;
                default -> new Intent(action);
            };
            switch (gate) {
                case "locked" -> SharedConfig.appLocked = true;
                case "pending" -> SharedConfig.isWaitingForPasscodeEnter = true;
                case "autolock" -> AndroidUtilities.autoLock = true;
                case "saved-lock" -> SharedConfig.persistedLock = true;
                case "during-init" -> ApplicationLoader.lockDuringInitialization = true;
            }
            activity.onCreate(null);
            boolean needsConfirmation = gate.equals("open") || gate.equals("cancel") || gate.equals("lock-before-confirm");
            check(NekoConfig.toggles == 0 && PluginsController.INSTANCE.restarts == 0, "intent alone never toggles");
            if (needsConfirmation) {
                check(android.app.AlertDialog.shown != null, "confirmation shown");
                if (gate.equals("lock-before-confirm")) SharedConfig.appLocked = true;
                if (gate.equals("cancel")) android.app.AlertDialog.shown.cancel.accept(null);
                else android.app.AlertDialog.shown.positive.accept(null, -1);
            }
            check(activity.finishes == 1, "finish once");
            boolean allowed = gate.equals("open");
            boolean initializes = needsConfirmation || gate.equals("during-init");
            check(ApplicationLoader.initializations == (initializes ? 1 : 0), "avoid startup for rejected shortcuts");
            check(NekoConfig.toggles == (allowed && mode.equals("ghost") ? 1 : 0), "ghost toggle must be guarded");
            check(PluginsController.INSTANCE.restarts == (allowed && mode.equals("safe") ? 1 : 0),
                "plugin restart must be guarded");
            check(Toast.shown == (allowed ? 1 : 0), "no success toast when rejected");
        }

        public static void main(String[] args) {
            if (args[0].equals("proxy")) proxy();
            else shortcut(args[0], args[1]);
        }
    }
"""


@unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "JDK required")
class ProxyPingAndQuickToggleTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        temp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(temp.cleanup)
        cls.classes = Path(temp.name)
        sources = [MAIN / name for name in SOURCES]
        for name, body in STUBS.items():
            package, _ = name.rsplit("/", 1)
            path = cls.classes / (name + ".java")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(f"package {package.replace('/', '.')};\n{body}", encoding="utf-8")
            sources.append(path)
        harness = cls.classes / "Harness.java"
        harness.write_text(HARNESS, encoding="utf-8")
        subprocess.run(["javac", "-d", cls.classes, *sources, harness], check=True, timeout=30)

    def test_proxy_poll_follows_foreground_and_configuration(self):
        subprocess.run(["java", "-cp", self.classes, "Harness", "proxy"], check=True, timeout=10)

    def test_quick_toggle_actions_require_unlocked_app(self):
        for mode in ("ghost", "safe"):
            for gate in ("open", "cancel", "lock-before-confirm", "locked", "pending", "autolock", "saved-lock", "during-init", "unknown", "missing"):
                with self.subTest(mode=mode, gate=gate):
                    subprocess.run(["java", "-cp", self.classes, "Harness", mode, gate], check=True, timeout=10)
