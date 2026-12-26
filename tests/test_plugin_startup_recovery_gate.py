"""Check startup ordering through the real Java continuation, without Android."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

PLUGINS = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"

@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginStartupRecoveryGate(unittest.TestCase):
    def test_watchdog_decisions_precede_open_engine_gate(self):
        src = (PLUGINS / "PluginsController.java").read_text()
        init = java_block(src, "public synchronized void init(Context context)")
        self.assertNotIn("replacementRecoveryPending = false", init)
        method = java_block(src, "private void continueInitialPluginStartup()")
        method = method.replace("app.exteraless.plugins.xposed.XposedHooks", "XposedHooks")
        harness = r'''
import java.util.*;
class PluginsConstants { static final String KEY_ENGINE_ENABLED="engine", KEY_SAFE_MODE="safe", KEY_SAFE_MODE_AUTO="auto", EVENT_APP_START="start"; }
class Prefs {
    final Map<String,Boolean> values=new HashMap<>();
    boolean getBoolean(String key,boolean fallback){return values.getOrDefault(key,fallback);}
    Prefs edit(){return this;}
    Prefs putBoolean(String key,boolean value){values.put(key,value);return this;}
    void apply(){}
}
class FileLog {static void e(String msg){}}
class PluginGrantStore {static void warmUp(){}}
class XposedHooks {static void ensureReady(){}}
class Watchdog {
    final StartupController c;
    int recoveries, decisions, starts;
    boolean fail;
    Watchdog(StartupController c){this.c=c;}
    void closed(){if(!c.replacementRecoveryPending)throw new AssertionError("gate opened before watchdog decisions");}
    String recoverAfterCrash(){closed();recoveries++;if(fail)throw new RuntimeException("injected watchdog failure");return "demo";}
    boolean consumeEarlyCrashLoop(){closed();decisions++;return true;}
    void scheduleEarlyCrashReset(){closed();}
    void start(){closed();starts++;}
}
class PythonPluginsEngine {
    static final PythonPluginsEngine INSTANCE=new PythonPluginsEngine();
    static PythonPluginsEngine getInstance(){return INSTANCE;}
    interface Callback {void onStarted(boolean ok);}
    void ensureStarted(StartupController c,Callback cb){
        if(c.replacementRecoveryPending||c.replacementRecoveryBlocked||!c.isSafeMode())throw new AssertionError("engine gate opened before safe-mode decision");
        c.engineStarts++;cb.onStarted(true);
    }
}
class StartupController {
    boolean replacementRecoveryPending=true, replacementRecoveryBlocked;
    final Prefs preferences=new Prefs();
    final Watchdog watchdog=new Watchdog(this);
    final StartupController appContext=this;
    int engineStarts, notifications,scanRequests;
    final java.util.concurrent.atomic.AtomicLong pendingStartupLoadEpoch=new java.util.concurrent.atomic.AtomicLong(-1);
    StartupController(boolean enabled){preferences.values.put("engine",enabled);}
    boolean isSafeMode(){return preferences.getBoolean("safe",false);}
    boolean hasEnabledPlugin(){return true;}
    void blockReplacementRecovery(Throwable error){replacementRecoveryBlocked=true;}
    void notifyPluginsChanged(){if(replacementRecoveryPending)throw new AssertionError("notification before recovery gate settled");notifications++;}
    boolean isEngineEnabled(){return !replacementRecoveryPending&&!replacementRecoveryBlocked&&preferences.getBoolean("engine",false);}
    long runtimeDispatchEpoch(){return 42;}
    void rescanAndLoadEnabled(){if(pendingStartupLoadEpoch.get()!=42)throw new AssertionError("startup request epoch missing");scanRequests++;}
    // METHOD
    static void expect(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    public static void main(String[] args){
        StartupController enabled=new StartupController(true);
        enabled.continueInitialPluginStartup();
        expect(enabled.watchdog.decisions==1&&enabled.watchdog.starts==1&&enabled.engineStarts==1&&enabled.scanRequests==1&&enabled.pendingStartupLoadEpoch.get()==42&&!enabled.replacementRecoveryPending&&enabled.notifications==1,"enabled startup order/notification");
        StartupController disabled=new StartupController(false);
        disabled.continueInitialPluginStartup();
        expect(disabled.watchdog.decisions==1&&disabled.isSafeMode()&&disabled.engineStarts==0&&!disabled.replacementRecoveryPending&&disabled.notifications==1,"disabled startup did not settle/notify watchdog gate");
        StartupController blocked=new StartupController(true);
        blocked.replacementRecoveryBlocked=true;blocked.continueInitialPluginStartup();
        expect(blocked.watchdog.recoveries==0&&blocked.engineStarts==0&&blocked.replacementRecoveryBlocked&&blocked.notifications==1,"failed journal recovery opened engine or hid blocked state");
        StartupController failure=new StartupController(true);
        failure.watchdog.fail=true;failure.continueInitialPluginStartup();
        expect(failure.engineStarts==0&&failure.replacementRecoveryBlocked&&failure.notifications==1,"watchdog failure opened engine or hid blocked state");
    }
}
'''.replace("// METHOD", method)
        with tempfile.TemporaryDirectory() as directory:
            file = Path(directory) / "StartupController.java"
            file.write_text(harness)
            subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", str(file)], check=True)
            subprocess.run(["java", "-ea", "-cp", directory, "StartupController"], check=True)
