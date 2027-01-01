"""Exercise production dispatch and deferred unload fences without Android/Chaquopy."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

PLUGINS = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginRuntimeDispatchMode(unittest.TestCase):
    def test_deferred_master_off_queued_event_native_and_reenable(self):
        def extract(path, signatures):
            source = (PLUGINS / path).read_text()
            return "\n".join(java_block(source, sig) for sig in signatures)

        controller = extract("PluginsController.java", (
            "public boolean isReplacementRecoveryUnavailable()", "public boolean isEngineRequested()",
            "public boolean isEngineEnabled()", "public boolean isRuntimeDispatchAllowed()", "public long runtimeDispatchEpoch()",
            "public boolean isRuntimeDispatchAllowed(long epoch)", "private void advanceRuntimeModeEpoch()", "public boolean isPluginRuntimeDispatchAllowed(",
            "public boolean isPluginCallbackGenerationCurrent(", "public boolean isPluginDisableUnfinished(",
            "private boolean areHookContributorsCurrent(", "boolean ownsLifecycleMutation()",
            "private boolean isPluginRuntimeEnabled(", "public void setEngineEnabled(",
            "public boolean setPluginEnabled(", "private boolean setPluginEnabledLocked(",
            "public void setPluginEnabled(String id, boolean enabled, Utilities.Callback<String> callback)",
            "private static void deliverToggleResult(", "private void requestPluginDisable(",
            "private void enqueuePendingDisables()", "private void drainPendingDisable()", "private void finishPluginDisable(",
            "private static final class PendingDisable", "private static final class ToggleCompletion",
            "public void rescanAndLoadEnabled()", "private void enqueuePendingRescan()",
            "private void rescanAndLoadEnabledOnEngine()", "private void rescanAndLoadEnabledLocked()",
            "private void unlockLifecycleMutation()", "private void markUnloadPending()", "private void enqueuePendingUnload()",
            "private void unloadAll()", "private void unloadAllPending()", "private void unloadAllLocked()",
            "private static boolean isMetadataIdentity(", "boolean canLoadPlugin(", "public boolean runPluginPolicyMutation(",
            "public enum ReloadResult",
            "public void reloadPluginWithResult(", "private static void deliverReloadResult(",
            "private void enqueuePendingReloads()", "private void drainPendingReload()", "private ReloadResult reloadPluginLocked(",
            "public void executeOnAppEvent(", "public boolean hasSendMessageHooks()", "public boolean hasAnyRequestHooks()",
            "public boolean hasAnyUpdateHooks()", "public boolean hasAnyUpdatesContainerHooks()",
            "public HookResult executeOnSendMessageHook(", "public HookResult executePreRequestHook(",
            "public HookResult executePostRequestHook(", "public HookResult executeOnUpdateHook(",
            "public HookResult executeOnUpdatesHook(", "private boolean invokeMenuCallback(",
        )).replace("com.chaquo.python.PyObject", "PyObject")
        state_source = (PLUGINS / "PluginReplacementState.java").read_text()
        marker = "\n".join(line for line in state_source.splitlines() if "private static final String FORCE_DISABLED_PREFIX" in line or "private static final Object ENABLED_RESTORE_MONITOR" in line)
        state_methods = marker + "\n" + extract("PluginReplacementState.java", (
            "static void recordForcedDisable(", "static boolean isForcedDisabled(",
            "static void finishForcedDisable(", "private static void requireHost(",
            "private static void restoreEnginePreferences(", "private static void preserveForcedDisable(",
            "private static Set<String> engineKeys(", "private static void restore(SharedPreferences",
        ))
        engine = extract("PythonPluginsEngine.java", (
            "boolean unloadForDisable(", "private boolean unloadPluginInternal(",
            "private PyObject callHook(", "private PyObject callHookAtEpoch(", "private static boolean hasHookPermission(", "private static HookResult resultOfAtEpoch(", "private void callSimple(", "public void callAppEvent(",
            "void callAppEvent(String pluginId, String event, long epoch)",
            "public HookResult callSendMessageHook(", "HookResult callSendMessageHook(String pluginId, int account, Object params, long epoch)",
            "public HookResult callPreRequestHook(", "HookResult callPreRequestHook(String pluginId, int account, String requestName, Object request, long epoch)",
            "public HookResult callPostRequestHook(", "HookResult callPostRequestHook(String pluginId, int account, String requestName, Object response, Object error, long epoch)",
            "public HookResult callUpdateHook(", "HookResult callUpdateHook(String pluginId, int account, String updateName, Object update, long epoch)",
            "public HookResult callUpdatesHook(", "HookResult callUpdatesHook(String pluginId, int account, String containerName, Object updates, long epoch)",
        ))
        native = extract("xposed/XposedHooks.java", ("static boolean canDispatch()", "static boolean canDispatch(long epoch)", "static boolean canDispatch(String pluginId, long epoch)", "static long runtimeEpoch()", "static PyResult callPython(",
            "static PyResult callPython(String pluginId, PyObject callable,\n                               XC_MethodHook.MethodHookParam param, HookStats stats, long epoch)",))
        native = native.replace("app.exteraless.plugins.PythonThreadState", "PythonThreadState").replace("app.exteraless.plugins.PluginRuntime", "PluginRuntime")
        before_after = extract("xposed/PyMethodHook.java", ("private Long takeAfterAdmission(", "private void rememberAfterAdmission(", "protected void beforeHookedMethod(", "protected void afterHookedMethod("))
        replacement = extract("xposed/PyMethodReplacement.java", ("protected void beforeHookedMethod(", "private void applyResult(", "private void setNullResult("))
        files = extract("files/FilesControllerJava.java", ("public static boolean dispatchOpen(", "private static String normalizeExt(", "private static boolean isConsumed("))
        intents = extract("intents/IntentsDispatcher.java", ("public static boolean dispatchBefore(Map<String, Object> context)",
            "public static boolean dispatchBefore(Map<String, Object> context, long epoch)", "public static void dispatchAfter(Map<String, Object> context)",
            "public static void dispatchAfter(Map<String, Object> context, long epoch)", "private static boolean isStrictTrue("))
        proxy_construct = extract("utils/ClassProxyFactory.java", ("private static boolean canDispatchProxy(long epoch)", "private static boolean canDispatchProxy(ClassRecord rec, long epoch)", "private static void requireDexBuilderCurrent(", "private static void applyDexMakerHooks(", "public static Object[] preConstruct(", "private static Object ensurePeer(", "private static Object executeMvel("))
        result = (PLUGINS / "HookResult.java").read_text().split(";", 1)[1].replace("public class HookResult", "static class HookResult")
        harness = r'''
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.io.Serializable;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

public class RuntimeDispatchFixture {
    // RESULT
    static class org {
        static class telegram {
            static class ui { static class Wallet { static class WalletPluginFreeze { static boolean isFrozen(){return false;} } } }
            static class messenger { static class SendMessagesHelper { static class SendMessageParams {} } }
            static class tgnet { static class TLObject {} static class TLRPC { static class TL_error {} static class Update {} static class Updates {} } }
        }
    }
    static class PluginsConstants {
        static final String KEY_PLUGIN_ENABLED_PREFIX="enabled_",KEY_ENGINE_ENABLED="engine", KEY_NATIVE_HOOKS_BROKEN="broken", KEY_NATIVE_HOOKS_BROKEN_STAMP="stamp",KEY_NATIVE_HOOKS_STRIKES="strikes",EVENT_APP_PAUSE="pause",EVENT_APP_STOP="stop",EVENT_APP_START="start";
        static final String KEY_PLUGIN_NEW_PREFIX="new_";
    }
    static class JSONObject {
        final Map<String,Object> fields;
        JSONObject(Map<String,Object> fields){this.fields=fields;}
        Iterator<String> keys(){return fields.keySet().iterator();}
        JSONObject getJSONObject(String key){return (JSONObject)fields.get(key);}
        String getString(String key){return (String)fields.get(key);}
        boolean getBoolean(String key){return (Boolean)fields.get(key);}
        int getInt(String key){return (Integer)fields.get(key);}
        double getDouble(String key){return (Double)fields.get(key);}
        JSONArray getJSONArray(String key){return (JSONArray)fields.get(key);}
    }
    static class JSONArray {
        final List<String> items;JSONArray(List<String> items){this.items=items;}
        int length(){return items.size();}String getString(int n){return items.get(n);}
    }
    static class SharedPreferences {
        final Map<String,Object> values=new java.util.concurrent.ConcurrentHashMap<>(Map.of("engine",true));
        volatile Runnable beforeReadAll;boolean failDisableFinish;
        boolean getBoolean(String key,boolean fallback){return (Boolean)values.getOrDefault(key,fallback);}
        Map<String,?> getAll(){Runnable task=beforeReadAll;if(task!=null){beforeReadAll=null;task.run();}return new HashMap<>(values);}
        Editor edit(){return new Editor();}
        class Editor {
            final Map<String,Object> put=new HashMap<>();final Set<String> remove=new HashSet<>();boolean clear;
            Editor putBoolean(String key,boolean value){put.put(key,value);return this;}
            Editor putString(String key,String value){put.put(key,value);return this;}
            Editor putInt(String key,int value){put.put(key,value);return this;}
            Editor putLong(String key,long value){put.put(key,value);return this;}
            Editor putFloat(String key,float value){put.put(key,value);return this;}
            Editor putStringSet(String key,Set<String> value){put.put(key,value);return this;}
            Editor remove(String key){remove.add(key);return this;}
            Editor clear(){clear=true;return this;}
            boolean commit(){if(clear)values.clear();remove.forEach(values::remove);values.putAll(put);if(failDisableFinish&&remove.stream().anyMatch(k->k.startsWith("plugin_replacement_force_disabled_"))){failDisableFinish=false;return false;}return true;}
            void apply(){commit();}
        }
    }
    static class PluginSinkGate {static boolean refuseFromPlugin(String action,boolean trusted){return false;}static boolean refuseForeign(String id,String action){return false;}static String callingPlugin(){return null;}}
    static class PluginReplacementState {
        // STATE_METHODS
    }
    static class PluginToggleTrace {
        static PluginToggleTrace start(String id,boolean enabled){return new PluginToggleTrace();}
        static PluginToggleTrace current(){return null;}
        void enterEngine(){}void leaveEngine(){}void mark(String label){}void finish(boolean ok){}void beforePython(){}void afterPython(String value){}
    }
    static class PluginPermissions {
        static final String HOOKS="hooks",MESSAGES_READ="messages.read",MESSAGES_SEND="messages.send",FILES="files",INTENTS="intents";
        static final Set<String> denied=new HashSet<>();
        static boolean has(String id,String permission){return !denied.contains(id+"|"+permission);}
        static void revoke(String id,String... perms){for(String perm:perms)denied.add(id+"|"+perm);}
        static void grant(String id,String... perms){for(String perm:perms)denied.remove(id+"|"+perm);}
    }
    static class AndroidUtilities {static void runOnUIThread(Runnable task){task.run();}}
    static class PluginGrantStore {static int warms;static void warmUp(){warms++;}}
    static class FileLog {static void d(String text){} static void e(String text,Throwable t){} static void e(String text){} }
    static class PluginRuntime {static String owner;static String enter(String id){String old=owner;owner=id;return old;}static void exit(String old){owner=old;}}
    static class PythonThreadState {static void onCall(){}}
    static class Plugin {
        final String id; Plugin(String id){this.id=id;}
        boolean enabled=true,loaded=true,handlesAppEvent=true,handlesSendMessage=true,handlesPreRequest=true,handlesPostRequest=true,handlesUpdate=true,handlesUpdates=true;
        String loadError,path,name,description,author,version,icon,appVersion,sdkVersion;
        boolean beta,permissionsDeclared; List<String> requirements,permissions; Map<String,String[]> requires;
    }
    static class PluginsWatchdog {
        int enter,exit,errors,background,healthy;
        void notePluginEnter(String id){enter++;}void notePluginExit(String id){exit++;}
        void handlePluginError(String id,Throwable t){errors++;throw new AssertionError(t);}
        void onAppBackgrounded(){background++;}void noteHealthy(String id){healthy++;}
    }
    static class Targets {List<String> get(String key,Supplier<List<String>> resolver){return resolver.get();}}
    static class PyObject {
        int calls; final Map<String,Integer> byPlugin=new HashMap<>(); boolean offDuringCall, cycleDuringCall, throwOnConversion; int conversionCount, conversionActionOn=1; Runnable conversionAction, callAction; Object scalarResult="replacement"; Object[] arrayResult=new Object[]{"replacement"}; HookResult result=new HookResult(HookResult.Strategy.CANCEL);
        boolean boolValue=true,failUnloadBridge,failUnloadAfterRetire,failVerifyBridge;
        final Set<String> pythonLive=new HashSet<>(List.of("alpha","beta"));
        PyObject callAttr(String method,Object... args){
            if(method.equals("unload_plugin")){
                if(failUnloadBridge)throw new IllegalStateException("bridge refused unload");
                if(pythonLive.remove((String)args[0]))PythonPluginsEngine.INSTANCE.unloads++;
                if(failUnloadAfterRetire)throw new IllegalStateException("on_unload threw after retirement");
                return this;
            }
            if(method.equals("is_loaded")){
                if(failVerifyBridge)throw new IllegalStateException("bridge refused verification");
                PyObject answer=new PyObject();answer.boolValue=pythonLive.contains((String)args[0]);return answer;
            }
            if(method.startsWith("call_")&&args.length>0&&args[0] instanceof String id&&!PluginsController.INSTANCE.getPlugin(id).loaded)return null;
            calls++;
            if(method.startsWith("call_")&&args.length>0&&args[0] instanceof String id)byPlugin.merge(id,1,Integer::sum);
            if(offDuringCall){offDuringCall=false;PluginsController.INSTANCE.setEngineEnabled(false);}
            if(cycleDuringCall){cycleDuringCall=false;PluginsController.INSTANCE.setEngineEnabled(false);PluginsController.INSTANCE.setEngineEnabled(true);PythonPluginsEngine.INSTANCE.drain();}
            if(callAction!=null){Runnable action=callAction;callAction=null;action.run();}
            return this;
        }
        PyObject call(Object... args){return callAttr("native",args);}
        boolean toBoolean(){return true;}
        @SuppressWarnings("unchecked") <T> T toJava(Class<T> type){
            conversionCount++;
            if(conversionAction!=null&&conversionCount==conversionActionOn){conversionAction.run();if(throwOnConversion)throw new IllegalStateException("conversion failed");}
            return (T)(type==Boolean.class?Boolean.valueOf(boolValue):scalarResult);
        }
    }
    static class PythonPluginsEngine {
        static final PythonPluginsEngine INSTANCE=new PythonPluginsEngine();
        static PythonPluginsEngine getInstance(){return INSTANCE;}
        boolean started=true; final PyObject loader=new PyObject(); final List<Runnable> tasks=new ArrayList<>();
        interface StartCallback {void onStarted(boolean ok);}
        void ensureStarted(Object context,StartCallback cb){cb.onStarted(true);}
        boolean rejectQueue; synchronized void runOnEngine(Runnable job){if(rejectQueue)throw new java.util.concurrent.RejectedExecutionException();tasks.add(job);}
        synchronized Runnable take(){return tasks.isEmpty()?null:tasks.remove(0);}
        void drain(){Runnable task;while((task=take())!=null)task.run();}
        boolean isStarted(){return started;}
        int unloads;
        final Map<String,Plugin> unloadingPlugins=new java.util.concurrent.ConcurrentHashMap<>();
        final Map<String,PyObject> pluginInstances=new HashMap<>();
        void retireSettingsRuntime(String id){}void releaseSettingsFactories(String id){}
        void unload(Plugin p){
            if(!PluginsController.INSTANCE.isRuntimeDispatchAllowed())
                expect(callSendMessageHook(p.id,0,new Object())==HookResult.DEFAULT,"runtime call during teardown");
            unloads++;p.loaded=false;loader.pythonLive.remove(p.id);
        }
        static HookResult resultOf(PyObject result){return result==null?HookResult.DEFAULT:result.result;}
        // ENGINE
    }
    static class PluginsController {
        static final PluginsController INSTANCE=new PluginsController();
        static PluginsController getInstance(){return INSTANCE;}
        final SharedPreferences preferences=new SharedPreferences(); final PluginsWatchdog wd=new PluginsWatchdog();
        final ReentrantLock lifecycleMutation=new ReentrantLock();
        volatile boolean unloadPending,unloadingAll,rescanLoadPending,replacementRecoveryPending,replacementRecoveryBlocked;
        final Object runtimeModeMonitor=new Object();
        final java.util.concurrent.atomic.AtomicBoolean unloadQueued=new java.util.concurrent.atomic.AtomicBoolean(),rescanLoadQueued=new java.util.concurrent.atomic.AtomicBoolean();
        final java.util.concurrent.atomic.AtomicLong runtimeDispatchEpoch=new java.util.concurrent.atomic.AtomicLong(),runtimeModeEpoch=new java.util.concurrent.atomic.AtomicLong(),pendingStartupLoadEpoch=new java.util.concurrent.atomic.AtomicLong(-1);
        volatile String replacingPluginId; boolean initialized=true,safe; Object appContext=this;
        static final java.util.regex.Pattern PLUGIN_ID=java.util.regex.Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,31}$");
        final Plugin a=new Plugin("alpha"),b=new Plugin("beta");
        final Map<String,String> knownPaths=Map.of("alpha","/plugins/alpha.py","beta","/plugins/beta.py");
        final Object reloadMonitor=new Object();final Map<String,List<Utilities.Callback<ReloadResult>>> pendingReloads=new LinkedHashMap<>();
        boolean reloadQueued, failLoad;
        final Object disableMonitor=new Object();final Map<String,PendingDisable> pendingDisables=new LinkedHashMap<>();
        final Map<String,Long> disableGenerations=new java.util.concurrent.ConcurrentHashMap<>();boolean disableQueued;
        final Map<String,Integer> sendMessageHooks=new HashMap<>(),requestHooks=new HashMap<>(),requestHooksSubstring=new HashMap<>(),updateHooks=new HashMap<>(),updatesContainerHooks=new HashMap<>(),hookPriorities=new HashMap<>();
        final List<Object> menuItems=new ArrayList<>(); final Targets sendTargetsCache=new Targets(),updateTargetsCache=new Targets(),updatesTargetsCache=new Targets();
        int scans,loads,notifications; boolean isSafeMode(){return safe;}
        PluginsWatchdog getWatchdog(){return wd;} List<Plugin> getPluginsSnapshot(){return List.of(a,b);}
        Plugin getPlugin(String id){return a.id.equals(id)?a:b.id.equals(id)?b:null;}
        Plugin restoreDetached(String id){return null;}
        Plugin readPluginMetadata(File path){Plugin p=new Plugin(path.getName().replace(".py",""));p.path=path.getPath();return p;}
        List<String> byPriority(Map<String,Integer> hooks){return List.of("alpha","beta");}
        List<String> findRequestHookTargets(String name){return List.of("alpha","beta");}
        List<String> resolveHookTargets(String name,Map<String,Integer> hooks){return List.of("alpha","beta");}
        void unregisterPluginHooks(String id){} void invalidateHookTargets(){} void notifyMenuItemsUpdated(){}
        void notifyPluginsChanged(){notifications++;}
        void rescanPlugins(){scans++;}
        static List<Plugin> loadOrder(List<Plugin> plugins){return plugins;}
        boolean loadPluginInternal(Plugin p){expect(isRuntimeDispatchAllowed(),"reload before teardown finished");if(failLoad){p.loadError="injected failure";return false;}loads++;p.loaded=true;PythonPluginsEngine.INSTANCE.loader.pythonLive.add(p.id);register();return true;}
        void register(){sendMessageHooks.put("alpha",1);requestHooks.put("q",1);updateHooks.put("u",1);updatesContainerHooks.put("us",1);}
        // CONTROLLER
    }
    static class XC_MethodHook {static class MethodHookParam {Object thisObject;java.lang.reflect.Method method; int applied;Object result;void setResult(Object value){applied++;result=value;}}}
    static class ActionBar {static class UnreadImageView {int begin,end;public void onDraw(){}void beginPluginUnreadBadge(){begin++;}void endPluginUnreadBadge(){end++;}}}
    static class HookStats {static boolean enabled; static boolean isMainThread(){return false;} static String findBlocker(PluginsWatchdog wd){return null;}void record(long n,boolean m,String b){}}
    static class HookFilter {static boolean evaluateAll(String owner,List<?> filters,XC_MethodHook.MethodHookParam param,boolean after){if(owner==null)throw new AssertionError("owner");return true;}}
    static class HookNumbers {static void coerce(XC_MethodHook.MethodHookParam param){}}
    static class XposedHooks {
        static PluginsWatchdog watchdog(){return PluginsController.INSTANCE.wd;}
        static void reportError(String id,Throwable t){throw new AssertionError(t);}
        static class PyResult {static final PyResult ERROR=new PyResult(false,false,null),ENTERED_ERROR=new PyResult(false,true,null);final boolean ok,invoked;final PyObject value;PyResult(boolean ok,boolean invoked,PyObject v){this.ok=ok;this.invoked=invoked;value=v;}static PyResult of(PyObject v){return new PyResult(true,true,v);}}
        // NATIVE
    }
    static class MethodHooks extends XC_MethodHook {
        final String pluginId="beta"; PyObject beforeCall=new PyObject(); final PyObject afterCall=new PyObject();
        final HookStats beforeStats=null,afterStats=null;final List<?> beforeFilters=List.of(),afterFilters=List.of();
        final ThreadLocal<IdentityHashMap<MethodHookParam,ActionBar.UnreadImageView>> badgeDraws=new ThreadLocal<>();
        final ThreadLocal<IdentityHashMap<MethodHookParam,Long>> afterAdmissions=new ThreadLocal<>();
        int badgeChecks; boolean ownsUnreadBadge(Object view){badgeChecks++;return true;}
        // BEFORE_AFTER
    }
    static class ReplaceHook extends XC_MethodHook {
        final String pluginId="beta"; final PyObject replaceCall=new PyObject();final HookStats stats=null;final List<?> beforeFilters=List.of();
        // REPLACEMENT
    }
    static class FilesDispatcher {
        static class FileHandler {final String pluginId="beta";final PyObject onClick=new PyObject();}
        static final Map<String,FileHandler> handlers=new HashMap<>();
        static String placeOf(Map<String,Object> args){return "unknown";}
        static boolean passesFilters(FileHandler h,String place){return true;}
        // FILES
    }
    static class IntentsDispatcher {
        static class Handler {final String pluginId="beta";final boolean before;final PyObject callback=new PyObject();Handler(boolean before){this.before=before;}}
        static final List<Handler> handlers=new ArrayList<>();
        static boolean isAlreadyDispatched(Map<String,Object> context){return false;}
        static Map<String,Object> matchContext(Handler h,Map<String,Object> context){return context;}
        // INTENTS
    }
    static class Utilities {interface Callback<T>{void run(T value);}interface Callback3Return<A,B,C,D>{D run(A a,B b,C c);}}
    static class Python {
        static final Python INSTANCE=new Python();final PyObject module=new PyObject();Runnable onModuleLookup;
        static boolean isStarted(){return true;}static Python getInstance(){return INSTANCE;}
        PyObject getModule(String name){if(onModuleLookup!=null){Runnable action=onModuleLookup;onModuleLookup=null;action.run();}return module;}
    }
    static class MVEL {static Runnable onCompile;static int executes;static Serializable compileExpression(String text){if(onCompile!=null){Runnable action=onCompile;onCompile=null;action.run();}return text;}static Object executeExpression(Serializable compiled,Object proxy,Map<String,Object> vars){executes++;return "plugin";}}
    static class ProxyConstruct {
        static final Object[] EMPTY_ARGS=new Object[0];static final String CLASSES_MODULE="classes",PRECONSTRUCT_ATTR="pre",PEER_ATTR="peer",TAG="test";static final Object PEER_LOCK=new Object(),RETIRED_PEER=new Object();
        static class ClassRecord {String owner="beta";boolean requiresHooks=true;Utilities.Callback3Return<Object,String,Object[],Object> handler;Field peerField,refPeerField;}
        static class DexMaker {} static class TypeId<T> {}
        interface DexMakerHook {void apply(DexMaker d,TypeId<?> t,TypeId<?> s,List<TypeId<?>> i);}
        static class MethodRecord {String mvel="safe expression",pyKey="mvel";String[] argNames;Class<?> returnType=String.class;}
        static class PeerHolder {Object peer;}
        static final Map<String,Serializable> MVEL_CACHE=new HashMap<>();
        static Object superOrDefault(MethodRecord mr,Object proxy,Object[] args){expect(PluginRuntime.owner==null,"host fallback attributed to revoked plugin");return "host";}
        static Object defaultValue(Class<?> t){return null;}
        static Object safeResult(Object value,Class<?> t){return value;}
        static final Map<String,ClassRecord> CLASSES=new HashMap<>();
        static String constructorName(ClassRecord rec,String key){return key;}
        static Object[] toObjectArray(Object value){return value instanceof PyObject p?p.arrayResult:(Object[])value;}
        static Object[] checkReplacement(Object[] value,Object[] args,String key){return value!=null&&value.length==args.length?value:null;}
        // PROXY_CONSTRUCT
    }
    static void expect(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    static void dispatchDefaults(PluginsController c,PythonPluginsEngine e){
        int calls=e.loader.calls;
        expect(!c.hasSendMessageHooks()&&!c.hasAnyRequestHooks()&&!c.hasAnyUpdateHooks()&&!c.hasAnyUpdatesContainerHooks(),"disabled mode leaked probe");
        expect(c.executeOnSendMessageHook(0,new Object())==HookResult.DEFAULT,"send ran disabled");
        expect(c.executePreRequestHook(0,"q",new Object())==HookResult.DEFAULT,"pre ran disabled");
        expect(c.executePostRequestHook(0,"q",new Object(),null)==HookResult.DEFAULT,"post ran disabled");
        expect(c.executeOnUpdateHook(0,"u",new Object())==HookResult.DEFAULT,"update ran disabled");
        expect(c.executeOnUpdatesHook(0,"us",new Object())==HookResult.DEFAULT,"updates ran disabled");
        expect(e.callSendMessageHook("beta",0,new Object())==HookResult.DEFAULT,"direct engine hook ran disabled");
        PyObject menu=new PyObject();expect(!c.invokeMenuCallback("beta",menu,Map.of())&&menu.calls==0,"stale menu click ran disabled");
        expect(e.loader.calls==calls,"disabled callback entered Python");
    }
    public static String hostReference(){return "host";}
    public static int hostPrimitive(){return 7;}
    public static void main(String[] args)throws Exception {
        PluginsController c=PluginsController.INSTANCE;PythonPluginsEngine e=PythonPluginsEngine.INSTANCE;c.register();
        expect(c.hasSendMessageHooks()&&c.executeOnSendMessageHook(0,new Object()).isCancel(),"enabled hook inactive");
        c.executeOnAppEvent("start");Runnable appEvent=e.take();expect(appEvent!=null,"enabled app event not queued");
        c.executeOnAppEvent("start");Runnable staleAfterReload=e.take();expect(staleAfterReload!=null,"second event not queued");
        CountDownLatch locked=new CountDownLatch(1),release=new CountDownLatch(1);
        Thread owner=new Thread(()->{c.lifecycleMutation.lock();c.replacingPluginId="alpha";locked.countDown();try{release.await();}catch(InterruptedException ex){throw new RuntimeException(ex);}finally{c.replacingPluginId=null;c.unlockLifecycleMutation();}});
        owner.start();locked.await();
        MethodHooks nativeHook=new MethodHooks();ActionBar.UnreadImageView badge=new ActionBar.UnreadImageView();XC_MethodHook.MethodHookParam param=new XC_MethodHook.MethodHookParam();param.thisObject=badge;param.method=badge.getClass().getMethod("onDraw");
        nativeHook.beforeHookedMethod(param);expect(badge.begin==1&&nativeHook.beforeCall.calls==1,"native before not entered");
        try {
            // An in-flight hook returns CANCEL after the OFF transition; no later target runs.
            int entered=e.loader.calls;e.loader.offDuringCall=true;
            expect(c.executePreRequestHook(0,"q",new Object())==HookResult.DEFAULT,"late explicit CANCEL applied after OFF");
            expect(e.loader.calls==entered+1&&!c.isEngineEnabled()&&c.unloadPending&&c.a.loaded&&c.b.loaded,"actual off/deferred teardown boundary not exercised");
            dispatchDefaults(c,e);appEvent.run();expect(e.loader.calls==entered+1,"queued app event ran after OFF");
            c.executeOnAppEvent("pause");expect(c.wd.background==1&&c.wd.healthy==2&&e.take()==null,"disabled app pause lost host watchdog bookkeeping or queued plugin");
            nativeHook.afterHookedMethod(param);expect(nativeHook.afterCall.calls==0&&badge.end==1&&nativeHook.badgeDraws.get()==null,"native after skipped host badge cleanup or ran Python");
            nativeHook.beforeHookedMethod(param);expect(nativeHook.badgeChecks==1&&badge.begin==1,"disabled before touched plugin badge attributes");
            ReplaceHook repl=new ReplaceHook();repl.beforeHookedMethod(param);expect(repl.replaceCall.calls==0&&param.applied==0,"native replacement ran disabled");
            c.setEngineEnabled(true);expect(c.isEngineEnabled()&&c.unloadPending&&c.rescanLoadPending&&c.b.loaded,"quick reenable lost deferred lifecycle");
            dispatchDefaults(c,e);
        }finally{release.countDown();owner.join();}
        expect(e.unloads==0&&c.unloadPending&&c.b.loaded,"lifecycle owner performed synchronous teardown");
        Runnable unload=e.take();expect(unload!=null&&e.take()==null,"deferred teardown not queued exactly once");unload.run();
        expect(e.unloads==2&&!c.unloadPending&&!c.unloadingAll&&!c.b.loaded,"actual deferred unload did not finish");
        Runnable reload=e.take();expect(reload!=null,"deferred reenable scan not scheduled");reload.run();
        expect(c.scans==1&&c.loads==2&&c.b.loaded&&c.isRuntimeDispatchAllowed()&&e.take()==null,"reload not restored exactly once");
        expect(c.executeOnSendMessageHook(0,new Object()).isCancel(),"reenabled hook dead");
        // Already-started ensureStarted calls back inline; neither OFF nor ON
        // may execute a lifecycle callback in this caller. Repeated requests coalesce.
        int previousUnloads=e.unloads,previousScans=c.scans,previousLoads=c.loads;
        c.setEngineEnabled(false);expect(!c.isRuntimeDispatchAllowed()&&c.unloadPending&&e.unloads==previousUnloads,"warm OFF did synchronous unload or left dispatch open");
        c.setEngineEnabled(true);c.rescanAndLoadEnabled();c.rescanAndLoadEnabled();
        expect(e.unloads==previousUnloads&&c.scans==previousScans&&c.loads==previousLoads&&c.rescanLoadPending,"warm ON performed inline load or lost scan request");
        unload=e.take();expect(unload!=null&&e.take()==null,"rapid OFF->ON queued duplicate or premature scan");unload.run();
        reload=e.take();expect(reload!=null&&e.take()==null,"warm rescan not coalesced after teardown");reload.run();
        expect(e.unloads==previousUnloads+2&&c.scans==previousScans+1&&c.loads==previousLoads+2&&c.isRuntimeDispatchAllowed()&&e.take()==null,"warm transition did not restore exactly one runtime");
        // STALE queued scans must not load after a subsequent OFF.
        c.rescanAndLoadEnabled();c.setEngineEnabled(false);previousScans=c.scans;e.drain();
        expect(!c.isRuntimeDispatchAllowed()&&c.scans==previousScans&&!c.b.loaded,"queued scan entered OFF runtime");
        c.setEngineEnabled(true);e.drain();expect(c.isRuntimeDispatchAllowed()&&c.b.loaded,"re-enable after stale scan failed");
        // Initial startup work is ordered with the queued scan; its event must
        // not cross a later OFF->ON epoch.
        int warmBefore=PluginGrantStore.warms,eventCalls=e.loader.calls;
        c.pendingStartupLoadEpoch.set(c.runtimeDispatchEpoch());c.rescanAndLoadEnabled();
        expect(PluginGrantStore.warms==warmBefore&&e.loader.calls==eventCalls,"startup work entered caller thread");
        e.drain();expect(PluginGrantStore.warms==warmBefore+1&&e.loader.calls==eventCalls+2,"startup event was not delivered after scan");
        eventCalls=e.loader.calls;c.pendingStartupLoadEpoch.set(c.runtimeDispatchEpoch());c.rescanAndLoadEnabled();
        c.setEngineEnabled(false);c.setEngineEnabled(true);e.drain();
        expect(PluginGrantStore.warms==warmBefore+2&&e.loader.calls==eventCalls&&c.b.loaded,"stale app-start event crossed runtime generation");
        int beforeStale=e.loader.calls;staleAfterReload.run();expect(e.loader.calls==beforeStale,"old queued event entered new runtime after complete reload");
        // Full OFF->ON and reload can finish while an already-entered callback
        // returns a value. Its admission epoch, not just current mode, decides.
        e.loader.cycleDuringCall=true;
        expect(c.executePreRequestHook(0,"q",new Object())==HookResult.DEFAULT&&c.isRuntimeDispatchAllowed()&&c.b.loaded,"old explicit result crossed full runtime cycle");
        ReplaceHook nativeLate=new ReplaceHook();nativeLate.replaceCall.cycleDuringCall=true;
        nativeLate.beforeHookedMethod(param);expect(nativeLate.replaceCall.calls==1&&param.applied==0&&c.isRuntimeDispatchAllowed(),"late native returned replacement crossed runtime cycle");
        // The actual Chaquopy conversion is another executable boundary. A
        // conversion-side revocation must not consume the host original.
        XC_MethodHook.MethodHookParam refParam=new XC_MethodHook.MethodHookParam();
        refParam.method=RuntimeDispatchFixture.class.getMethod("hostReference");
        ReplaceHook ordinaryReplace=new ReplaceHook();ordinaryReplace.beforeHookedMethod(refParam);
        expect(refParam.applied==1&&"replacement".equals(refParam.result),"ordinary reference replacement broken");
        ReplaceHook conversionRevoke=new ReplaceHook();conversionRevoke.replaceCall.conversionAction=()->PluginPermissions.revoke("beta",PluginPermissions.HOOKS);
        conversionRevoke.beforeHookedMethod(refParam);
        expect(refParam.applied==1&&conversionRevoke.replaceCall.conversionCount==1,"revocation during actual conversion consumed host method");
        PluginPermissions.grant("beta",PluginPermissions.HOOKS);
        ReplaceHook staleConversionError=new ReplaceHook();staleConversionError.replaceCall.conversionAction=()->PluginPermissions.revoke("beta",PluginPermissions.HOOKS);staleConversionError.replaceCall.throwOnConversion=true;
        staleConversionError.beforeHookedMethod(refParam);
        expect(refParam.applied==1&&c.wd.errors==0,"stale conversion error consumed result or punished plugin");
        PluginPermissions.grant("beta",PluginPermissions.HOOKS);
        XC_MethodHook.MethodHookParam primitiveParam=new XC_MethodHook.MethodHookParam();primitiveParam.method=RuntimeDispatchFixture.class.getMethod("hostPrimitive");
        ReplaceHook primitiveRevoke=new ReplaceHook();primitiveRevoke.replaceCall.scalarResult=5;primitiveRevoke.replaceCall.conversionAction=()->PluginPermissions.revoke("beta",PluginPermissions.HOOKS);primitiveRevoke.replaceCall.conversionActionOn=2;
        primitiveRevoke.beforeHookedMethod(primitiveParam);
        expect(primitiveParam.applied==0&&primitiveRevoke.replaceCall.conversionCount==2,"revoked second primitive conversion suppressed original");
        PluginPermissions.grant("beta",PluginPermissions.HOOKS);
        ReplaceHook ordinaryPrimitive=new ReplaceHook();ordinaryPrimitive.replaceCall.scalarResult=5;ordinaryPrimitive.beforeHookedMethod(primitiveParam);
        expect(primitiveParam.applied==1&&Integer.valueOf(5).equals(primitiveParam.result),"ordinary primitive replacement broken");
        ReplaceHook ordinaryNull=new ReplaceHook();ordinaryNull.replaceCall.scalarResult=null;ordinaryNull.beforeHookedMethod(refParam);
        expect(refParam.applied==2&&refParam.result==null,"ordinary reference None replacement broken");
        ReplaceHook ordinaryVoid=new ReplaceHook();ordinaryVoid.beforeHookedMethod(param);
        expect(param.applied==1&&param.result==null,"ordinary void replacement broken");
        param.applied=0;
        // The native before/after pair must retain its admitted epoch, even
        // for after-only callbacks and nested invocations on the same thread.
        MethodHooks pair=new MethodHooks();ActionBar.UnreadImageView pairedBadge=new ActionBar.UnreadImageView();XC_MethodHook.MethodHookParam pairedParam=new XC_MethodHook.MethodHookParam();pairedParam.thisObject=pairedBadge;pairedParam.method=pairedBadge.getClass().getMethod("onDraw");
        pair.beforeHookedMethod(pairedParam);expect(pairedBadge.begin==1&&pair.beforeCall.calls==1,"native paired before missing");
        c.setEngineEnabled(false);c.setEngineEnabled(true);e.drain();
        pair.afterHookedMethod(pairedParam);
        expect(pair.afterCall.calls==0&&pairedBadge.end==1&&pair.afterAdmissions.get()==null&&pair.badgeDraws.get()==null,"retired after callback or badge cleanup leaked across full cycle");
        MethodHooks afterOnly=new MethodHooks();afterOnly.beforeCall=null;
        XC_MethodHook.MethodHookParam outer=new XC_MethodHook.MethodHookParam(),inner=new XC_MethodHook.MethodHookParam();
        afterOnly.beforeHookedMethod(outer);afterOnly.beforeHookedMethod(inner);afterOnly.afterHookedMethod(inner);afterOnly.afterHookedMethod(outer);
        expect(afterOnly.afterCall.calls==2&&afterOnly.afterAdmissions.get()==null,"after-only nested admission lost");
        afterOnly.afterHookedMethod(outer);expect(afterOnly.afterCall.calls==2,"unadmitted after callback ran");
        c.safe=true;afterOnly.beforeHookedMethod(outer);c.safe=false;afterOnly.afterHookedMethod(outer);
        expect(afterOnly.afterCall.calls==2,"disabled before fabricated after admission");
        // Explicit consumed/true return cannot suppress host fallback after a
        // full runtime cycle. Paired intent after keeps the original epoch.
        FilesDispatcher.FileHandler fh=new FilesDispatcher.FileHandler();FilesDispatcher.handlers.put("txt",fh);
        expect(FilesDispatcher.dispatchOpen("txt",Map.of()),"ordinary file consume broken");
        fh.onClick.cycleDuringCall=true;expect(!FilesDispatcher.dispatchOpen("txt",Map.of())&&c.isRuntimeDispatchAllowed(),"retired file callback canceled host opener");
        IntentsDispatcher.Handler beforeIntent=new IntentsDispatcher.Handler(true),afterIntent=new IntentsDispatcher.Handler(false);
        IntentsDispatcher.handlers.add(beforeIntent);IntentsDispatcher.handlers.add(afterIntent);
        expect(IntentsDispatcher.dispatchBefore(Map.of()),"ordinary intent consume broken");
        long intentEpoch=c.runtimeDispatchEpoch();beforeIntent.callback.cycleDuringCall=true;
        expect(!IntentsDispatcher.dispatchBefore(Map.of(),intentEpoch)&&c.isRuntimeDispatchAllowed(),"retired intent callback canceled host routing");
        IntentsDispatcher.dispatchAfter(Map.of(),intentEpoch);expect(afterIntent.callback.calls==0,"retired host intent after entered new runtime");
        IntentsDispatcher.dispatchAfter(Map.of(),c.runtimeDispatchEpoch());expect(afterIntent.callback.calls==1,"ordinary intent after broken");
        // Constructor arguments are a pure returned replacement before super:
        // stale result must be discarded for both Java handler and Python paths.
        ProxyConstruct.ClassRecord rec=new ProxyConstruct.ClassRecord();ProxyConstruct.CLASSES.put("demo",rec);
        rec.handler=(a,b,args2)->new Object[]{"replacement"};
        expect(ProxyConstruct.preConstruct("demo","ctor",new Object[]{"host"})[0].equals("replacement"),"normal constructor replacement broken");
        rec.handler=(a,b,args2)->{c.setEngineEnabled(false);c.setEngineEnabled(true);e.drain();return new Object[]{"stale"};};
        expect(ProxyConstruct.preConstruct("demo","ctor",new Object[]{"host"})==null,"retired Java constructor changed host args");
        rec.handler=null;Python.INSTANCE.module.cycleDuringCall=true;
        expect(ProxyConstruct.preConstruct("demo","ctor",new Object[]{"host"})==null,"retired Python constructor changed host args");
        // Peer initialization and expression execution have pre-entry work
        // that can race the current grant. No arbitrary override is replayed.
        rec.peerField=ProxyConstruct.PeerHolder.class.getDeclaredField("peer");
        ProxyConstruct.PeerHolder peerHolder=new ProxyConstruct.PeerHolder();
        int peerCalls=Python.INSTANCE.module.calls;
        Python.INSTANCE.onModuleLookup=()->PluginPermissions.revoke("beta",PluginPermissions.HOOKS);
        expect(ProxyConstruct.ensurePeer(rec,"demo",peerHolder,c.runtimeDispatchEpoch())==null&&peerHolder.peer==null&&Python.INSTANCE.module.calls==peerCalls,"revoked peer creation entered Python after module lookup");
        PluginPermissions.grant("beta",PluginPermissions.HOOKS);
        Python.INSTANCE.module.callAction=()->PluginPermissions.revoke("beta",PluginPermissions.HOOKS);
        expect(ProxyConstruct.ensurePeer(rec,"demo",peerHolder,c.runtimeDispatchEpoch())==null&&peerHolder.peer==null,"revoked peer result attached after creation");
        PluginPermissions.grant("beta",PluginPermissions.HOOKS);
        expect(ProxyConstruct.ensurePeer(rec,"demo",peerHolder,c.runtimeDispatchEpoch())==Python.INSTANCE.module&&peerHolder.peer==Python.INSTANCE.module,"ordinary proxy peer creation broken");
        ProxyConstruct.MethodRecord expression=new ProxyConstruct.MethodRecord();MVEL.onCompile=()->PluginPermissions.revoke("beta",PluginPermissions.HOOKS);
        expect("host".equals(ProxyConstruct.executeMvel(rec,expression,null,null,new Object[0],c.runtimeDispatchEpoch()))&&MVEL.executes==0,"revoked MVEL ran after compile");
        PluginPermissions.grant("beta",PluginPermissions.HOOKS);
        expect("plugin".equals(ProxyConstruct.executeMvel(rec,expression,null,null,new Object[0],c.runtimeDispatchEpoch()))&&MVEL.executes==1,"ordinary MVEL execution broken");
        c.safe=true;dispatchDefaults(c,e);c.safe=false;c.replacementRecoveryBlocked=true;dispatchDefaults(c,e);c.replacementRecoveryBlocked=false;
        // Save a revocation, then another plugin owns lifecycle before the
        // engine can process the requested reload. Old beta handlers remain
        // registered but none of its permission-gated callbacks may enter.
        List<PluginsController.ReloadResult> completions=new ArrayList<>();
        expect(c.runPluginPolicyMutation(()->PluginPermissions.revoke("beta",PluginPermissions.HOOKS,
                PluginPermissions.MESSAGES_READ,PluginPermissions.MESSAGES_SEND,PluginPermissions.FILES,PluginPermissions.INTENTS)),"host revoke not saved");
        c.reloadPluginWithResult("beta",completions::add);
        CountDownLatch grantLocked=new CountDownLatch(1),grantRelease=new CountDownLatch(1);
        Thread other=new Thread(()->{c.lifecycleMutation.lock();c.replacingPluginId="alpha";grantLocked.countDown();try{grantRelease.await();}catch(InterruptedException ex){throw new RuntimeException(ex);}finally{c.replacingPluginId=null;c.unlockLifecycleMutation();}});
        other.start();grantLocked.await();
        int betaCalls=e.loader.byPlugin.getOrDefault("beta",0),oldNative=nativeHook.beforeCall.calls;
        try {
            Runnable lost=e.take();expect(lost!=null,"reload not queued");lost.run();
            expect(completions.isEmpty()&&c.pendingReloads.containsKey("beta")&&c.b.loaded,"busy reload silently reported or lost");
            expect(e.callSendMessageHook("beta",0,new Object())==HookResult.DEFAULT
                    &&e.callPreRequestHook("beta",0,"q",new Object())==HookResult.DEFAULT
                    &&e.callPostRequestHook("beta",0,"q",new Object(),null)==HookResult.DEFAULT
                    &&e.callUpdateHook("beta",0,"u",new Object())==HookResult.DEFAULT
                    &&e.callUpdatesHook("beta",0,"us",new Object())==HookResult.DEFAULT,"direct revoked hook result");
            expect(e.loader.byPlugin.getOrDefault("beta",0)==betaCalls&&c.executePreRequestHook(0,"q",new Object()).isCancel(),"revoked beta entered or unrelated alpha blocked");
            nativeHook.beforeHookedMethod(param);nativeHook.afterHookedMethod(param);
            expect(nativeHook.beforeCall.calls==oldNative&&nativeHook.afterCall.calls==0,"revoked native hook entered");
            ReplaceHook revokedReplace=new ReplaceHook();revokedReplace.beforeHookedMethod(param);
            expect(revokedReplace.replaceCall.calls==0&&param.applied==0,"revoked replacement consumed native call");
            int fileCalls=fh.onClick.calls,intentCalls=beforeIntent.callback.calls,afterCalls=afterIntent.callback.calls;
            expect(!FilesDispatcher.dispatchOpen("txt",Map.of())&&!IntentsDispatcher.dispatchBefore(Map.of()),"revoked file/intent suppressed host fallback");
            IntentsDispatcher.dispatchAfter(Map.of());
            expect(fh.onClick.calls==fileCalls&&beforeIntent.callback.calls==intentCalls&&afterIntent.callback.calls==afterCalls,"revoked file/intent entered callback");
            rec.handler=(a,b,args2)->new Object[]{"forbidden"};
            expect(ProxyConstruct.preConstruct("demo","ctor",new Object[]{"host"})==null,"revoked hooks proxy executed");
            rec.requiresHooks=false;
            expect(ProxyConstruct.preConstruct("demo","ctor",new Object[]{"host"})[0].equals("forbidden"),"UI-only proxy denied after hooks revoke");
            rec.requiresHooks=true;
            expect(!c.runPluginPolicyMutation(()->{throw new AssertionError("policy mutation raced lifecycle");}),"busy policy mutation bypassed");
            c.reloadPluginWithResult("beta",completions::add);expect(completions.isEmpty(),"coalesced reload reported while busy");
        } finally {grantRelease.countDown();other.join();}
        int reloadCount=c.loads;
        e.drain();
        expect(completions.equals(List.of(PluginsController.ReloadResult.RELOADED,PluginsController.ReloadResult.RELOADED))
                &&c.loads==reloadCount+1&&c.pendingReloads.isEmpty()&&!c.reloadQueued,"deferred reload not replayed exactly once for both callbacks");
        expect(e.callSendMessageHook("beta",0,new Object())==HookResult.DEFAULT,"reload resurrected revoked grant");
        expect(c.runPluginPolicyMutation(()->PluginPermissions.grant("beta",PluginPermissions.HOOKS,
                PluginPermissions.MESSAGES_READ,PluginPermissions.MESSAGES_SEND,PluginPermissions.FILES,PluginPermissions.INTENTS)),"regrant failed");
        c.reloadPluginWithResult("beta",completions::add);e.drain();
        expect(completions.get(2)==PluginsController.ReloadResult.RELOADED&&e.callSendMessageHook("beta",0,new Object()).isCancel(),"regrant reload failed");
        c.safe=true;c.reloadPluginWithResult("beta",completions::add);e.drain();c.safe=false;
        expect(completions.get(3)==PluginsController.ReloadResult.MODE_BLOCKED,"mode-blocked reload reported applied");
        c.b.enabled=false;c.reloadPluginWithResult("beta",completions::add);e.drain();c.b.enabled=true;
        expect(completions.get(4)==PluginsController.ReloadResult.DISABLED,"disabled reload reported applied");
        c.failLoad=true;c.reloadPluginWithResult("beta",completions::add);e.drain();c.failLoad=false;
        expect(completions.get(5)==PluginsController.ReloadResult.FAILED,"failed reload reported applied");
        // The user can durably disable beta while alpha owns an install.
        // No callback reports completion before teardown, duplicate requests
        // coalesce, and beta's registered hooks cannot enter in the interim.
        c.failLoad=false;c.b.loaded=true;c.b.enabled=true;e.loader.pythonLive.add("beta");c.preferences.edit().putBoolean("enabled_beta",true).commit();
        CountDownLatch disableLocked=new CountDownLatch(1),disableRelease=new CountDownLatch(1);
        Thread installing=new Thread(()->{
            c.lifecycleMutation.lock();c.replacingPluginId="alpha";disableLocked.countDown();
            try{disableRelease.await();}catch(InterruptedException ex){throw new RuntimeException(ex);}
            finally{c.replacingPluginId=null;c.unlockLifecycleMutation();}
        });
        installing.start();disableLocked.await();
        List<String> disables=new ArrayList<>();int beforeDisable=e.unloads;
        try {
            c.setPluginEnabled("beta",false,disables::add);
            c.setPluginEnabled("beta",false,disables::add);
            expect(disables.isEmpty()&&c.pendingDisables.size()==1&&c.b.loaded&&e.unloads==beforeDisable,
                    "busy disable lost, reported success early or unloaded inline");
            expect(!c.preferences.getBoolean("enabled_beta",true)&&PluginReplacementState.isForcedDisabled(c.preferences,"beta"),
                    "disable did not persist independent recovery override");
            // Model the enabled-pref restoration/publish inside an ongoing
            // same-ID journal; the independent marker must still deny entry.
            c.preferences.edit().putBoolean("enabled_beta",true).commit();
            int betaBefore=e.loader.byPlugin.getOrDefault("beta",0),nativeBefore=nativeHook.beforeCall.calls;
            expect(!c.canLoadPlugin(c.b)&&e.callSendMessageHook("beta",0,new Object())==HookResult.DEFAULT
                    &&e.callPreRequestHook("beta",0,"q",new Object())==HookResult.DEFAULT,"disabled beta direct hook or source admitted");
            nativeHook.beforeHookedMethod(param);nativeHook.afterHookedMethod(param);
            expect(nativeHook.beforeCall.calls==nativeBefore&&!FilesDispatcher.dispatchOpen("txt",Map.of())
                    &&!IntentsDispatcher.dispatchBefore(Map.of()),"disabled native/file/intent admitted");
            IntentsDispatcher.dispatchAfter(Map.of());
            expect(e.loader.byPlugin.getOrDefault("beta",0)==betaBefore&&c.executePreRequestHook(0,"q",new Object()).isCancel(),
                    "disabled beta entered or unrelated alpha blocked");
            expect(!c.setPluginEnabled("beta",true),"busy explicit enable unexpectedly accepted");
        } finally {disableRelease.countDown();installing.join();}
        e.drain();
        expect(disables.size()==2&&disables.get(0)==null&&disables.get(1)==null&&e.unloads==beforeDisable+1
                &&!c.b.enabled&&!c.b.loaded&&!PluginReplacementState.isForcedDisabled(c.preferences,"beta")
                &&!c.preferences.getBoolean("enabled_beta",true)&&c.a.loaded&&c.pendingDisables.isEmpty(),
                "deferred disable did not finalize exactly once or affected unrelated alpha");
        expect(c.setPluginEnabled("beta",true)&&c.b.enabled&&c.b.loaded,"later explicit enable could not retry");
        // Even a delayed prior enable request must not outlive a later OFF.
        List<String> oldEnable=new ArrayList<>();c.setPluginEnabled("beta",true,oldEnable::add);
        Runnable staleEnable=e.take();expect(staleEnable!=null,"enable not queued");
        c.setPluginEnabled("beta",false,disables::add);e.drain();staleEnable.run();
        expect(oldEnable.equals(List.of("beta"))&&!c.b.loaded&&!c.b.enabled&&disables.size()==3,
                "older queued enable resurrected accepted disable");
        expect(c.setPluginEnabled("beta",true),"explicit enable before queue failure failed");
        List<String> failedDisable=new ArrayList<>();e.rejectQueue=true;
        c.setPluginEnabled("beta",false,failedDisable::add);e.rejectQueue=false;
        expect(failedDisable.equals(List.of("beta"))&&PluginReplacementState.isForcedDisabled(c.preferences,"beta")
                &&c.b.loaded&&e.callSendMessageHook("beta",0,new Object())==HookResult.DEFAULT
                &&c.pendingDisables.isEmpty(),"queue failure silently succeeded or reopened disabled code");
        c.setPluginEnabled("beta",false,failedDisable::add);e.drain();
        expect(failedDisable.size()==2&&failedDisable.get(1)==null&&!c.b.loaded
                &&!PluginReplacementState.isForcedDisabled(c.preferences,"beta"),"retry after queue failure lost disabled marker/teardown");
        // A per-owner OFF must not discard an unrelated, already admitted
        // CANCEL result or queued app event, but must retire the old owner.
        expect(c.setPluginEnabled("beta",true),"beta enable before scoped epoch test failed");
        c.executeOnAppEvent("start");Runnable priorEvent=e.take();
        expect(priorEvent!=null,"before disable app event missing");
        final long priorEpoch=c.runtimeDispatchEpoch();
        MethodHooks retiredHook=new MethodHooks();retiredHook.beforeHookedMethod(param);
        List<String> scopedDisable=new ArrayList<>();
        e.loader.callAction=()->c.setPluginEnabled("beta",false,scopedDisable::add);
        expect(c.executePreRequestHook(0,"q",new Object()).isCancel(),"unrelated alpha CANCEL dropped by beta OFF");
        expect(c.isRuntimeDispatchAllowed(priorEpoch)&&c.isPluginRuntimeDispatchAllowed("alpha",priorEpoch)
                &&!c.isPluginRuntimeDispatchAllowed("beta",priorEpoch),"owner-specific cutoff either global or absent");
        // The actual Java DexMakerHook loop checks the owning plugin at
        // both sides of each callable, without globally retiring alpha.
        List<String> builderCalls=new ArrayList<>();
        ProxyConstruct.DexMakerHook build=(d,t,s,interfaces)->builderCalls.add("build");
        ProxyConstruct.applyDexMakerHooks("alpha",List.of(build),priorEpoch,null,null,null,List.of());
        try {
            ProxyConstruct.applyDexMakerHooks("beta",List.of(build),priorEpoch,null,null,null,List.of());
            throw new AssertionError("disabled owner entered DexMaker builder");
        } catch(SecurityException expected){}
        expect(builderCalls.equals(List.of("build")),"unrelated builder suppressed or disabled builder entered");
        e.drain();
        expect(scopedDisable.size()==1&&scopedDisable.get(0)==null&&c.setPluginEnabled("beta",true),"scoped disable/enable failed");
        int alphaEvents=e.loader.byPlugin.getOrDefault("alpha",0),betaEvents=e.loader.byPlugin.getOrDefault("beta",0);
        priorEvent.run();
        expect(e.loader.byPlugin.getOrDefault("alpha",0)==alphaEvents+1
                &&e.loader.byPlugin.getOrDefault("beta",0)==betaEvents,"queued old beta epoch entered or unrelated alpha event lost");
        retiredHook.afterHookedMethod(param);
        expect(retiredHook.afterCall.calls==0&&!c.isPluginCallbackGenerationCurrent("beta",priorEpoch)
                &&c.isPluginCallbackGenerationCurrent("alpha",priorEpoch),"old native/mediated owner generation resurrected");
        try {
            ProxyConstruct.applyDexMakerHooks("beta",List.of(build),priorEpoch,null,null,null,List.of());
            throw new AssertionError("old builder epoch resurrected");
        } catch(SecurityException expected){}
        try {
            ProxyConstruct.applyDexMakerHooks("beta",List.of(
                (d,t,s,i)->{builderCalls.add("first");PluginPermissions.revoke("beta",PluginPermissions.HOOKS);},
                (d,t,s,i)->builderCalls.add("BAD second")),c.runtimeDispatchEpoch(),null,null,null,List.of());
            throw new AssertionError("builder revoke returned void success");
        } catch(SecurityException expected){}
        PluginPermissions.grant("beta",PluginPermissions.HOOKS);
        expect(builderCalls.equals(List.of("build","first")),"stale/revoked builder continuation executed");
        // A genuinely live Python record after bridge failure must keep the
        // durable marker and report failure; explicit retry is a disable.
        List<String> bridgeResults=new ArrayList<>();
        e.loader.failUnloadBridge=true;c.setPluginEnabled("beta",false,bridgeResults::add);e.drain();e.loader.failUnloadBridge=false;
        expect(bridgeResults.equals(List.of("beta"))&&c.isPluginDisableUnfinished("beta")&&!c.b.enabled&&c.b.loaded
                &&e.loader.pythonLive.contains("beta")&&!c.setPluginEnabled("beta",true),"false unload success or lost runtime marker");
        e.loader.failUnloadAfterRetire=true;c.setPluginEnabled("beta",false,bridgeResults::add);e.drain();e.loader.failUnloadAfterRetire=false;
        expect(bridgeResults.size()==2&&bridgeResults.get(1)==null&&!c.isPluginDisableUnfinished("beta")&&!c.b.loaded
                &&!e.loader.pythonLive.contains("beta"),"exception after real retirement was not verified");
        expect(c.setPluginEnabled("beta",true),"beta enable before verification failure failed");
        e.loader.failVerifyBridge=true;c.setPluginEnabled("beta",false,bridgeResults::add);e.drain();e.loader.failVerifyBridge=false;
        expect(bridgeResults.get(2).equals("beta")&&c.isPluginDisableUnfinished("beta")&&!e.loader.pythonLive.contains("beta"),
                "unverified bridge retirement reported success");
        c.setPluginEnabled("beta",false,bridgeResults::add);e.drain();
        expect(bridgeResults.get(3)==null&&!c.isPluginDisableUnfinished("beta"),"retirement verification retry failed");
        expect(c.setPluginEnabled("beta",true),"beta enable before preference failure failed");
        c.preferences.failDisableFinish=true;c.setPluginEnabled("beta",false,bridgeResults::add);e.drain();
        expect(bridgeResults.get(4).equals("beta")&&!c.b.enabled&&!c.b.loaded&&c.isPluginDisableUnfinished("beta"),
                "failed marker commit silently succeeded or became unretryable");
        c.setPluginEnabled("beta",false,bridgeResults::add);e.drain();
        expect(bridgeResults.get(5)==null&&!c.isPluginDisableUnfinished("beta"),"unfinished OFF retry did not settle marker");

        // Exact Android adapter snapshot restore/verification vs user OFF:
        // hold the real restore after its enabled=true commit but before getAll
        // verifies that commit. The user marker must wait until verification
        // completes, not make rollback appear corrupt or reenable the target.
        SharedPreferences recovering=new SharedPreferences();
        JSONObject oldEngine=new JSONObject(Map.of("enabled_beta", new JSONObject(Map.of("t","b","v",true))));
        CountDownLatch checking=new CountDownLatch(1),checked=new CountDownLatch(1),attemptingOff=new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<Throwable> restoreError=new java.util.concurrent.atomic.AtomicReference<>();
        recovering.beforeReadAll=()->{
            checking.countDown();try{checked.await();}catch(InterruptedException ex){throw new RuntimeException(ex);}
        };
        Thread rollbackVerifier=new Thread(()->{
            try{PluginReplacementState.restoreEnginePreferences(recovering,oldEngine,"beta");}
            catch(Throwable error){restoreError.set(error);}
        });
        Thread concurrentOff=new Thread(()->{
            attemptingOff.countDown();
            try{PluginReplacementState.recordForcedDisable(recovering,"beta");}
            catch(Throwable error){restoreError.set(error);}
        });
        rollbackVerifier.start();checking.await();concurrentOff.start();attemptingOff.await();
        try {
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
            while(concurrentOff.getState()!=Thread.State.BLOCKED&&concurrentOff.isAlive()&&System.nanoTime()<deadline)Thread.yield();
            expect(concurrentOff.getState()==Thread.State.BLOCKED&&!PluginReplacementState.isForcedDisabled(recovering,"beta"),
                    "user OFF raced exact rollback preference verification");
        } finally {checked.countDown();rollbackVerifier.join();concurrentOff.join();}
        expect(restoreError.get()==null&&!recovering.getBoolean("enabled_beta",true)
                &&PluginReplacementState.isForcedDisabled(recovering,"beta"),"rollback verification falsely failed or lost user OFF");
        PluginReplacementState.restoreEnginePreferences(recovering,oldEngine,"beta");
        expect(!recovering.getBoolean("enabled_beta",true),"marker already present did not survive exact restore");
        expect(c.wd.enter==c.wd.exit&&c.wd.errors==0,"watchdog runtime accounting broken");

    }
}
'''.replace("// STATE_METHODS", state_methods).replace("// RESULT", result).replace("// CONTROLLER", controller).replace("// ENGINE", engine).replace("// NATIVE", native).replace("// BEFORE_AFTER", before_after).replace("// REPLACEMENT", replacement).replace("// FILES", files).replace("// INTENTS", intents).replace("// PROXY_CONSTRUCT", proxy_construct)
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / "RuntimeDispatchFixture.java"
            path.write_text(harness, encoding="utf-8")
            subprocess.run(["java", "-ea", str(path)], check=True, timeout=30)
