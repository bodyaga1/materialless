"""Exercise the exact Android source-policy method without an Android runtime."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block
from plugin_version_fixture import versions_for_fixture

ROOT = Path(__file__).resolve().parents[1]
PLUGINS = ROOT / "TMessagesProj/src/main/java/app/exteraless/plugins"

@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginExecutionPolicy(unittest.TestCase):
    def test_exact_source_mode_version_and_registration_contract(self):
        source = (PLUGINS / "PluginsController.java").read_text()
        methods = "\n".join(java_block(source, name) for name in (
            "private static final class ExecutionPolicyPatterns", "private static boolean isExecutionVersionConstraint(",
            "private static boolean isElyxGenerationForDigest(", "String checkExecutionPolicy(",
            "String checkCachedElyxExecutionPolicy(", "long refreshCachedElyxExecutionEpoch(", "private String checkExecutionPolicyInternal(",
            "public long runtimeDispatchEpoch()", "public boolean isRuntimeDispatchAllowed(long epoch)", "public boolean isPluginRuntimeDispatchAllowed(", "boolean canLoadPlugin(", "private boolean isPluginRuntimeEnabled(", "private static boolean isMetadataIdentity(", "public boolean isRuntimeDispatchAllowed()", "public static boolean checkVersionConstraint(",
            "private static int compareVersions(", "private static int parseVersionPart(",
            "private static final class DeveloperMutation", "String beginDeveloperMutation(", "void endDeveloperMutation(",
            "boolean endDeveloperMutationWithRuntime(", "private boolean finishDeveloperMutation(",
            "String beginReplacementExecution(", "void endReplacementExecution(",
            "boolean isRestoringReplacementExecution(", "boolean isPreservingPipReplacementExecution(", "boolean isPipMutationBlocked()", "String getElyxGeneration(", "boolean commitElyxGeneration("))
        methods = methods.replace("com.chaquo.python.PyObject", "PyObject").replace(
            "org.telegram.ui.Wallet.WalletPluginFreeze", "WalletPluginFreeze")
        trial_type = java_block(source, "private static final class InstallationTrial") + "\n" + java_block(source, "private static final class ActiveTrialExecution")
        policy = (PLUGINS / "PluginVersionRequirements.java").read_text().split(";", 1)[1]
        imports = policy[:policy.index("/**")]
        policy = policy[policy.index("/**"):]
        harness = r"""
