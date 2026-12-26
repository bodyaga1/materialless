"""Warm ensureStarted callback is inline; actual controller defers plugin lifecycle to worker."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

PLUGINS = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginWarmModeWorker(unittest.TestCase):
    def test_warm_toggle_and_restart_allow_lifecycle_to_await_main(self):
        controller_source = (PLUGINS / "PluginsController.java").read_text()
        engine_source = (PLUGINS / "PythonPluginsEngine.java").read_text()
        controller = "\n".join(java_block(controller_source, signature) for signature in (
            "public boolean isReplacementRecoveryUnavailable()", "public boolean isEngineRequested()",
            "public boolean isEngineEnabled()", "public boolean isRuntimeDispatchAllowed()", "public long runtimeDispatchEpoch()",
            "public boolean isRuntimeDispatchAllowed(long epoch)", "private void advanceRuntimeModeEpoch()", "public void setEngineEnabled(boolean enabled)",
            "public boolean isSafeMode()", "public void setSafeMode(boolean safeMode)", "public void restart(boolean startWithSafeMode)",
            "public void rescanAndLoadEnabled()", "private void enqueuePendingRescan()", "private void rescanAndLoadEnabledOnEngine()",
            "private void rescanAndLoadEnabledLocked()", "private void unlockLifecycleMutation()", "private void markUnloadPending()",
            "private void enqueuePendingUnload()", "private void unloadAll()", "private void unloadAllPending()", "private void unloadAllLocked()",
        ))
        engine = "\n".join(java_block(engine_source, signature) for signature in (
            "public void runOnEngine(", "public boolean isStarted()", "public void ensureStarted(",
        ))
        harness = r'''
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.ReentrantLock;

public class WarmModeWorkerFixture {
    static final Thread MAIN=Thread.currentThread();
    static final BlockingQueue<Runnable> mainPosts=new LinkedBlockingQueue<>();
    static class AndroidUtilities {static void runOnUIThread(Runnable job){mainPosts.add(job);}}
    static class Context {}
    static class AndroidPlatform {AndroidPlatform(Context c){}}
    static class PyObject {void callAttr(String key,Object...values){}}
    static class Python {
        static boolean isStarted(){return true;}static void start(AndroidPlatform p){}
        static Python getInstance(){return new Python();}PyObject getModule(String n){return new PyObject();}
    }
    static class PythonThreadState {static void pinCurrentThread(){}}
    static class FileLog {static void d(String s){}static void e(String s,Throwable t){throw new AssertionError(s,t);}}
    static class PluginSinkGate {static boolean refuseFromPlugin(String what,boolean trusted){return false;}}
    static class PluginGrantStore {static void warmUp(){expect(Thread.currentThread()!=MAIN,"grant warmup on UI");}}
    static class PluginsConstants {
        static final String KEY_ENGINE_ENABLED="engine",KEY_SAFE_MODE="safe",KEY_NATIVE_HOOKS_BROKEN="broken",KEY_NATIVE_HOOKS_BROKEN_STAMP="stamp",KEY_NATIVE_HOOKS_STRIKES="strikes",EVENT_APP_START="start";
    }
    static class SharedPreferences {
        final Map<String,Boolean> values=new ConcurrentHashMap<>();
        boolean getBoolean(String k,boolean fallback){return values.getOrDefault(k,fallback);}
        SharedPreferences edit(){return this;}SharedPreferences putBoolean(String k,boolean v){values.put(k,v);return this;}
        SharedPreferences remove(String k){values.remove(k);return this;}void apply(){}
    }
    static class Plugin {String id="demo";boolean enabled=true,loaded=true;String loadError;}
    static void expect(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    // Benign SDK-shaped callback: plugin on_load/on_unload posts to main and
    // waits for the main callback, which must be possible during a toggle.
    static void awaitMain(String phase){
        expect(Thread.currentThread()!=MAIN,phase+" entered inline on UI");
        CountDownLatch callback=new CountDownLatch(1);AndroidUtilities.runOnUIThread(callback::countDown);
        try{expect(callback.await(5,TimeUnit.SECONDS),phase+" could not get main callback");}
        catch(InterruptedException e){throw new AssertionError(e);}
    }
    static class PythonPluginsEngine {
        static final PythonPluginsEngine INSTANCE=new PythonPluginsEngine();static PythonPluginsEngine getInstance(){return INSTANCE;}
        final ExecutorService executor=Executors.newSingleThreadExecutor();
        volatile boolean started=true,startFailed;PyObject loader=new PyObject();
        interface StartCallback {void onStarted(boolean ok);}
        int unloads;
        void unload(Plugin p){expect(!PluginsController.INSTANCE.isRuntimeDispatchAllowed(),"unload reopened runtime fence");awaitMain("on_unload");unloads++;p.loaded=false;}
        // ENGINE
    }
    static class PluginsController {
        static final PluginsController INSTANCE=new PluginsController();static PluginsController getInstance(){return INSTANCE;}
        final SharedPreferences preferences=new SharedPreferences();final Context appContext=new Context();boolean initialized=true;
        volatile boolean replacementRecoveryPending,replacementRecoveryBlocked,unloadPending,unloadingAll,rescanLoadPending;
        volatile String replacingPluginId;final ReentrantLock lifecycleMutation=new ReentrantLock();final Object runtimeModeMonitor=new Object();
        final AtomicBoolean rescanLoadQueued=new AtomicBoolean(),unloadQueued=new AtomicBoolean();
        final AtomicLong runtimeDispatchEpoch=new AtomicLong(),runtimeModeEpoch=new AtomicLong(),pendingStartupLoadEpoch=new AtomicLong(-1);
        final Plugin p=new Plugin();int scans,loads,notifications;boolean isDeveloperMode(){return false;}
        final Map<String,Object> sendMessageHooks=new HashMap<>(),requestHooks=new HashMap<>(),requestHooksSubstring=new HashMap<>(),updateHooks=new HashMap<>(),updatesContainerHooks=new HashMap<>(),hookPriorities=new HashMap<>();
        final List<Object> menuItems=new ArrayList<>();
        List<Plugin> getPluginsSnapshot(){return List.of(p);}static List<Plugin> loadOrder(List<Plugin> p){return p;}
        void unregisterPluginHooks(String id){}void invalidateHookTargets(){}
        void rescanPlugins(){expect(Thread.currentThread()!=MAIN,"full digest scan ran on UI");scans++;}
        boolean loadPluginInternal(Plugin p){expect(isRuntimeDispatchAllowed(),"on_load before teardown completed or mode disabled");awaitMain("on_load");loads++;p.loaded=true;return true;}
        void notifyPluginsChanged(){AndroidUtilities.runOnUIThread(()->notifications++);}
        void executeOnAppEvent(String event){}
        void enqueuePendingReloads(){} // no reload requests in this fixture
        void enqueuePendingDisables(){} // no disable requests in this fixture
        // CONTROLLER
    }
    static void drainWorker(PythonPluginsEngine e)throws Exception {
        // A teardown completion may enqueue discovery behind the first barrier.
        for(int i=0;i<3;i++){
            Future<?> barrier=e.executor.submit(()->{});
            while(!barrier.isDone()){
                Runnable job=mainPosts.poll(50,TimeUnit.MILLISECONDS);if(job!=null)job.run();
            }
            barrier.get(5,TimeUnit.SECONDS);
            Runnable job;while((job=mainPosts.poll())!=null)job.run();
        }
    }
    public static void main(String[] args)throws Exception {
        PluginsController c=PluginsController.INSTANCE;PythonPluginsEngine e=PythonPluginsEngine.INSTANCE;
        c.preferences.values.put("engine",true);
        try {
            // Actual ensureStarted already-started path invokes callback right here.
            boolean[] inline={false};e.ensureStarted(c.appContext,ok->{inline[0]=ok&&Thread.currentThread()==MAIN;});
            expect(inline[0],"fixture did not exercise warm inline callback");
            CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
            e.executor.execute(()->{entered.countDown();try{release.await();}catch(InterruptedException ex){throw new AssertionError(ex);}});
            expect(entered.await(5,TimeUnit.SECONDS),"worker not blocked");
            try {
                c.setEngineEnabled(false);
                expect(!c.isEngineEnabled()&&!c.isRuntimeDispatchAllowed()&&c.unloadPending&&e.unloads==0,"OFF delayed fence or executed lifecycle inline");
                c.setEngineEnabled(true);c.rescanAndLoadEnabled();c.rescanAndLoadEnabled();
                expect(c.isEngineEnabled()&&!c.isRuntimeDispatchAllowed()&&c.rescanLoadPending&&c.scans==0&&c.loads==0,"warm ON executed inline or reopened old callbacks");
            }finally{release.countDown();}
            drainWorker(e);
            expect(c.isRuntimeDispatchAllowed()&&c.p.loaded&&e.unloads==1&&c.scans==1&&c.loads==1&&c.notifications>=4,"queued warm mode lifecycle did not execute exactly once and notify");
            c.setEngineEnabled(false);drainWorker(e);expect(!c.p.loaded&&!c.isRuntimeDispatchAllowed()&&e.unloads==2,"warm OFF did not finish cleanup");
            c.setEngineEnabled(true);drainWorker(e);expect(c.p.loaded&&c.scans==2&&c.loads==2,"warm enable deadlocked or missed scan");
            // Safe mode discovery still happens, but never enters plugin load.
            c.restart(true);drainWorker(e);expect(c.isSafeMode()&&!c.p.loaded&&e.unloads==3,"safe restart failed to unload or executed plugin");
            c.restart(false);drainWorker(e);expect(!c.isSafeMode()&&c.p.loaded&&c.loads==3&&c.scans==3,"safe-mode exit failed async reload");
        }finally{e.executor.shutdownNow();}
    }
}
'''.replace("// CONTROLLER", controller).replace("// ENGINE", engine)
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / "WarmModeWorkerFixture.java"
            path.write_text(harness, encoding="utf-8")
            subprocess.run(["java", "-ea", str(path)], check=True, timeout=30)
