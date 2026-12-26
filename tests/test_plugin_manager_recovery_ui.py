"""Exercise exact controller and manager UI methods around startup/rollback races."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

PLUGINS = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginManagerRecoveryUi(unittest.TestCase):
    def test_recovery_rendering_observer_stale_bound_click_and_busy_pin(self):
        controller = (PLUGINS / "PluginsController.java").read_text()
        activity = (PLUGINS / "ui/PluginsActivity.java").read_text()
        info = (PLUGINS / "ui/PluginsInfoActivity.java").read_text()
        methods = "\n".join(java_block(controller, signature) for signature in (
            "public boolean isReplacementRecoveryUnavailable()",
            "public boolean isReplacementRecoveryPending()",
            "public boolean isEngineRequested()",
            "public boolean isEngineEnabled()",
            "public boolean isRuntimeDispatchAllowed()",
            "public boolean isRuntimeDispatchAllowed(long epoch)", "private void advanceRuntimeModeEpoch()",
            "public void setEngineEnabled(boolean enabled)",
            "public static boolean isPluginPinned(String id)",
            "public static void setPluginPinned(String id, boolean pinned)",
            "public boolean trySetPluginPinned(String id, boolean pinned)",
            "private static boolean isMetadataIdentity(",
            "public void rescanAndLoadEnabled()", "private void enqueuePendingRescan()",
            "private void rescanAndLoadEnabledOnEngine()", "private void rescanAndLoadEnabledLocked()",
            "private void markUnloadPending()", "private void enqueuePendingUnload()", "private void unloadAllPending()",
            "private void unlockLifecycleMutation()",
        ))
        ui = "\n".join(java_block(activity, signature) for signature in (
            "public boolean onFragmentCreate()", "public void onFragmentDestroy()", "private void discardPendingBackupRestore()",
            "public void didReceivedNotification(int id, int account, Object... args)",
            "private boolean addEngineToggleRow(", "private void toggleEngine(",
            "private void togglePluginPin(",
        ))
        info_ui = "\n".join(java_block(info, signature) for signature in (
            "public boolean onFragmentCreate()", "public void onFragmentDestroy()",
            "public void didReceivedNotification(int id, int account, Object... args)",
            "private void fillItems(", "private boolean matchesCheckedSetting(", "private void onItemClick(",
        )).replace("app.exteraless.plugins.xposed.XposedHooks", "XposedHooks")
        harness = r'''
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.ReentrantLock;

public class ManagerRecoveryUiTest {
    static class PluginsConstants {
        static final String KEY_ENGINE_ENABLED="engine", KEY_NATIVE_HOOKS_BROKEN="broken", KEY_NATIVE_HOOKS_BROKEN_STAMP="stamp", KEY_NATIVE_HOOKS_STRIKES="strikes", SDK_VERSION="1.4",EVENT_APP_START="start";
    }
    static class SharedPreferences {
        final Map<String,Boolean> values=new HashMap<>(); int engineWrites;
        boolean getBoolean(String key,boolean fallback){return values.getOrDefault(key,fallback);}
        SharedPreferences edit(){return this;}
        SharedPreferences putBoolean(String key,boolean value){if(key.equals("engine")) engineWrites++;values.put(key,value);return this;}
        SharedPreferences remove(String key){values.remove(key);return this;}
        void apply(){}
    }
    static class PluginSinkGate { static boolean refuseFromPlugin(String action, boolean trusted){return false;} }
    static class FileLog {static void d(String text){} static void e(String text,Throwable t){} }
    static class PluginGrantStore {static void warmUp(){}}
    static class NotificationCenter {
        static final int pluginsUpdated=11; static final NotificationCenter GLOBAL=new NotificationCenter();
        interface NotificationCenterDelegate { void didReceivedNotification(int id,int account,Object...args); }
        final Set<NotificationCenterDelegate> observers=new HashSet<>();
        static NotificationCenter getGlobalInstance(){return GLOBAL;}
        void addObserver(NotificationCenterDelegate o,int id){observers.add(o);}
        void removeObserver(NotificationCenterDelegate o,int id){observers.remove(o);}
        void post(){for(var o:new ArrayList<>(observers))o.didReceivedNotification(pluginsUpdated,-1);}
    }
    static class PythonPluginsEngine {
        static final PythonPluginsEngine INSTANCE=new PythonPluginsEngine();
        static PythonPluginsEngine getInstance(){return INSTANCE;}
        interface Callback {void onStarted(boolean ok);}
        Callback pending; Runnable deferred;
        void ensureStarted(Object context,Callback cb){pending=cb;}
        void complete(boolean ok){Callback cb=pending;pending=null;cb.onStarted(ok);}
        void runOnEngine(Runnable job){if(deferred!=null)throw new AssertionError("duplicate deferred scan");deferred=job;}
        void completeDeferred(){Runnable job=deferred;deferred=null;job.run();}
    }
    static class PluginsController {
        static final java.util.regex.Pattern PLUGIN_ID=java.util.regex.Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,31}$");
        static final PluginsController INSTANCE=new PluginsController();
        static PluginsController getInstance(){return INSTANCE;}
        SharedPreferences preferences=new SharedPreferences();
        boolean replacementRecoveryPending=true,replacementRecoveryBlocked,initialized=true,rescanLoadPending,unloadPending,unloadingAll;
        final Object runtimeModeMonitor=new Object();
        final java.util.concurrent.atomic.AtomicBoolean unloadQueued=new java.util.concurrent.atomic.AtomicBoolean(),rescanLoadQueued=new java.util.concurrent.atomic.AtomicBoolean();
        final java.util.concurrent.atomic.AtomicLong runtimeDispatchEpoch=new java.util.concurrent.atomic.AtomicLong(),runtimeModeEpoch=new java.util.concurrent.atomic.AtomicLong(),pendingStartupLoadEpoch=new java.util.concurrent.atomic.AtomicLong(-1);
        boolean safe,developer,compact,compatibility,unsafe;
        String replacingPluginId; final ReentrantLock lifecycleMutation=new ReentrantLock();
        Object appContext=this; int notifications,scans,loads,unloads,settingsWrites;
        final Plugin installed=new Plugin();
        boolean isSafeMode(){return safe;} void setSafeMode(boolean v){safe=v;settingsWrites++;}
        boolean isDeveloperMode(){return developer;} void setDeveloperMode(boolean v){developer=v;settingsWrites++;}
        boolean isCompactView(){return compact;} void setCompactView(boolean v){compact=v;settingsWrites++;}
        boolean isCompatibilityMode(){return compatibility;} void setCompatibilityMode(boolean v){compatibility=v;settingsWrites++;}
        boolean isUnsafeMode(){return unsafe;} void setUnsafeMode(boolean v){unsafe=v;settingsWrites++;}
        void notifyPluginsChanged(){notifications++;NotificationCenter.GLOBAL.post();}
        void unloadAllLocked(){unloads++;installed.loaded=false;}
        void executeOnAppEvent(String event){}
        void rescanPlugins(){scans++;}
        List<Plugin> getPluginsSnapshot(){return List.of(installed);}
        static List<Plugin> loadOrder(List<Plugin> plugins){return plugins;}
        boolean loadPluginInternal(Plugin p){if(!isEngineEnabled()||isSafeMode())return false;loads++;p.loaded=true;return true;}
        void enqueuePendingReloads(){} // no reload requests in this fixture
        void enqueuePendingDisables(){} // no disable requests in this fixture
        // CONTROLLER
    }
    static class R {
        static class string {
            static final int EnablePluginsEngine=1,PluginsRecoveryInProgress=2,PluginsRecoveryRequired=3,
                         PluginsOperationBusy=4,PluginsPinned=5,PluginsUnpinned=6,
                         PluginsRetryHooks=7,PluginsHooksBrokenInfo=8,Settings=9,PluginsDeveloperMode=10,
                         PluginsCompactView=11,PluginsCompatibilityMode=12,PluginsCompatibilityModeInfo=13,
                         PluginsSafeMode=14,PluginsSafeModeSummary=15,PluginsUnsafeMode=16,PluginsUnsafeModeInfo=17,
                         PluginsUnsafeModeSummary=18,PluginsPythonSdk=19,PluginsInstallFromFile=20,
                         PluginsPythonSdkInfo=21,PluginsLinks=22,PluginsDocumentation=23,PluginsPoweredBy=24,RestartRequired=25;
        }
        static class drawable {static final int msg_retry=1,msg_settings=2,msg_topics=3,msg_link2=4,msg_secret=5,msg_warning=6,msg_add=7,menu_intro=8;}
        static class raw {static final int ic_pin=1,ic_unpin=2,contact_check=3;}
    }
    static int getString(int resource){return resource;}
    static class UItem {
        int id,text; boolean checked,enabled=true;
        UItem setEnabled(boolean enabled){this.enabled=enabled;return this;}
        UItem setChecked(boolean checked){this.checked=checked;return this;}
        UItem setMultiline(boolean v){return this;} UItem setValue(Object v){return this;}
        UItem red(){return this;} UItem accent(){return this;} UItem setIcon(int icon){return this;}
        static UItem asShadow(int text){UItem item=new UItem();item.text=text;return item;}
        static UItem asHeader(Object text){return new UItem();}
        static UItem asButton(int id,int text){UItem item=new UItem();item.id=id;item.text=text;return item;}
        static UItem asButton(int id,int icon,int text){return asButton(id,text);}
    }
    static class PluginUiItem {
        static UItem engineToggle(int id,int text,boolean checked){UItem item=new UItem();item.id=id;item.text=text;item.checked=checked;return item;}
        static UItem check(int id,int text,int icon){return engineToggle(id,text,false);}
    }
    static class View {boolean enabled;View(boolean enabled){this.enabled=enabled;}boolean isEnabled(){return enabled;}}
    static class TextCheckCell extends View {boolean checked;int itemId;TextCheckCell(boolean enabled,boolean checked){this(enabled,checked,-1);}TextCheckCell(boolean enabled,boolean checked,int id){super(enabled);this.checked=checked;itemId=id;}boolean isChecked(){return checked;}}
    static class Plugin {String id="demo",loadError;boolean enabled=true,loaded;}
    static class BaseFragment {
        boolean isFinished,paused; Object fragmentView;
        public boolean onFragmentCreate(){return true;}
        public void onFragmentDestroy(){isFinished=true;}
        boolean isPaused(){return paused;}
        Object getContext(){return this;}
    }
    static class BulletinFactory {
        static int success,error,last;
        static BulletinFactory of(Object manager){return new BulletinFactory();}
        BulletinFactory createErrorBulletin(int text){error++;last=text;return this;}
        BulletinFactory createSimpleBulletin(int icon,int text){success++;last=text;return this;}
        void show(){}
    }
    static class UniversalAdapter {int updates;void update(boolean animated){updates++;}}
    static class UniversalRecyclerView {final UniversalAdapter adapter=new UniversalAdapter();}
    static class XposedHooks {static boolean isNativeHooksBroken(){return true;}static void resetNativeHooksBroken(){}}
    static class PluginsActivity {static int picker;static void openPluginPicker(Object activity){picker++;}}
    static class Info extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
        static final int ID_DEVELOPER_MODE=1,ID_COMPACT_VIEW=2,ID_COMPATIBILITY=3,ID_SAFE_MODE=4,ID_SDK_VERSION=5,
                         ID_INSTALL_FROM_FILE=6,ID_DOCUMENTATION=7,ID_UNSAFE_MODE=9,ID_RETRY_HOOKS=10;
        static final String DOCS_URL="docs";
        UniversalRecyclerView listView;
        int confirms, urls;
        void confirmUnsafeMode(){confirms++;} void openUrl(String url){urls++;}
        // INFO
        UItem row(int id){ArrayList<UItem> rows=new ArrayList<>();fillItems(rows,listView.adapter);return rows.stream().filter(r->r.id==id).findFirst().orElseThrow();}
        void tap(UItem item, View view){onItemClick(item,view,0,0,0);}
    }
    static class AlertDialog {boolean isShowing(){return false;}void dismiss(){}}
    static class PluginsBackup {
        static class ImportResult {}
        static class RestoreSession {int discarded;void discard(){discarded++;}}
    }
    static class Manager extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
        static final int ID_ENGINE_TOGGLE=-1;
        int backupImportGeneration;
        PluginsBackup.RestoreSession pendingBackupRestore;
        PluginsBackup.ImportResult pendingBackupResult;
        AlertDialog backupConfirmationDialog;
        int pendingBackupError;
        boolean resumeBackupConfirmation;
        final Map<String,Object> pendingPluginDisables=new HashMap<>();
        Object listView;
        int refreshed,updated,notices,visibleScans;
        void refreshPlugins(){refreshed++;visibleScans=PluginsController.INSTANCE.scans;}
        void updateRows(){updated++;}
        void showWatchdogNotices(){notices++;}
        // UI
        ArrayList<UItem> rows(){ArrayList<UItem> rows=new ArrayList<>(); addEngineToggleRow(rows,PluginsController.INSTANCE);return rows;}
    }
    static void expect(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    public static void main(String[] args) throws Exception {
        PluginsController c=PluginsController.INSTANCE;Manager m=new Manager();
        c.preferences.values.put("engine",true);m.onFragmentCreate();
        Info info=new Info();info.onFragmentCreate();
        c.notifyPluginsChanged();expect(m.refreshed==0,"observer used uncreated view");
        m.fragmentView=new Object();m.listView=new Object();
        info.fragmentView=new Object();info.listView=new UniversalRecyclerView();
        UItem pendingSafe=info.row(Info.ID_SAFE_MODE);
        expect(!pendingSafe.enabled&&!pendingSafe.checked&&!info.row(Info.ID_DEVELOPER_MODE).enabled
                &&!info.row(Info.ID_INSTALL_FROM_FILE).enabled&&info.row(Info.ID_DOCUMENTATION).enabled,"info did not distinguish recovery-dependent controls");
        info.tap(pendingSafe,new TextCheckCell(false,false,Info.ID_SAFE_MODE));
        expect(c.settingsWrites==0,"safe-mode preference changed during recovery");
        var pending=m.rows();
        expect(pending.size()==2&&pending.get(0).checked&&!pending.get(0).enabled&&pending.get(1).text==R.string.PluginsRecoveryInProgress,"pending startup lied about saved engine flag or enabled toggle");
        m.toggleEngine(pending.get(0),new TextCheckCell(false,true));expect(c.preferences.engineWrites==0,"pending tap wrote preference");
        c.safe=true; // watchdog's settled automatic recovery decision
        c.replacementRecoveryPending=false;int refresh=m.refreshed,infoUpdates=info.listView.adapter.updates;c.notifyPluginsChanged();
        expect(m.refreshed==refresh+1&&m.rows().size()==1&&m.rows().get(0).checked&&m.rows().get(0).enabled,"manager missed gate-ready notification");
        UItem currentSafe=info.row(Info.ID_SAFE_MODE);
        expect(info.listView.adapter.updates==infoUpdates+1&&currentSafe.checked&&currentSafe.enabled&&!info.row(Info.ID_UNSAFE_MODE).enabled,"info missed settled safe-mode notification");
        info.tap(currentSafe,new TextCheckCell(true,false,Info.ID_SAFE_MODE));
        info.tap(currentSafe,new TextCheckCell(true,true,Info.ID_COMPATIBILITY));
        info.tap(PluginUiItem.engineToggle(Info.ID_SAFE_MODE,0,false),new TextCheckCell(true,false,Info.ID_SAFE_MODE));
        expect(c.safe&&c.settingsWrites==0,"stale info toggle undid watchdog Safe Mode");
        info.tap(currentSafe,new TextCheckCell(true,true,Info.ID_SAFE_MODE));
        expect(!c.safe&&c.settingsWrites==1,"genuine Safe Mode toggle did not apply");
        UItem current=m.rows().get(0);
        UItem oldOff=PluginUiItem.engineToggle(Manager.ID_ENGINE_TOGGLE,R.string.EnablePluginsEngine,false);
        m.toggleEngine(oldOff,new TextCheckCell(true,false));
        m.toggleEngine(current,new TextCheckCell(true,false));
        m.toggleEngine(current,new TextCheckCell(false,true));
        expect(c.preferences.engineWrites==0&&c.isEngineEnabled(),"stale item, stale bound cell or disabled cell flipped true engine off");
        m.toggleEngine(current,new TextCheckCell(true,true));
        expect(c.preferences.engineWrites==1&&!c.isEngineEnabled()&&c.unloads==0&&c.unloadPending,"real On click did not immediately disable or ran teardown inline");
        PythonPluginsEngine.INSTANCE.completeDeferred();
        expect(c.unloads==1&&!c.unloadPending,"queued master teardown did not complete");
        expect(info.row(Info.ID_SAFE_MODE).enabled&&!info.row(Info.ID_DEVELOPER_MODE).enabled,"master-off Safe Mode edit no longer available or developer enabled");
        info.tap(PluginUiItem.engineToggle(Info.ID_DEVELOPER_MODE,0,false),new TextCheckCell(true,false,Info.ID_DEVELOPER_MODE));
        expect(!c.developer&&c.settingsWrites==1,"stale developer row changed preference with master off");
        var offSafe=info.row(Info.ID_SAFE_MODE);info.tap(offSafe,new TextCheckCell(true,false,Info.ID_SAFE_MODE));
        expect(c.safe&&c.settingsWrites==2,"master-off ordinary Safe Mode edit broken");
        c.safe=false;
        m.toggleEngine(m.rows().get(0),new TextCheckCell(true,false));
        expect(c.preferences.engineWrites==2&&c.isEngineEnabled()&&c.scans==0,"real Off click did not request startup");
        PythonPluginsEngine.INSTANCE.complete(true);
        expect(c.scans==0&&PythonPluginsEngine.INSTANCE.deferred!=null,"started callback ran discovery inline");
        PythonPluginsEngine.INSTANCE.completeDeferred();
        expect(c.scans==1&&m.visibleScans==1,"manager missed asynchronous scan completion");
        // Actual deferred scheduling must discover rows even in watchdog Safe Mode,
        // never execute an eligible plugin, and notify only after the actual scan.
        int notices=c.notifications,loads=c.loads;c.safe=true;c.installed.loaded=false;
        c.lifecycleMutation.lock();c.replacingPluginId="demo";c.rescanAndLoadEnabled();
        expect(c.rescanLoadPending&&c.notifications==notices,"deferred scan falsely notified completion");
        c.replacingPluginId=null;c.unlockLifecycleMutation();
        expect(PythonPluginsEngine.INSTANCE.deferred!=null&&c.scans==1&&c.notifications==notices,"safe mode stranded deferred discovery");
        PythonPluginsEngine.INSTANCE.completeDeferred();
        expect(!c.rescanLoadPending&&c.scans==2&&m.visibleScans==2&&c.loads==loads,"safe-mode discovery either executed plugin or failed to populate rows");
        c.safe=false;
        // An unavailable or master-off engine cannot enqueue a deferred scan.
        for(boolean blocked : new boolean[]{false,true}) {
            c.preferences.values.put("engine",blocked);c.replacementRecoveryBlocked=blocked;c.rescanLoadPending=true;
            c.lifecycleMutation.lock();c.unlockLifecycleMutation();
            expect(PythonPluginsEngine.INSTANCE.deferred==null,"master/recovery gate allowed deferred scan");
            c.replacementRecoveryBlocked=false;c.rescanLoadPending=false;
        }
        c.preferences.values.put("engine",true);
        // Active replacement recovery, including calls via the old void SDK API.
        // Clear the earlier successful Safe Mode restart bulletins in this fixture.
        BulletinFactory.success=BulletinFactory.error=BulletinFactory.last=0;
        Plugin plugin=new Plugin();c.replacementRecoveryPending=true;m.togglePluginPin(plugin);
        expect(!c.isPluginPinned(plugin.id)&&BulletinFactory.success==0&&BulletinFactory.last==R.string.PluginsRecoveryRequired,"recovery pin falsely accepted");
        c.replacementRecoveryPending=false;c.replacementRecoveryBlocked=true;
        var blocked=m.rows();expect(!blocked.get(0).enabled&&blocked.get(1).text==R.string.PluginsRecoveryRequired,"blocked recovery not shown");
        expect(!info.row(Info.ID_SAFE_MODE).enabled&&!info.row(Info.ID_RETRY_HOOKS).enabled&&!info.row(Info.ID_INSTALL_FROM_FILE).enabled,"blocked info controls still enabled");
        info.tap(PluginUiItem.engineToggle(Info.ID_SAFE_MODE,0,false),new TextCheckCell(true,false,Info.ID_SAFE_MODE));
        expect(!c.safe&&c.settingsWrites==2,"blocked recovery stale Safe Mode tap persisted");
        c.setPluginPinned(plugin.id,true);expect(!c.isPluginPinned(plugin.id),"old void SDK pin bypassed recovery gate");
        c.replacementRecoveryBlocked=false;
        CountDownLatch locked=new CountDownLatch(1),release=new CountDownLatch(1);
        Thread worker=new Thread(()->{c.lifecycleMutation.lock();try{locked.countDown();release.await();}catch(InterruptedException e){throw new RuntimeException(e);}finally{c.lifecycleMutation.unlock();}});
        worker.start();locked.await();
        try {
            m.togglePluginPin(plugin);
            expect(!c.isPluginPinned(plugin.id)&&BulletinFactory.success==0&&BulletinFactory.last==R.string.PluginsOperationBusy,"unrelated busy user pin falsely succeeded");
        } finally {release.countDown();worker.join();}
        // Candidate same-thread SDK cannot mutate the journaled pin; successful uninstall
        // may still clear a pin reentrantly after no replacement owns the state.
        c.lifecycleMutation.lock();
        try {
            c.replacingPluginId="demo";c.setPluginPinned(plugin.id,true);
            expect(!c.isPluginPinned(plugin.id)&&c.lifecycleMutation.isHeldByCurrentThread(),"reentrant replacement pin bypass");
            c.replacingPluginId=null;c.setPluginPinned(plugin.id,true);
            expect(c.isPluginPinned(plugin.id)&&c.lifecycleMutation.isHeldByCurrentThread(),"reentrant ordinary setter broken");
            c.setPluginPinned(plugin.id,false);
            expect(!c.isPluginPinned(plugin.id),"reentrant uninstall clear broken");
        } finally {c.lifecycleMutation.unlock();}
        m.togglePluginPin(plugin);expect(c.isPluginPinned(plugin.id)&&BulletinFactory.success==1,"accepted pin not reflected");
        m.togglePluginPin(plugin);expect(!c.isPluginPinned(plugin.id)&&BulletinFactory.success==2,"accepted unpin not reflected");
        PluginsBackup.RestoreSession pendingBackup=new PluginsBackup.RestoreSession();m.pendingBackupRestore=pendingBackup;
        m.pendingPluginDisables.put("demo",new Object());
        refresh=m.refreshed;infoUpdates=info.listView.adapter.updates;m.onFragmentDestroy();info.onFragmentDestroy();c.notifyPluginsChanged();
        expect(pendingBackup.discarded==1&&m.pendingBackupRestore==null&&m.backupImportGeneration==1,"destroyed backup confirmation retained staging or generation");
        expect(m.pendingPluginDisables.isEmpty(),"destroyed screen retained pending disable tokens");
        expect(m.refreshed==refresh&&info.listView.adapter.updates==infoUpdates&&NotificationCenter.GLOBAL.observers.isEmpty(),"destroyed screen observer leaked");
    }
}
'''.replace("// CONTROLLER", methods).replace("// UI", ui).replace("// INFO", info_ui)
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / "ManagerRecoveryUiTest.java"
            path.write_text(harness, encoding="utf-8")
            subprocess.run(["java", "-ea", str(path)], check=True)
