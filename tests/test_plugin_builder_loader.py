"""Verify actual builder loader publication against revoke, mode and unload races."""
from pathlib import Path
import shutil
import subprocess
import tempfile

import pytest
from java_source import java_block

PLUGINS = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"


@pytest.mark.skipif(not shutil.which("java"), reason="JDK required")
def test_builder_publication_preserves_surviving_class_loader_chain():
    source = (PLUGINS / "utils/ClassProxyFactory.java").read_text()
    methods = "\n".join(java_block(source, sig) for sig in (
        "private static void requireDexBuilderCurrent(", "private static long loaderRetirement(",
        "private static final class LoaderRetirement", "private static void beginLoaderRetirement(",
        "private static void endLoaderRetirement(",
        "private static void requireDexBuilderPublication(", "private static void publishBuilderLoader(",
        "private static void rollbackBuilderLoader(", "private static ClassRecord register(",
        "private static ClassLoader currentLoader(", "public static void releaseAllForPlugin(",
    ))
    fixture = r'''
import java.util.*;
import java.util.concurrent.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.lang.reflect.Proxy;
public class BuilderLoaderRollback {
    static final Object GENERATE_LOCK=new Object();
    static final class ClassMap extends ConcurrentHashMap<String,ClassRecord> {
        @Override public ClassRecord put(String key,ClassRecord record) {
            ClassRecord previous=super.put(key,record);
            if(key.equals("new")&&scenario.endsWith("After")) transition(scenario);
            return previous;
        }
    }
    static final ClassMap CLASSES=new ClassMap();
    static final Map<String,Set<String>> PLUGIN_CLASSES=new ConcurrentHashMap<>();
    static final ConcurrentHashMap<String,ClassLoader> PLUGIN_LOADERS=new ConcurrentHashMap<>();
    static final CountDownLatch firstStamped=new CountDownLatch(1),secondStamped=new CountDownLatch(1),
                                finishFirstRelease=new CountDownLatch(1),finishSecondRelease=new CountDownLatch(1);
    static void await(CountDownLatch latch){
        try{if(!latch.await(5,TimeUnit.SECONDS))throw new AssertionError("latch timeout");}
        catch(InterruptedException e){throw new RuntimeException(e);}
    }
    static final ConcurrentHashMap<String,LoaderRetirement> PLUGIN_LOADER_RETIREMENTS=new ConcurrentHashMap<>(){
        @Override public LoaderRetirement compute(String id,java.util.function.BiFunction<? super String,? super LoaderRetirement,? extends LoaderRetirement> f){
            LoaderRetirement next=super.compute(id,f);
            if("first-release".equals(Thread.currentThread().getName())){firstStamped.countDown();await(finishFirstRelease);}
            if("second-release".equals(Thread.currentThread().getName())){secondStamped.countDown();await(finishSecondRelease);}
            return next;
        }
    };
    static class LegacyKey {String owner;}
    static final Map<LegacyKey,String> LEGACY_CLASSES=new ConcurrentHashMap<>();
    static final String NO_OWNER="?";
    static class PluginSinkGate {static boolean refuseForeign(String id,String method){return false;}}
    static class PluginsController {
        static final PluginsController INSTANCE=new PluginsController();
        static PluginsController getInstance(){return INSTANCE;}
        long current=1, modeFloor=1; boolean safe=false, ownerEnabled=true;
        long runtimeDispatchEpoch(){return current;}
        boolean isPluginRuntimeDispatchAllowed(String owner,long epoch){
            return !safe && ownerEnabled && epoch>=modeFloor && epoch<=current;
        }
    }
    static class PluginPermissions {
        static final String HOOKS="hooks";static boolean allowed=true;
        static boolean has(String owner,String permission){return allowed;}
    }
    static class GenerationRequest {
        String pluginId="beta",classKey="new"; List<Object> hooks=List.of(new Object());
        ClassLoader priorBuilderLoader,newBuilderLoader;
    }
    static class ClassRecord {final Class<?> clazz; Object handler=new Object();ClassRecord(Class<?> c){clazz=c;}}
    static ClassLoader appClassLoader(){return BuilderLoaderRollback.class.getClassLoader();}
    static ClassRecord newClass(ClassLoader parent) throws Exception {
        ClassLoader loader=new URLClassLoader(new URL[0], parent);
        return new ClassRecord(Proxy.getProxyClass(loader,Runnable.class));
    }
    static String scenario;
    static void transition(String which) {
        if(which.startsWith("safe")) {
            PluginsController c=PluginsController.INSTANCE;
            c.safe=true;c.modeFloor=++c.current;c.safe=false;c.modeFloor=++c.current;
        } else if(which.startsWith("revoke")) PluginPermissions.allowed=false;
        else if(which.toLowerCase(Locale.ROOT).contains("unload")) {
            // Actual release clears old classes/loader even when master and
            // plugin remain enabled (permission reload or developer reload).
            releaseAllForPlugin("beta");
        }
    }
    static ClassRecord doGenerate(GenerationRequest req,ClassLoader ignored,long epoch) throws Exception {
        // Model only DexMaker and class-load machinery. Actual register
        // controls publication. Real JVM generated classes prove that the
        // previous class remains resolvable through its retained loader.
        req.priorBuilderLoader=PLUGIN_LOADERS.get(req.pluginId);
        ClassRecord rec=newClass(req.priorBuilderLoader==null?appClassLoader():req.priorBuilderLoader);
        requireDexBuilderCurrent(req.pluginId,epoch);
        req.newBuilderLoader=rec.clazz.getClassLoader();
        if(scenario.endsWith("Before")) transition(scenario);
        return rec;
    }
    // METHODS
    static void expect(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void deniedDuringRelease() throws Exception {
        java.util.concurrent.atomic.AtomicReference<Throwable> outcome=new java.util.concurrent.atomic.AtomicReference<>();
        CountDownLatch finished=new CountDownLatch(1);
        Thread building=new Thread(()->{
            try{register(new GenerationRequest(),null);}
            catch(Throwable error){outcome.set(error);}
            finally{finished.countDown();}
        });
        building.start();
        try{await(finished);}finally{building.join();}
        expect(outcome.get() instanceof SecurityException&&!CLASSES.containsKey("new")
                &&!PLUGIN_LOADERS.containsKey("beta"),"active release admitted a generation: "+outcome.get());
    }
    public static void main(String[] args) throws Exception {
        for(String test: List.of("normal","safeBefore","safeAfter","revokeBefore","revokeAfter",
                                  "unloadBefore","unloadAfter","emptyUnloadBefore","emptyUnloadAfter")) {
            scenario=test;CLASSES.clear();PLUGIN_CLASSES.clear();PLUGIN_LOADERS.clear();PLUGIN_LOADER_RETIREMENTS.clear();
            PluginsController c=PluginsController.INSTANCE;c.current=c.modeFloor=1;c.safe=false;c.ownerEnabled=true;PluginPermissions.allowed=true;
            ClassRecord old=null;ClassLoader oldLoader=null;
            if(!test.startsWith("empty")) {
                old=newClass(appClassLoader());oldLoader=old.clazz.getClassLoader();
                CLASSES.put("old",old);PLUGIN_CLASSES.computeIfAbsent("beta",k->ConcurrentHashMap.newKeySet()).add("old");
                PLUGIN_LOADERS.put("beta",oldLoader);
            }
            try {register(new GenerationRequest(),oldLoader);expect(test.equals("normal"),"aborted builder returned success: "+test);}
            catch(SecurityException expected){if(test.equals("normal"))throw expected;}
            if(test.equals("normal")) {
                expect(CLASSES.containsKey("new")&&currentLoader("beta").getParent()==oldLoader,
                        "normal builder failed to extend prior class loader");
            } else {
                expect(!CLASSES.containsKey("new"),"retired candidate published: "+test);
                boolean retired=test.toLowerCase(Locale.ROOT).contains("unload");
                if(retired) {
                    expect(!CLASSES.containsKey("old")&&!PLUGIN_LOADERS.containsKey("beta"),
                            "actual release resurrected previous/candidate loader: "+test);
                } else {
                    expect(CLASSES.get("old")==old&&currentLoader("beta")==oldLoader,
                            "surviving prior generated loader lost: "+test);
                    expect(Class.forName(old.clazz.getName(),false,currentLoader("beta"))==old.clazz,
                            "surviving prior class no longer resolvable: "+test);
                }
            }
        }
        // Developer/permission reload keeps owner runtime enabled. Pause
        // actual release after its atomic stamp publication and reject a
        // new worker even with no previous loader/class chain. A second
        // overlapping release must keep admission closed after the first ends.
        scenario="overlap";CLASSES.clear();PLUGIN_CLASSES.clear();PLUGIN_LOADERS.clear();PLUGIN_LOADER_RETIREMENTS.clear();
        PluginsController c=PluginsController.INSTANCE;c.current=c.modeFloor=1;c.safe=false;c.ownerEnabled=true;PluginPermissions.allowed=true;
        Thread first=new Thread(()->releaseAllForPlugin("beta"),"first-release");
        Thread second=new Thread(()->releaseAllForPlugin("beta"),"second-release");
        first.start();await(firstStamped);second.start();await(secondStamped);
        try {
            deniedDuringRelease();
            finishFirstRelease.countDown();first.join();
            deniedDuringRelease();
        } finally {
            finishFirstRelease.countDown();finishSecondRelease.countDown();first.join();second.join();
        }
        scenario="normal";register(new GenerationRequest(),null);
        expect(CLASSES.containsKey("new")&&PLUGIN_LOADERS.containsKey("beta"),
                "settled release did not allow a genuinely new generation");
    }
}
'''.replace("// METHODS", methods)
    with tempfile.TemporaryDirectory() as work:
        path = Path(work) / "BuilderLoaderRollback.java"
        path.write_text(fixture)
        subprocess.run(["java", "-ea", str(path)], check=True)
