"""Actual controller/engine/UI method bodies: OFF, bridge result and stale editor."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

from java_source import java_block

PLUGINS = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"


def methods(path, *signatures):
    source = (PLUGINS / path).read_text()
    return "\n".join(java_block(source, sig) for sig in signatures)


@unittest.skipUnless(shutil.which("java"), "JDK required")
class SettingsAcceptance(unittest.TestCase):
    def test_owner_off_bridge_ack_and_retained_settings(self):
        controller = methods("PluginsController.java",
            "public static final class SettingsAdmission",
            "public SettingsAdmission capturePluginSettingsAdmission(",
            "public boolean isPluginSettingsAdmissionCurrent(", "private boolean isSettingsSourceCommitted(",
            "public boolean tryNotifySettingChangedFromUi(",
            "public SettingEditResult notifyBoundSettingChangedFromUi(",
            "public void notifySettingChanged(",
            "public void setPluginSettingJson(",
            "boolean setPluginSettingJsonChecked(", "boolean writePluginSettingsJsonChecked(",
            "private boolean commitPluginSettingsChecked(",
        ).replace("com.chaquo.python.PyObject", "PyObject")
        controller += "\n" + next(line for line in (PLUGINS / "PluginsController.java").read_text().splitlines()
                                    if "public enum SettingEditResult" in line)
        engine = methods("PythonPluginsEngine.java",
            "public void notifySettingChanged(", "boolean tryNotifySettingChanged(",
            "public String getSettingsJson(", "private void dropSettingsJson(",
            "private boolean isSettingsRuntimeCurrent(", "void publishDeveloperSettingsRuntime(",
            "static final class SettingsRuntime", "SettingsRuntime getSettingsRuntime(",
            "private void retireSettingsRuntime(", "private void publishSettingsRuntime(", "private void rememberInstance(",
            "private void callSimple(", "private PyObject callHook(",
            "private PyObject callHookAtEpoch(", "private static boolean hasHookPermission(")
        bridge = methods("PythonBridge.java", "public static void setSetting(",
                         "public static boolean setSettingChecked(", "public static boolean writeSettingsChecked(")
        # Observer and editor code need Android's JSON for the actual row
        # model. Extract it alongside the real controller/engine methods.
        jar = os.environ.get("MATERIALLESS_ORG_JSON_JAR")
        if not jar or not Path(jar).is_file():
            self.skipTest("org.json jar required for standalone UI fixture")
        activity = methods("ui/PluginSettingsActivity.java",
            "public boolean onFragmentCreate()", "public void onFragmentDestroy()",
            "public void didReceivedNotification(", "private void clearRetiredRows()",
            "private void reloadRows()", "private boolean applySettingFromUi(",
        )
        source = r'''
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;
import org.json.*;

public class SettingsAcceptanceFixture {
    static void expect(boolean ok, String why){ if(!ok) throw new AssertionError(why); }
    static class org {static class telegram {static class ui {static class Wallet {
        static class WalletPluginFreeze { static boolean frozen; static boolean isFrozen(){return frozen;} }
    }}}}
    static class android {static class os {static class SystemClock {static long elapsedRealtime(){return 100;}}}}
    static class InstallationTrial {final String id;InstallationTrial(String id){this.id=id;}}
    static class Plugin { boolean enabled=true, loaded=true; }
    static class PyObject {
        final Object value; PyObject(Object value){this.value=value;}
        <T>T toJava(Class<T> type){return type.cast(value);}
    }
    static class PluginPermissions {static boolean has(String id,String perm){return true;}}
    static class PluginSinkGate {
        static boolean refuseForeign(String id,String what){return false;}
        static boolean refuseFromPlugin(String what,boolean allow){return false;}
    }
    static class PluginRuntime {static String enter(String id){return null;} static void exit(String old){}}
    static class PluginsWatchdog {
        int enters,exits,errors;
        void notePluginEnter(String id){enters++;}
        void notePluginExit(String id){exits++;}
        void handlePluginError(String id,Throwable t){errors++;}
    }
    static class FileLog {static void e(Object... args){}}
    static class SharedPreferences {
        int commits,applies; boolean ok=true; String raw;
        final Map<String,String> values=new HashMap<>();
        Editor edit(){return new Editor();}
        class Editor {
            String next;
            boolean cleared;
            final Map<String,String> writes=new HashMap<>();
            Editor putString(String key,String value){writes.put(key,value);next=value;return this;}
            Editor clear(){cleared=true;next=null;return this;}
            void update(){if(cleared)values.clear();values.putAll(writes);raw=next;}
            boolean commit(){commits++;update();return ok;}
            void apply(){applies++;update();}
        }
    }
    static class PluginsController {
        static final PluginsController instance=new PluginsController();
        static PluginsController getInstance(){return instance;}
        volatile long epoch=1,ownerFloor=1;
        volatile boolean ownerOn=true,globalOn=true;
        boolean recovery,busy;
        Plugin plugin=new Plugin();
        String replacingPluginId;
        InstallationTrial installationTrial;
        final Object appContext=new Object(), replacementSettingsMonitor=new Object();
        final ReentrantLock lifecycleMutation=new ReentrantLock();
        final SharedPreferences prefs=new SharedPreferences();
        final PluginsWatchdog watchdog=new PluginsWatchdog();
        int listeners;
        Plugin getPlugin(String id){return "alpha".equals(id)?plugin:null;}
        long runtimeDispatchEpoch(){return epoch;}
        boolean isPluginRuntimeDispatchAllowed(String id,long seen){
            return ownerOn && globalOn && !recovery && seen>=ownerFloor && seen<=epoch;
        }
        boolean isPluginSettingsMutationAvailable(String id){return !busy;}
        void requireSettingsMutation(String id){if(busy)throw new IllegalStateException();}
        void unlockLifecycleMutation(){lifecycleMutation.unlock();}
        SharedPreferences pluginPrefs(String id){return prefs;}
        PluginsWatchdog getWatchdog(){return watchdog;}
        void reloadSettingsScreen(String id){}
        void addSettingsReloadListener(String id,Runnable r){listeners++;}
        void removeSettingsReloadListener(String id,Runnable r){listeners--;}
        // CONTROLLER
    }
    static class PythonBridge {
        static PluginsController controller(){return PluginsController.getInstance();}
        // BRIDGE
    }
    static class PythonPluginsEngine {
        static final PythonPluginsEngine instance=new PythonPluginsEngine();
        static PythonPluginsEngine getInstance(){return instance;}
        final Map<String,PyObject> pluginInstances=new ConcurrentHashMap<>();
        final ConcurrentHashMap<String,SettingsRuntime> settingsRuntimes=new ConcurrentHashMap<>();
        boolean started=true;
        final Loader loader=new Loader();
        int invalidations;
        boolean isStarted(){return started;}
        Map<String,PyObject> getPluginInstances(){return pluginInstances;}
        private static final long SETTINGS_JSON_TTL_MS=500;
        private final ConcurrentHashMap<String,Object[]> settingsJsonCache=new ConcurrentHashMap<>();
        void invalidateSettingsMirror(String id){invalidations++;}
        // ENGINE
    }
    static class Loader {
        int invocations;
        boolean reject, fail, retireAfter, replaceDuringSettings, failLoadedProbe;
        PyObject reportedInstance;
        int instanceReads;
        PyObject callAttr(String name,Object... args) {
            invocations++;
            if(name.equals("is_loaded")) {
                if(failLoadedProbe) throw new IllegalStateException("record lookup");
                return new PyObject(reportedInstance!=null);
            }
            if(name.equals("get_plugin_instance")) {
                instanceReads++;
                return reportedInstance;
            }
            if(name.equals("get_settings_json")) {
                var engine=PythonPluginsEngine.instance;
                expect(args[2]==engine.pluginInstances.get("alpha"),"settings fetch has no exact owner");
                if(replaceDuringSettings) {
                    replaceDuringSettings=false;
                    engine.publishSettingsRuntime("alpha",new PyObject("instanceAfterReload"));
                    return new PyObject("[{\"key\":\"retired_key\"}]");
                }
                return new PyObject("[{\"key\":\"fresh_key\"}]");
            }
            if(fail) throw new IllegalStateException("bridge");
            if(name.equals("notify_setting_changed")) return null;  // legacy void route
            expect(name.equals("try_notify_setting_changed"), "wrong bridge route");
            expect(args[3]==PythonPluginsEngine.instance.pluginInstances.get("alpha"),"wrong runtime identity");
            if(reject) return new PyObject(false);
            boolean ok=PythonBridge.setSettingChecked((String)args[0],(String)args[1],(String)args[2],false,(Long)args[4]);
            if(retireAfter){PluginsController.instance.ownerOn=false;PluginsController.instance.ownerFloor=++PluginsController.instance.epoch;}
            return new PyObject(ok);
        }
    }
    static class NotificationCenter {
        interface NotificationCenterDelegate {void didReceivedNotification(int id,int account,Object...args);}
        static final int pluginsUpdated=1;
        static NotificationCenter global=new NotificationCenter();
        static NotificationCenter getGlobalInstance(){return global;}
        final Set<NotificationCenterDelegate> observers=new HashSet<>();
        void addObserver(NotificationCenterDelegate o,int id){observers.add(o);}
        void removeObserver(NotificationCenterDelegate o,int id){observers.remove(o);}
        void fire(){for(var o:new ArrayList<>(observers))o.didReceivedNotification(pluginsUpdated,0);}
    }
    static class Base {
        boolean isFinished;
        Object listView=new Object();
        public boolean onFragmentCreate(){return true;}
        public void onFragmentDestroy(){isFinished=true;}
    }
    static class AlertDialog {boolean showing=true;boolean isShowing(){return showing;}void dismiss(){showing=false;}}
    static class R {static class string {static int PluginsSettingNotConfirmed=1;}}
    static class BulletinFactory {
        static int errors;
        static BulletinFactory of(Object a){return new BulletinFactory();}
        BulletinFactory createErrorBulletin(String s){return this;}
        void show(){errors++;}
    }
    static class Activity extends Base implements NotificationCenter.NotificationCenterDelegate {
        String pluginId="alpha",lastJson,subPageJson,source="[{\"key\":\"flag\"}]";
        PluginsController.SettingsAdmission settingsAdmission;
        AlertDialog settingsEditDialog;
        final ArrayList<JSONObject> rows=new ArrayList<>();
        final IdentityHashMap<Object,JSONObject> rowsByItem=new IdentityHashMap<>();
        int rebuilds,fetches;boolean actualFetch;
        final Runnable reloadListener=this::rebuildFromEngine;
        void rebuildFromEngine(){rebuilds++;reloadRows();}
        void refreshItems(){rebuildFromEngine();}
        String fetchJson(){fetches++;return actualFetch?PythonPluginsEngine.instance.getSettingsJson(pluginId):source;}
        String getString(int id){return "not confirmed";}
        // ACTIVITY
    }
    public static void main(String[] args) throws Exception {
        var c=PluginsController.instance; var e=PythonPluginsEngine.instance;
        e.publishSettingsRuntime("alpha",new PyObject("instance1"));
        expect(c.tryNotifySettingChangedFromUi("alpha","flag","true"),"normal edit not accepted");
        expect(c.prefs.commits==1 && "true".equals(c.prefs.raw),"missing checked commit");
        c.ownerOn=false;
        int calls=e.loader.invocations;
        expect(!c.tryNotifySettingChangedFromUi("alpha","flag","false") && e.loader.invocations==calls,
                "original owner OFF false success");
        PythonBridge.setSetting("alpha","standalone","42",false);
        expect(c.prefs.applies==1 && "42".equals(c.prefs.raw),"standalone void ABI changed");
        c.ownerOn=true;
        c.prefs.ok=false;
        expect(!c.tryNotifySettingChangedFromUi("alpha","flag","false"),"failed commit accepted");
        c.prefs.ok=true;
        expect(PythonBridge.writeSettingsChecked("alpha","{\"flag\":\"true\"}",false,false,c.epoch)
                && c.prefs.values.containsKey("standalone"),"checked merge cleared unrelated settings");
        expect(PythonBridge.writeSettingsChecked("alpha","{\"flag\":\"false\"}",true,false,c.epoch)
                && !c.prefs.values.containsKey("standalone"),"checked replace kept removed keys");
        e.loader.reject=true;
        expect(!c.tryNotifySettingChangedFromUi("alpha","flag","true"),"false bridge result accepted");
        e.loader.reject=false;e.loader.fail=true;
        expect(!c.tryNotifySettingChangedFromUi("alpha","flag","true"),"bridge failure accepted");
        e.loader.fail=false;
        expect(e.getInstance()==e && c.watchdog.enters==c.watchdog.exits,"watchdog entered without exit");
        var old=c.capturePluginSettingsAdmission("alpha");
        e.loader.retireAfter=true;
        expect(c.notifyBoundSettingChangedFromUi(old,"flag","true")==PluginsController.SettingEditResult.NOT_CONFIRMED,"late result from retired owner accepted");
        e.loader.retireAfter=false;c.ownerOn=true;
        expect(c.notifyBoundSettingChangedFromUi(old,"flag","false")==PluginsController.SettingEditResult.NOT_ADMITTED,"old epoch reopened");
        var newToken=c.capturePluginSettingsAdmission("alpha");
        e.publishSettingsRuntime("alpha",new PyObject("instance2"));
        expect(c.notifyBoundSettingChangedFromUi(newToken,"flag","false")==PluginsController.SettingEditResult.NOT_ADMITTED,"same Java row reused old instance");
        c.plugin.loaded=false;
        expect(!c.tryNotifySettingChangedFromUi("alpha","flag","false"),"unloaded row edited");
        c.plugin.loaded=true;
        c.globalOn=false;
        expect(!c.tryNotifySettingChangedFromUi("alpha","flag","false"),"global OFF edited");
        c.globalOn=true;c.recovery=true;
        expect(!c.tryNotifySettingChangedFromUi("alpha","flag","false"),"recovery edited");
        c.recovery=false;
        c.replacingPluginId="beta";
        expect(!c.tryNotifySettingChangedFromUi("alpha","flag","false"),"replacement busy edited");
        c.replacingPluginId="alpha";
        expect(c.capturePluginSettingsAdmission("alpha")==null,"own uncommitted replacement became a settings source");
        c.replacingPluginId=null;
        c.installationTrial=new InstallationTrial("alpha");
        expect(c.capturePluginSettingsAdmission("alpha")==null,"own initial candidate became a settings source");
        c.installationTrial=null;

        Activity a=new Activity();
        expect(a.onFragmentCreate() && c.listeners==1 && NotificationCenter.global.observers.contains(a),"observer not installed");
        a.reloadRows();
        expect(a.rows.size()==1 && a.settingsAdmission!=null,"initial rows");
        var dialogAdmission=a.settingsAdmission;
        a.settingsEditDialog=new AlertDialog();var dialog=a.settingsEditDialog;
        NotificationCenter.global.fire();
        expect(a.rebuilds==0 && dialog.showing,"unrelated update rebuilt settings");
        CountDownLatch locked=new CountDownLatch(1),release=new CountDownLatch(1);
        Thread other=new Thread(()->{
            c.lifecycleMutation.lock();try{locked.countDown();release.await();}
            catch(InterruptedException ex){throw new RuntimeException(ex);}
            finally{c.lifecycleMutation.unlock();}
        });
        other.start();locked.await();
        int fetches=a.fetches;
        try {
            expect(!a.applySettingFromUi(dialogAdmission,"flag","false")
                    && a.fetches==fetches && dialog.showing,"busy edit retriggered create_settings");
        } finally {release.countDown();other.join();}
        c.ownerOn=false;c.ownerFloor=++c.epoch;
        NotificationCenter.global.fire();
        expect(a.rebuilds==1 && a.rows.isEmpty() && a.lastJson==null && !dialog.showing,"owner OFF kept rows/dialog");
        c.ownerOn=true;
        NotificationCenter.global.fire();
        expect(a.rows.size()==1 && a.settingsAdmission!=dialogAdmission,"new owner not rebound");
        expect(!a.applySettingFromUi(dialogAdmission,"flag","true") && BulletinFactory.errors==2,"old dialog succeeded");
        expect(a.applySettingFromUi(a.settingsAdmission,"flag","true"),"fresh editor failed");
        a.onFragmentDestroy();
        int rebuilds=a.rebuilds;
        expect(c.listeners==0 && !NotificationCenter.global.observers.contains(a),"observer leaked");
        NotificationCenter.global.fire();
        expect(a.rebuilds==rebuilds,"destroyed activity rebuilt");

        // Exact old cache regression: ordinary reload during a settings read
        // does not change the dispatch epoch but replaces the Python instance.
        Activity fresh=new Activity();fresh.actualFetch=true;
        e.dropSettingsJson("alpha");
        e.loader.replaceDuringSettings=true;
        fresh.reloadRows();
        expect(fresh.rows.isEmpty()&&fresh.settingsAdmission==null,"retired rows survived fetch");
        fresh.reloadRows();
        expect(fresh.rows.size()==1&&"fresh_key".equals(fresh.rows.get(0).optString("key")),
                "fresh screen accepted retired JSON: "+fresh.lastJson);
        int fetchCalls=e.loader.invocations;
        expect(e.getSettingsJson("alpha").contains("fresh_key")&&e.loader.invocations==fetchCalls,"same-owner cache lost");
        var beforeDeveloper=fresh.settingsAdmission;
        var developerInstance=new PyObject("actualDeveloperInstance");
        e.publishDeveloperSettingsRuntime("alpha",developerInstance);
        expect(!c.isPluginSettingsAdmissionCurrent(beforeDeveloper),"developer reload retained old admission");
        expect(c.capturePluginSettingsAdmission("alpha").runtime.instance==developerInstance,"fresh admission ignored developer record");
        expect(e.getSettingsJson("alpha").contains("fresh_key")&&e.loader.invocations==fetchCalls+1,"developer reload reused cache");
        var singletonBefore=c.capturePluginSettingsAdmission("alpha");
        e.publishSettingsRuntime("alpha",developerInstance); // reused Python singleton, new load publication
        expect(!c.isPluginSettingsAdmissionCurrent(singletonBefore),"same Python singleton reused retired generation");
        expect(e.getSettingsJson("alpha").contains("fresh_key")&&e.loader.invocations==fetchCalls+2,"singleton reload reused schema");
        e.publishDeveloperSettingsRuntime("alpha",null);
        expect(c.capturePluginSettingsAdmission("alpha")==null,"retired developer record retained");
        // New owner admission relies on the actual loader record. A plugin
        // object's valid custom __str__ is not proof of Python None.
        e.loader.reportedInstance=new PyObject("present") {
            @Override public String toString(){return "None";}
        };
        e.rememberInstance("alpha");
        expect(c.capturePluginSettingsAdmission("alpha").runtime.instance==e.loader.reportedInstance,
                "legitimate string None hid its settings");
        e.loader.reportedInstance=new PyObject("present") {
            @Override public String toString(){throw new AssertionError("plugin __str__ entered during publication");}
        };
        e.rememberInstance("alpha");
        expect(c.capturePluginSettingsAdmission("alpha").runtime.instance==e.loader.reportedInstance,
                "throwing __str__ hid its settings");
        int instanceReads=e.loader.instanceReads;
        e.loader.reportedInstance=null;
        e.rememberInstance("alpha");
        expect(c.capturePluginSettingsAdmission("alpha")==null && !e.pluginInstances.containsKey("alpha")
                && e.loader.instanceReads==instanceReads,"absent record retained identity");
        e.loader.reportedInstance=new PyObject("present");
        e.rememberInstance("alpha");
        e.loader.failLoadedProbe=true;
        e.rememberInstance("alpha");
        expect(c.capturePluginSettingsAdmission("alpha")==null,"failed record probe retained admission");
        System.out.println("settings acceptance OK");
    }
}
'''
        source = (source.replace("// CONTROLLER", controller).replace("// ENGINE", engine)
                  .replace("// BRIDGE", bridge).replace("// ACTIVITY", activity))
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "SettingsAcceptanceFixture.java"
            path.write_text(source)
            result = subprocess.run(["java", "-cp", jar, str(path)], text=True,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            self.assertEqual(result.returncode, 0, result.stdout)
            self.assertIn("settings acceptance OK", result.stdout)