import java.io.*;
import java.nio.file.*;
import java.util.*;
// IMPORTS
// POLICY
class WalletPluginFreeze {static boolean frozen; static boolean isFrozen(){return frozen;}}
class PluginsConstants {
    static final String APP_COMPAT_VERSION = "@APP_COMPAT_VERSION@", SDK_VERSION = "@SDK_VERSION@";
    static final String KEY_PLUGIN_ENABLED_PREFIX = "enabled_";
    static final String PLUGIN_EXT_ELYX = ".elyx", PLUGIN_EXT_EAF = ".eaf";
}
class Plugin { String id, version="1.0"; boolean enabled=true, loaded; }
class PluginPermissions {
    static final Set<String> RECORDS = new HashSet<>();
    static boolean hasRecord(String id) { return RECORDS.contains(id); }
}
class PluginGrantStore {
    static final Map<String,String> GRANTS = new HashMap<>();
    static int approvalReads,generationReads;
    static String getAppVersionApproval(String id) { approvalReads++; return GRANTS.get(id); }
    static final Map<String,String> GENERATIONS = new HashMap<>();
    static String getElyxGeneration(String id) { generationReads++; return GENERATIONS.get(id); }
    static boolean setElyxGeneration(String id,String value) { GENERATIONS.put(id,value); return true; }
}
class JSONObject {
    static int constructions;
    final String wire;
    JSONObject(String wire) { constructions++; if(wire==null)throw new IllegalArgumentException("null dependencies"); this.wire=wire; }
    Iterator<String> keys() { return (wire.equals("{}") ? List.<String>of() : List.of("dependency")).iterator(); }
    JSONObject optJSONObject(String key) { return new JSONObject(wire); }
}
class JsonUtils { static String optStringOrNull(JSONObject v,String key) { return v.wire; } }
class PyObject {}
class PythonPluginsEngine {
    static final PythonPluginsEngine instance = new PythonPluginsEngine();
    static PythonPluginsEngine getInstance(){return instance;}
    PyObject published;
    void publishDeveloperSettingsRuntime(String id,PyObject actual){published=actual;}
}
class PluginSinkGate {
    static boolean pluginCalling;
    static boolean refuseFromPlugin(String action,boolean sensitive){return pluginCalling;}
}
class PluginsController {
    static final java.util.regex.Pattern PLUGIN_ID=java.util.regex.Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,31}$");
    boolean master=true, safe, recovery, unloadPending, unloadingAll;
    final java.util.concurrent.atomic.AtomicLong runtimeDispatchEpoch=new java.util.concurrent.atomic.AtomicLong();
    final java.util.concurrent.atomic.AtomicLong runtimeModeEpoch=new java.util.concurrent.atomic.AtomicLong();
    final Map<String,Long> disableGenerations=new HashMap<>();
    String replacingPluginId;
    volatile InstallationTrial installationTrial;
    volatile ActiveTrialExecution activeTrialExecution;
    // TRIAL_TYPE
    final java.util.concurrent.locks.ReentrantLock lifecycleMutation = new java.util.concurrent.locks.ReentrantLock();
    final ThreadLocal<java.util.ArrayDeque<DeveloperMutation>> developerMutationTokens = ThreadLocal.withInitial(java.util.ArrayDeque::new);
    boolean isDeveloperMode(){return true;}
    boolean isReplacementRecoveryUnavailable(){return recovery;}
    void unlockLifecycleMutation(){lifecycleMutation.unlock();}
    void notifyPluginsChanged(){}
    File dir;
    final Map<String,String> knownPaths=new HashMap<>();
    final Map<String,Plugin> plugins = new HashMap<>();
    static class SharedPreferences {
        boolean enabled=true;
        Set<String> keys=new HashSet<>();
        boolean getBoolean(String k,boolean fallback){return enabled;}
        boolean contains(String k){return keys.contains(k);}
    }
    static class PluginReplacementState {
        static final Set<String> forced=new HashSet<>();
        static boolean isForcedDisabled(SharedPreferences prefs,String id){return forced.contains(id);}
    }
    final SharedPreferences preferences=new SharedPreferences();
    boolean isEngineEnabled(){return master;}
    boolean isSafeMode(){return safe;}
    File getPluginsDir(){return dir;}
    Plugin getPlugin(String id){return plugins.get(id);}
    static boolean isCanonicalFile(File file,String id){return List.of(id+".py",id+".elyx",id+".eaf").contains(file.getName());}
    // METHODS
    String gate(String id, File file, String hash, boolean managed, boolean lifecycle,String app,String sdk){
        return checkExecutionPolicy(id,file.getAbsolutePath(),hash,managed,lifecycle,app,sdk,false,"{}",null);
    }
    void run() throws Exception {
        dir=Files.createTempDirectory("plugin-policy").toFile();
        File file=new File(dir,"demo.py"), helper=new File(dir,"helper.py");
        Files.writeString(file.toPath(),"demo"); Files.writeString(helper.toPath(),"helper");
        String digest=PluginVersionRequirements.fingerprint(file), helperDigest=PluginVersionRequirements.fingerprint(helper);
        assert gate("helper",helper,helperDigest,false,false,null,null)==null;
        preferences.keys.add("enabled_helper");
        assert gate("helper",helper,helperDigest,false,false,null,null)!=null; // uninstalled identity is not a helper
        preferences.keys.remove("enabled_helper");
        assert gate("helper",helper,helperDigest,false,true,null,null)!=null;
        assert gate("demo",file,digest,true,false,null,null)!=null; // No registration
        Plugin plugin=new Plugin(); plugin.id="demo"; plugins.put("demo",plugin); knownPaths.put("demo",file.getAbsolutePath());
        assert gate("demo",file,digest,true,false,null,null)==null;
        assert gate("demo",file,digest,true,true,null,null)==null;
        // Existing replacement: no foreign import and no forged trial token.
        replacingPluginId="demo";
        installationTrial=new InstallationTrial("demo",digest);
        assert beginDeveloperMutation("demo")==null;
        assert gate("demo",file,digest,true,false,null,null)!=null;
        assert beginReplacementExecution("demo")==null; // actual lock owner only
        lifecycleMutation.lock();
        String trial=beginReplacementExecution("demo"); assert trial!=null;
        assert gate("demo",file,digest,true,false,null,null)!=null;
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),digest,true,true,null,null,false,"{}",trial)==null;
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),digest,true,true,null,null,false,"{}","wrong")!=null;
        // Destination swap after Java preflight but before Python reads it:
        // current bytes/digest match, yet they do NOT match the reviewed trial.
        Files.writeString(file.toPath(),"unreviewed candidate");
        String changed=PluginVersionRequirements.fingerprint(file);
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),changed,true,true,null,null,false,"{}",trial)!=null;
        // Restored bytes get a distinct immutable trial object. An old token
        // must not authorize it, even when id/digest match again.
        Files.writeString(file.toPath(),"demo");
        installationTrial=new InstallationTrial("demo",digest);
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),digest,true,true,null,null,false,"{}",trial)!=null;
        endReplacementExecution(trial);
        trial=beginReplacementExecution("demo");
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),digest,true,true,null,null,false,"{}",trial)==null;
        endReplacementExecution(trial);
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),digest,true,true,null,null,false,"{}",trial)!=null;
        lifecycleMutation.unlock(); replacingPluginId=null; installationTrial=null;
        // First installation has no replacingPluginId but has identical exact
        // reviewed grant/source binding and denies unrelated imports as well.
        installationTrial=new InstallationTrial("demo",digest);
        assert gate("demo",file,digest,true,false,null,null)!=null;
        assert beginDeveloperMutation("demo")==null;
        lifecycleMutation.lock();
        assert beginDeveloperMutation("demo")==null;
        String fresh=beginReplacementExecution("demo"); assert fresh!=null;
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),digest,true,true,null,null,false,"{}",fresh)==null;
        Files.writeString(file.toPath(),"bad new install");
        changed=PluginVersionRequirements.fingerprint(file);
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),changed,true,true,null,null,false,"{}",fresh)!=null;
        endReplacementExecution(fresh); installationTrial=null; lifecycleMutation.unlock();
        Files.writeString(file.toPath(),"demo");
        PluginSinkGate.pluginCalling=true;
        assert beginDeveloperMutation("demo")==null;
        PluginSinkGate.pluginCalling=false;
        String token=beginDeveloperMutation("demo");
        assert token!=null && lifecycleMutation.isHeldByCurrentThread();
        endDeveloperMutation("wrong"); assert lifecycleMutation.isHeldByCurrentThread();
        PluginSinkGate.pluginCalling=true; endDeveloperMutation(token); assert lifecycleMutation.isHeldByCurrentThread();
        PluginSinkGate.pluginCalling=false;
        final String sameToken=token;
        Thread wrongThread=new Thread(()->endDeveloperMutation(sameToken)); wrongThread.start(); wrongThread.join();
        assert lifecycleMutation.isHeldByCurrentThread();
        PyObject actual=new PyObject();
        assert !endDeveloperMutationWithRuntime(token,"other",actual) && lifecycleMutation.isHeldByCurrentThread();
        PluginSinkGate.pluginCalling=true;
        assert !endDeveloperMutationWithRuntime(token,"demo",actual) && lifecycleMutation.isHeldByCurrentThread();
        PluginSinkGate.pluginCalling=false;
        assert endDeveloperMutationWithRuntime(token,"demo",actual) && !lifecycleMutation.isHeldByCurrentThread();
        assert PythonPluginsEngine.instance.published==actual && plugin.loaded;
        String next=beginDeveloperMutation("demo");assert next!=null;
        assert endDeveloperMutationWithRuntime(next,"demo",null);
        assert PythonPluginsEngine.instance.published==null && !plugin.loaded;
        assert gate("demo",file,digest,false,false,null,null)!=null; // policy removal isn't headerless helper
        plugin.enabled=false;
        assert gate("demo",file,digest,true,false,null,null)!=null; // disabled library
        assert gate("demo",file,digest,true,true,null,null)!=null;
        plugin.enabled=true; preferences.enabled=false;
        assert gate("demo",file,digest,true,false,null,null)!=null;
        preferences.enabled=true; master=false;
        assert gate("helper",helper,helperDigest,false,false,null,null)!=null;
        master=true; safe=true;
        assert gate("helper",helper,helperDigest,false,false,null,null)!=null;
        assert gate("demo",file,digest,true,false,null,null)!=null;
        safe=false;
        PluginGrantStore.approvalReads=0;
        assert gate("demo",file,digest,true,false,">=13.1.1","@SDK_VERSION@")==null;
        assert PluginGrantStore.approvalReads==0; // ordinary upstream support requires no signed exception
        assert gate("demo",file,digest,true,false,"@FUTURE_APP_VERSION@",null)!=null;
        // Exact strings supplied by numeric plain metadata are component
        // versions, not floating-point approximations: 12.10 > 12.9.2,
        // and SDK 1.10 > 1.4.6.5.
        assert gate("demo",file,digest,true,false,"12.9","1.4")==null;
        assert gate("demo",file,digest,true,false,"12","1")==null;
        assert compareVersions("12.10","12.9.2")>0 && compareVersions("1.10","1.4.6.5")>0;
        assert gate("demo",file,digest,true,false,"12.10","1.4")==null;
        assert "requires app @FUTURE_APP_MINOR_VERSION@".equals(gate("demo",file,digest,true,false,"@FUTURE_APP_MINOR_VERSION@","1.4"));
        assert "requires sdk @FUTURE_SDK_MINOR_VERSION@".equals(gate("demo",file,digest,true,false,"12.9","@FUTURE_SDK_MINOR_VERSION@"));
        PluginGrantStore.GRANTS.put("demo",digest);
        assert gate("demo",file,digest,true,false,"@FUTURE_APP_MINOR_VERSION@","1.4")==null;
        assert "requires sdk @FUTURE_SDK_MINOR_VERSION@".equals(gate("demo",file,digest,true,false,"@FUTURE_APP_MINOR_VERSION@","@FUTURE_SDK_MINOR_VERSION@"));
        assert gate("demo",file,digest,true,false,"@FUTURE_APP_VERSION@",null)==null;
        assert gate("demo",file,digest,true,false,"@FUTURE_APP_VERSION@","99.1.1")!=null;
        assert gate("demo",file,digest,true,false,"==@FUTURE_APP_VERSION@",null)!=null;
        assert gate("demo",file,digest,true,false,"garbage",null)!=null;
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),digest,true,true,null,null,false,"2.0",null)!=null;
        Plugin dependency=new Plugin(); dependency.id="dependency"; dependency.version="2.0"; plugins.put("dependency",dependency);
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),digest,true,true,null,null,false,"2.0",null)==null;
        dependency.enabled=false;
        assert checkExecutionPolicy("demo",file.getAbsolutePath(),digest,true,true,null,null,false,"2.0",null)!=null;
        Files.writeString(file.toPath(),"tampered");
        assert gate("demo",file,digest,true,false,"@FUTURE_APP_VERSION@",null)!=null;
        File foreign=File.createTempFile("foreign", ".py");
        assert gate("helper",foreign,PluginVersionRequirements.fingerprint(foreign),false,false,null,null)!=null;
        foreign.delete(); file.delete(); helper.delete();
        // Generation publication is exact-path, digest, host-only and trial bound.
        File archive=new File(dir,"demo.elyx"); Files.writeString(archive.toPath(),"archive");
        String archiveDigest=PluginVersionRequirements.fingerprint(archive);
        knownPaths.put("demo",archive.getAbsolutePath());
        String generation=archiveDigest+"-"+"a".repeat(32);
        File generationDir=new File(new File(new File(dir,".elyx_extracted"),"demo"),generation);
        assert generationDir.mkdirs();
        File marker=new File(generationDir,".elyx_complete"); Files.writeString(marker.toPath(), archiveDigest);
        assert commitElyxGeneration("demo",archiveDigest,generation,null);
        assert getElyxGeneration("demo").equals(archiveDigest+":"+generation);
        // Cached-only admission checks the real current signed generation,
        // registry/mode/approval and dependencies, but cannot hash each old
        // module import. Fresh execution always hashes the actual source.
        plugin.loaded=true;
        PluginGrantStore.GRANTS.put("demo",archiveDigest);
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,"@FUTURE_APP_VERSION@",null,false,"{}")==null;
        WalletPluginFreeze.frozen=true;
        assert !isPluginRuntimeDispatchAllowed("demo",0);
        WalletPluginFreeze.frozen=false;
        assert isPluginRuntimeDispatchAllowed("demo",0);
        // Exact generation shape remains unchanged: accept legacy prefix or
        // full digest + 32 lowercase hex suffix only.
        assert isElyxGenerationForDigest(archiveDigest,archiveDigest.substring(0,16));
        assert isElyxGenerationForDigest(archiveDigest,generation);
        for(String bad:List.of("",archiveDigest,archiveDigest+"-"+"a".repeat(31),archiveDigest+"-"+"A".repeat(32),
                archiveDigest+"+"+"a".repeat(32),archiveDigest+"-"+"a".repeat(31)+"g","b".repeat(16))) {
            assert !isElyxGenerationForDigest(archiveDigest,bad);
        }
        assert !isElyxGenerationForDigest("a".repeat(63),generation);
        assert !isElyxGenerationForDigest("A".repeat(64),generation);
        // Actual cached Java policy is called 224 times by the measured
        // import loop. A valid but unnecessary prior approval need not be
        // consulted when the source already satisfies app + SDK constraints.
        PluginGrantStore.approvalReads=PluginGrantStore.generationReads=JSONObject.constructions=0;
        for(int i=0;i<224;i++) {
            assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,">=13.1.1","@SDK_VERSION@",false,"{}")==null;
        }
        System.out.println("policy-normal approvalReads="+PluginGrantStore.approvalReads+" generationReads="+PluginGrantStore.generationReads+" json="+JSONObject.constructions);
        assert PluginGrantStore.approvalReads==0 && PluginGrantStore.generationReads==224 && JSONObject.constructions==0;
        PluginGrantStore.approvalReads=PluginGrantStore.generationReads=JSONObject.constructions=0;
        for(int i=0;i<224;i++) {
            assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,"@FUTURE_APP_VERSION@",null,false,"{}")==null;
        }
        System.out.println("policy-approved approvalReads="+PluginGrantStore.approvalReads+" generationReads="+PluginGrantStore.generationReads+" json="+JSONObject.constructions);
        assert PluginGrantStore.approvalReads==224 && PluginGrantStore.generationReads==224 && JSONObject.constructions==0;
        PluginGrantStore.approvalReads=0;
        assert "requires sdk 99.0".equals(checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,"@FUTURE_APP_VERSION@","99.0",false,"{}"));
        assert "requires app ==@FUTURE_APP_VERSION@".equals(checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,"==@FUTURE_APP_VERSION@",null,false,"{}"));
        assert PluginGrantStore.approvalReads==0; // neither condition is overridable
        assert "invalid plugin dependency metadata".equals(checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,null));
        Files.writeString(archive.toPath(),"changed source");
        assert gate("demo",archive,archiveDigest,true,false,"@FUTURE_APP_VERSION@",null)!=null;
        // Python performs the source-stat/identity gate before calling the
        // cached-only Java policy, never calls this for fresh source.
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,"@FUTURE_APP_VERSION@",null,false,"{}")==null;
        Files.writeString(archive.toPath(),"archive");
        PluginGrantStore.GRANTS.remove("demo");
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,"@FUTURE_APP_VERSION@",null,false,"{}")!=null;
        PluginGrantStore.GRANTS.put("demo",archiveDigest);
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,"@FUTURE_APP_VERSION@","99.0",false,"{}")!=null;
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"2.0")!=null;
        dependency.enabled=true;
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"2.0")==null;
        master=false;
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"{}")!=null;
        master=true;safe=true;
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"{}")!=null;
        safe=false;plugin.enabled=false;
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"{}")!=null;
        plugin.enabled=true;plugin.loaded=false;
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"{}").equals("cached Elyx runtime not loaded");
        plugin.loaded=true;
        runtimeDispatchEpoch.incrementAndGet();
        disableGenerations.put("dependency",1L);
        // Unrelated owner OFF does not invalidate this namespace's epoch.
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"{}")==null;
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"{}")==-1;
        disableGenerations.put("demo",1L);
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"{}")!=null;
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"{}")==-1;
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,1,null,null,false,"{}")==null;
        PluginReplacementState.forced.add("demo");
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,1,null,null,false,"{}")!=null;
        PluginReplacementState.forced.remove("demo");
        // Only a retained namespace's global mode epoch may be revalidated;
        // a real targeted retirement remains forbidden even on reenable.
        runtimeModeEpoch.set(runtimeDispatchEpoch.incrementAndGet());
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,0,null,null,false,"{}")==-1;
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,1,"@FUTURE_APP_VERSION@",null,false,"{}")==2;
        safe=true; runtimeModeEpoch.set(runtimeDispatchEpoch.incrementAndGet());
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,2,null,null,false,"{}")==-1;
        safe=false; runtimeModeEpoch.set(runtimeDispatchEpoch.incrementAndGet());
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,2,null,null,false,"{}")==4;
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,4,null,null,false,"{}")==-1;
        Files.writeString(archive.toPath(),"changed source");
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,2,null,null,false,"{}")==-1;
        Files.writeString(archive.toPath(),"archive");
        PluginGrantStore.GRANTS.remove("demo");
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,2,"@FUTURE_APP_VERSION@",null,false,"{}")==-1;
        PluginGrantStore.GRANTS.put("demo",archiveDigest);
        PluginGrantStore.GENERATIONS.put("demo",archiveDigest+":"+archiveDigest.substring(0,16));
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,4,null,null,false,"{}")!=null;
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,2,null,null,false,"{}")==-1;
        PluginGrantStore.GENERATIONS.put("demo",archiveDigest+":"+generation);
        replacingPluginId="demo";
        assert checkCachedElyxExecutionPolicy("demo",archive.getAbsolutePath(),archiveDigest,generation,4,null,null,false,"{}")!=null;
        assert refreshCachedElyxExecutionEpoch("demo",archive.getAbsolutePath(),archiveDigest,generation,2,null,null,false,"{}")==-1;
        replacingPluginId=null;
        PluginSinkGate.pluginCalling=true;
        assert !commitElyxGeneration("demo",archiveDigest,generation,null) && getElyxGeneration("demo")==null;
        PluginSinkGate.pluginCalling=false;
        assert !commitElyxGeneration("demo",archiveDigest,"../outside",null);
        Files.writeString(marker.toPath(),"x".repeat(64));
        assert !commitElyxGeneration("demo",archiveDigest,generation,null);
        Files.writeString(marker.toPath(),archiveDigest);
        installationTrial=new InstallationTrial("demo",archiveDigest,true,true);
        lifecycleMutation.lock();
        String rollback=beginReplacementExecution("demo");
        assert isRestoringReplacementExecution(rollback) && !isRestoringReplacementExecution("wrong");
        assert isPipMutationBlocked() && isPreservingPipReplacementExecution(rollback) && !isPreservingPipReplacementExecution("wrong");
        Thread otherPipThread=new Thread(()->{if(!isPipMutationBlocked())throw new AssertionError("cross-thread pip fence missing");});
        java.util.concurrent.atomic.AtomicReference<Throwable> pipError=new java.util.concurrent.atomic.AtomicReference<>();
        otherPipThread.setUncaughtExceptionHandler((t,e)->pipError.set(e));otherPipThread.start();otherPipThread.join();assert pipError.get()==null;
        assert !commitElyxGeneration("demo",archiveDigest,generation,null);
        assert commitElyxGeneration("demo",archiveDigest,generation,rollback);
        endReplacementExecution(rollback); installationTrial=null; lifecycleMutation.unlock();
        assert !isPipMutationBlocked() && !isPreservingPipReplacementExecution(rollback);
        assert !commitElyxGeneration("demo",archiveDigest,generation,rollback);
        marker.delete(); generationDir.delete(); generationDir.getParentFile().delete(); generationDir.getParentFile().getParentFile().delete();
        archive.delete(); dir.delete();
    }
}
class ExecutionPolicyFixture { public static void main(String[] args) throws Exception { new PluginsController().run(); } }
"""
        harness = versions_for_fixture(harness.replace("// IMPORTS",imports).replace("// POLICY",policy).replace("// METHODS",methods).replace("// TRIAL_TYPE",trial_type))
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "ExecutionPolicyFixture.java"
            path.write_text(harness)
            # JDK source launcher runs the first top-level class; put fixture first.
            launcher = "class ExecutionPolicyFixture { public static void main(String[] args) throws Exception { new PluginsController().run(); } }"
            path.write_text(harness.replace(launcher, "").replace("// POLICY", "")
                           .replace(policy, launcher + "\n" + policy))
            subprocess.run(["java", "-ea", str(path)], check=True)


    def test_generation_pointer_is_signed_journaled_and_removed_on_uninstall(self):
        state = (PLUGINS / "PluginReplacementState.java").read_text()
        grants = (PLUGINS / "PluginGrantStore.java").read_text()
        self.assertIn("KEY_PLUGIN_ELYX_GENERATION_PREFIX + id", java_block(state, "private static Set<String> grantKeys("))
        self.assertIn("KEY_PLUGIN_ELYX_GENERATION_PREFIX", java_block(grants, "static boolean isGrantKey("))
        uninstall = java_block(grants, "static boolean clearForUninstall(")
        self.assertIn("remove(generation).commit()", uninstall)
        self.assertIn("!store.contains(generation)", uninstall)
