"""Real ZIP restore/session ownership with an independently delayed install queue."""
import os
import hashlib
import io
import sys
import json
import zipfile
import warnings
from pathlib import Path
import shutil
import subprocess
import pytest

from java_source import java_block
from plugin_version_fixture import versions_for_fixture

PLUGINS = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"


def _json_jar():
    configured = os.environ.get("MATERIALLESS_ORG_JSON_JAR")
    if configured and Path(configured).is_file():
        return Path(configured)
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    return next(cache.glob("caches/modules-2/files-2.1/org.json/json/*/*/*.jar"), None)


def test_interleaved_restore_sources_settings_and_last_callback_cleanup(tmp_path):
    jar = _json_jar()
    if not shutil.which("java") or jar is None:
        pytest.skip("JDK and cached org.json jar required for isolated host Java test")
    package = tmp_path / "app/exteraless/plugins"
    messenger = tmp_path / "org/telegram/messenger"
    android = tmp_path / "android/content"
    for path in (package, messenger, android):
        path.mkdir(parents=True)
    for name in ("PluginsBackup.java", "PluginVersionRequirements.java"):
        shutil.copy(PLUGINS / name, package)
    (android / "Context.java").write_text("""
package android.content;
import java.io.File;
public class Context {
    public final File root;
    public Context(File root){this.root=root;}
}
""")
    (messenger / "FileLog.java").write_text("""
package org.telegram.messenger;
public class FileLog {
    public static void e(String s,Throwable t){}
    public static void w(String s){}
}
""")
    (messenger / "AndroidUtilities.java").write_text("""
package org.telegram.messenger;
public class AndroidUtilities {
    public static java.io.File getCacheDir(){return null;}
    public static void runOnUIThread(Runnable task){task.run();}
}
""")
    (messenger / "Utilities.java").write_text("""
package org.telegram.messenger;
public class Utilities {
    public interface Callback<T>{void run(T value);}
    public static final Queue globalQueue=new Queue();
    public static class Queue {
        public final java.util.List<Runnable> tasks=new java.util.ArrayList<>();
        public boolean fail;
        public boolean postRunnable(Runnable task){if(fail)return false;tasks.add(task);return true;}
        public void runNext(){tasks.remove(0).run();}
    }
}
""")
    controller = (PLUGINS / "PluginsController.java").read_text()
    methods = "\n".join(java_block(controller, signature) for signature in (
        "void installPluginFromBackup(", "private void applyBackupSettings(",
        "static final class BackupSourceMetadata", "static final class BackupSourceRequest",
        "static final class BackupSourceInspection", "void inspectBackupSources(", "BackupSourceMetadata readBackupSourceMetadata(",
        "String checkBackupInstalledDependency(", "private File soleCanonicalBackupDependency(", "static final class BackupIdentityProof",
        "private boolean hasRegisteredOrCanonicalBackupSource(", "private static String canonicalManagedId(", "private boolean matchesBackupDirectoryFacts(", "BackupIdentityProof inspectOfflineBackupIdentities(",
        "void inspectOfflineBackupIdentitiesAsync(", "PluginsBackup.StopKind backupTrialBlock(",
        "private String checkRequiredPlugins(",
        "public static boolean checkVersionConstraint(", "private static int compareVersions(",
        "private static int parseVersionPart(", "private static void copyFile(",
    ))
    # The actual backup API and actual controller digest/settings adapter are
    # run. Engine/lifecycle installation uses a delayed test sink, not Python.
    (package / "BackupRestoreTest.java").write_text(versions_for_fixture(r'''
package app.exteraless.plugins;
import android.content.Context;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.FileLog;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;
import java.util.zip.*;
import org.json.*;

class PluginSinkGate {
    static boolean plugin;
    static boolean refuseFromPlugin(String what,boolean trusted){return plugin;}
}
class PluginsConstants {
    static final String SDK_VERSION="@SDK_VERSION@",APP_COMPAT_VERSION="@APP_COMPAT_VERSION@",KEY_PLUGIN_ENABLED_PREFIX="enabled_",
        PLUGIN_EXT_PY=".py",PLUGIN_EXT=".plugin",PLUGIN_EXT_ELYX=".elyx",PLUGIN_EXT_EAF=".eaf";
}
class JsonUtils {
    static String optStringOrNull(JSONObject v,String k){return v.has(k)&&!v.isNull(k)?v.optString(k,null):null;}
}
class Plugin {
    String id,version="1.0",loadError;
    boolean enabled,loaded;
    Map<String,String[]> requires=new HashMap<>();
    String getDisplayName(){return id;}
    String getVersion(){return "1";}
}
class PythonPluginsEngine {
    static final PythonPluginsEngine instance=new PythonPluginsEngine();
    final Map<String,String> actualWire=new HashMap<>();
    static PythonPluginsEngine getInstance(){return instance;}
    String readMetadataJsonUncached(String path){
        try {
            String actual=actualWire.get(PluginVersionRequirements.fingerprint(new File(path)));
            if(actual!=null)return actual;
            JSONObject meta=new JSONObject(Files.readString(Path.of(path)));
            return new JSONObject().put("ok",true).put("meta",meta).toString();
        }catch(Exception e){return new JSONObject().put("ok",false).put("error","invalid metadata").toString();}
    }
    void invalidateSettingsMirror(String id){}
}
class SharedPreferences {
    final Map<String,String> values=new HashMap<>();
    boolean fail;
    boolean getBoolean(String key,boolean fallback){return values.containsKey(key)?Boolean.parseBoolean(values.get(key)):fallback;}
    Editor edit(){return new Editor();}
    class Editor {
        final Map<String,String> writes=new HashMap<>();
        boolean clear;
        Editor clear(){clear=true;return this;}
        Editor putString(String key,String value){writes.put(key,value);return this;}
        boolean commit(){if(fail)return false;if(clear)values.clear();values.putAll(writes);return true;}
    }
}
class PluginReplacementState {
    static int failAfter=-1,created;
    static boolean lowSpace;
    static int lowAfterChecks=-1,spaceChecks;
    static Runnable onSourceSnapshot;
    static File snapshotFile(Context context,String prefix,String ext)throws IOException {
        if(failAfter==created++)throw new IOException("injected snapshot failure");
        File dir=new File(context.root,"no_backup/.plugin-replacements/snapshots");
        dir.mkdirs();
        File file=File.createTempFile(prefix,ext,dir);
        if(!ext.equals(".zip")&&onSourceSnapshot!=null){Runnable callback=onSourceSnapshot;onSourceSnapshot=null;callback.run();}
        return new File(file.getPath()){
            @Override public long getUsableSpace(){
                return lowSpace||(lowAfterChecks>=0&&spaceChecks++>=lowAfterChecks)?1024:super.getUsableSpace();
            }
        };
    }
}
class PluginsController {
    interface InstallCallback { void onResult(boolean ok,String error,Plugin plugin); }
    static final PluginsController INSTANCE=new PluginsController();
    static PluginsController getInstance(){return INSTANCE;}
    final ReentrantLock lifecycleMutation=new ReentrantLock();
    final Object replacementSettingsMonitor=new Object();
    final List<Task> jobs=new ArrayList<>();
    final List<Runnable> inspections=new ArrayList<>();
    boolean deferInspection,rejectInspection;
    final Executor fileExecutor=task->{
        if(rejectInspection)throw new IllegalStateException("preflight executor rejected");
        if(deferInspection)inspections.add(task);else task.run();
    };
    final Map<String,SharedPreferences> settings=new HashMap<>();
    final Map<String,String> installed=new HashMap<>();
    final Map<String,Boolean> enabled=new HashMap<>();
    final Map<String,File> installedFiles=new HashMap<>();
    File pluginDirectory;
    static final String[] PLUGIN_FILE_EXTS={".py",".plugin",".elyx",".eaf"};
    File getPluginsDir(){return pluginDirectory;}
    boolean isRegularDirectManagedSource(File f)throws IOException{
        return Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS)
            && f.getCanonicalFile().equals(new File(pluginDirectory.getCanonicalFile(),f.getName()));
    }
    final Map<String,String> knownPaths=new HashMap<>(),verifiedSourceOwners=new HashMap<>();
    final SharedPreferences preferences=new SharedPreferences();
    static final Pattern PLUGIN_ID=Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,31}$");
    static boolean isMetadataIdentity(String id){return id!=null&&(PLUGIN_ID.matcher(id).matches()||id.matches("[A-Za-z0-9_]{2,32}"));}
    boolean recovery, rejectQueue, blockAfterQueue, safeMode, master=true, unloading;
    String replacingPluginId;
    boolean isReplacementRecoveryUnavailable(){return recovery;}
    boolean awaitEngineStarted(){return !recovery;}
    boolean isSafeMode(){return safeMode;}
    boolean isEngineRequested(){return master;}
    boolean isRuntimeDispatchAllowed(){return master&&!safeMode&&!unloading&&!recovery;}
    boolean hasCanonicalFile(String id){
        if(installedFiles.containsKey(id))return true;
        for(String ext:PLUGIN_FILE_EXTS)if(new File(pluginDirectory,id+ext).isFile())return true;
        return false;
    }
    boolean matchesScannedSource(File file,String digest)throws IOException{
        return isRegularDirectManagedSource(file)&&PluginVersionRequirements.matchesReview(file,digest);
    }
    void unlockLifecycleMutation(){lifecycleMutation.unlock();}
    File registeredPluginSourceForReview(String id){return installedFiles.get(id);}
    static Plugin pluginFrom(File file)throws Exception {
        JSONObject meta=new JSONObject(PythonPluginsEngine.getInstance().readMetadataJsonUncached(file.getPath())).getJSONObject("meta");
        Plugin p=new Plugin();p.id=meta.optString("id");p.version=meta.optString("version","1.0");
        JSONObject deps=meta.optJSONObject("requires");
        if(deps!=null)for(Iterator<String> it=deps.keys();it.hasNext();){String dep=it.next();p.requires.put(dep,new String[]{JsonUtils.optStringOrNull(deps.getJSONObject(dep),"min_version"),null});}
        p.loadError=PluginVersionRequirements.error(JsonUtils.optStringOrNull(meta,"app_version"),JsonUtils.optStringOrNull(meta,"sdk_version"),false);
        return p;
    }
    Plugin getPlugin(String id){try {
        File file=installedFiles.get(id);if(file==null)return null;Plugin p=pluginFrom(file);
        p.enabled=enabled.getOrDefault(id,false);return p;
    }catch(Exception e){return null;}}
    static class MetadataRead { final Plugin plugin;final boolean invalidSource;final String digest;
        MetadataRead(Plugin p,boolean bad,String hash){plugin=p;invalidSource=bad;digest=hash;} }
    java.util.function.Consumer<File> afterProofRead;
    MetadataRead readPluginMetadataForScan(File file){try{
        MetadataRead read=new MetadataRead(pluginFrom(file),false,PluginVersionRequirements.fingerprint(file));
        if(afterProofRead!=null)afterProofRead.accept(file);
        return read;
    }catch(Exception e){return null;}}
    List<Plugin> getPluginsSnapshot(){return Collections.emptyList();}
    String getPluginPath(String id){return null;}
    String exportPluginSettings(String id){return "{}";}
    SharedPreferences pluginPrefs(String id){return settings.computeIfAbsent(id,k->new SharedPreferences());}
    void requireSettingsMutation(String id){
        if(!lifecycleMutation.isHeldByCurrentThread()||!Objects.equals(id,replacingPluginId))throw new IllegalStateException("busy");
    }
    static void deliver(InstallCallback callback,boolean ok,String error,Plugin p){if(callback!=null)callback.onResult(ok,error,p);}
    static class Task {
        final File source;final String id,digest;final boolean enable;final Runnable settings;final InstallCallback callback;
        Task(File source,String id,String digest,boolean enable,Runnable settings,InstallCallback callback){
            this.source=source;this.id=id;this.digest=digest;this.enable=enable;this.settings=settings;this.callback=callback;
        }
    }
    // A deliberately separately delayed sink. Its source integrity check is
    // mirrored from the real controller stage; the actual full journal install
    // path is exercised by test_plugin_app_compatibility.
    private void installPlugin(File source,boolean enable,boolean keepEnabledState,String expectedId,
                               String reviewedFileDigest,String approvedAppVersionDigest,Runnable applyReviewedPermissions,boolean backupRestore,InstallCallback callback){
        if(rejectQueue){rejectQueue=false;throw new IllegalStateException("injected queue rejection");}
        if(!backupRestore||keepEnabledState||approvedAppVersionDigest!=null)throw new AssertionError("backup gained compatibility consent");
        jobs.add(new Task(source,expectedId,reviewedFileDigest,enable,applyReviewedPermissions,callback));
        if(blockAfterQueue){blockAfterQueue=false;recovery=true;}
    }
    boolean runJob(Task job)throws Exception {
        File stage=File.createTempFile("controller-copy-",".py",job.source.getParentFile());
        lifecycleMutation.lock();
        replacingPluginId=job.id;
        boolean ok=false;String error="rejected";
        try {
            copyFile(job.source,stage);
            if(!PluginVersionRequirements.matchesReview(stage,job.digest)){error="source changed";return false;}
            JSONObject meta=new JSONObject(PythonPluginsEngine.getInstance().readMetadataJsonUncached(stage.getPath())).getJSONObject("meta");
            if(!job.id.equals(meta.optString("id"))){error="ID changed";return false;}
            BackupIdentityProof proof=inspectOfflineBackupIdentities(List.of(job.id));
            PluginsBackup.StopKind blocked=backupTrialBlock(job.id,job.enable,proof);
            if(blocked!=PluginsBackup.StopKind.NONE){error=PluginsBackup.blockReason(blocked,job.id);return false;}
            if(job.enable&&isRuntimeDispatchAllowed()){
                String missing=checkRequiredPlugins(pluginFrom(stage));
                if(missing!=null){error=missing;return false;}
            }
            if(job.settings!=null)job.settings.run();
            installed.put(job.id,meta.optString("body"));
            enabled.put(job.id,job.enable);
            preferences.values.put("enabled_"+job.id,Boolean.toString(job.enable));
            File dest=new File(pluginDirectory,job.id+".py");
            Files.copy(stage.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING);installedFiles.put(job.id,dest);knownPaths.put(job.id,dest.getPath());
            ok=true;
            return true;
        }catch(Exception e){error=e.getMessage();return false;}
        finally{
            replacingPluginId=null;
            lifecycleMutation.unlock();
            stage.delete();
            deliver(job.callback,ok,ok?null:error,null);
        }
    }
    // CONTROLLER METHODS
}
public class BackupRestoreTest {
    static void expect(boolean b,String why){if(!b)throw new AssertionError(why);}
    static JSONObject entry(String id,String name,boolean enabled,String settings)throws Exception {
        return new JSONObject().put("id",id).put("name",name).put("file","plugins/"+id+".py")
            .put("enabled",enabled).put("settings",new JSONObject().put("value",settings));
    }
    static byte[] backup(String body,boolean enabled,boolean two,boolean duplicate)throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(bytes)){
            JSONArray entries=new JSONArray().put(entry("shared",body,enabled,"settings-"+body));
            put(zip,"plugins/shared.py",new JSONObject().put("id","shared").put("body",body).toString());
            if(two){
                entries.put(entry("zsecond","zsecond",false,"settings-zsecond"));
                put(zip,"plugins/zsecond.py",new JSONObject().put("id","zsecond").put("body","zsecond").toString());
            }
            if(duplicate)entries.put(entry("shared","duplicate",true,"wrong"));
            put(zip,"manifest.json",new JSONObject().put("format","exteraless-plugins").put("version",1).put("plugins",entries).toString());
        }
        return bytes.toByteArray();
    }
    // Metadata wire fixture for structured sources. The actual controller
    // calls its non-executing parser before planning, then verifies digest/ID.
    static JSONObject source(String id,String version,String required,String min)throws Exception{
        JSONObject meta=new JSONObject().put("id",id).put("version",version).put("body",id+"-"+version);
        if(required!=null){
            JSONObject need=new JSONObject();if(min!=null)need.put("min_version",min);
            meta.put("requires",new JSONObject().put(required,need));
        }
        return meta;
    }
    static byte[] structuredBackup(JSONObject[] sources,boolean[] enabled)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(bytes)){
            JSONArray entries=new JSONArray();
            for(int i=0;i<sources.length;i++){
                JSONObject meta=sources[i];String id=meta.getString("id");
                JSONObject item=entry(id,id,enabled[i],"settings-"+id);
                item.put("file","plugins/"+id+".elyx");entries.put(item);
                put(zip,"plugins/"+id+".elyx",meta.toString());
            }
            put(zip,"manifest.json",new JSONObject().put("format","exteraless-plugins").put("version",1).put("plugins",entries).toString());
        }
        return bytes.toByteArray();
    }
    static boolean hasFailure(PluginsBackup.ImportResult result,String id,String fragment){
        return result.failures.stream().anyMatch(f->f.id.equals(id)&&f.reason.contains(fragment));
    }
    // Real outer ZIP: two manifest entries, with the second source absent
    // (or a directory-only lookalike). No source should be restored from it.
    static byte[] incompleteBackup(String present,String missing,boolean depends,boolean directory,boolean invalidRecord)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(bytes)){
            JSONObject first=entry(present,present,true,"new-"+present).put("file","plugins/"+present+".elyx");
            JSONObject second=entry(missing,missing,true,"new-"+missing).put("file","plugins/"+missing+".elyx");
            JSONArray manifestEntries=new JSONArray().put(first).put(invalidRecord?JSONObject.NULL:second);
            put(zip,"plugins/"+present+".elyx",source(present,"1.0",depends?missing:null,null).toString());
            if(directory)put(zip,"plugins/"+missing+".elyx/","");
            put(zip,"manifest.json",new JSONObject().put("format","exteraless-plugins").put("version",1)
                    .put("plugins",manifestEntries).toString());
        }
        return bytes.toByteArray();
    }
    static void put(ZipOutputStream out,String name,String text)throws Exception{
        out.putNextEntry(new ZipEntry(name));out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));out.closeEntry();
    }
    static Set<String> files(Context context)throws Exception{
        File dir=new File(context.root,"no_backup/.plugin-replacements/snapshots");
        if(!dir.exists())return Collections.emptySet();
        return new HashSet<>(Arrays.asList(dir.list()));
    }
    static PluginsBackup.RestoreSession prepare(Context context,byte[] source){
        return PluginsBackup.prepareRestore(context,new ByteArrayInputStream(source));
    }
    public static void main(String[] args)throws Exception{
        Context context=new Context(new File(args[0]));
        PluginsController c=PluginsController.INSTANCE;
        c.pluginDirectory=Files.createDirectory(Path.of(args[0],"installed-plugins")).toFile();
        // Recreate the original race: two backups are selected while the
        // controller hasn't copied the first source yet. Both claim same ID.
        File pickerFile=new File(context.root,"picker.zip");
        Files.write(pickerFile.toPath(),backup("A",false,true,false));
        PluginsBackup.RestoreSession a;
        try(InputStream in=new FileInputStream(pickerFile)){a=PluginsBackup.prepareRestore(context,in);}
        expect(a!=null&&a.getEntries().size()==2&&a.getEntries().get(0).name.equals("A"),"first preview");
        Set<String> aFiles=files(context);expect(aFiles.size()==1&&aFiles.iterator().next().endsWith(".zip"),
                "first preview expanded unapproved sources");
        Files.write(pickerFile.toPath(),backup("B",true,false,false));
        PluginsBackup.RestoreSession b;
        try(InputStream in=new FileInputStream(pickerFile)){b=PluginsBackup.prepareRestore(context,in);}
        expect(b!=null&&b.getEntries().get(0).name.equals("B")&&files(context).size()==2,"second preview collided/expanded");
        Set<String> bFiles=files(context);bFiles.removeAll(aFiles);expect(bFiles.size()==1,"distinct archive ownership");
        try{a.getEntries().clear();throw new AssertionError("mutable preview");}catch(UnsupportedOperationException expected){}
        List<String> results=new ArrayList<>();
        expect(a.importAll(r->results.add("A:"+r.imported+"/"+r.total)),"first submit");
        expect(b.importAll(r->results.add("B:"+r.imported+"/"+r.total)),"second submit");
        a.discard();b.discard(); // dialog auto-dismiss after confirmation
        expect(!a.importAll(r->results.add("duplicate"))&&files(context).size()==2,"duplicate/dismiss killed queued session");
        Utilities.globalQueue.runNext();
        aFiles=files(context);aFiles.removeAll(bFiles);
        expect(aFiles.size()==3&&c.jobs.size()==1,"only first confirmed source may be queued");
        Utilities.globalQueue.runNext();
        bFiles=files(context);bFiles.removeAll(aFiles);
        expect(aFiles.size()==3&&bFiles.size()==2&&c.jobs.size()==2&&results.isEmpty(),"unexpected early completion or source ownership collision");
        PluginsController.Task a1=c.jobs.get(0),b1=c.jobs.get(1);
        expect(a1.id.equals("shared")&&b1.id.equals("shared")&&!a1.source.equals(b1.source)&&!a1.digest.equals(b1.digest),"same-ID queued collision");
        expect(c.runJob(a1)&&c.installed.get("shared").equals("A")&&!c.enabled.get("shared")
                &&c.pluginPrefs("shared").values.get("value").equals("settings-A"),"first source/settings/enable mixed with second");
        expect(files(context).containsAll(aFiles)&&files(context).containsAll(bFiles)&&results.isEmpty(),"early first callback deleted later staged source");
        expect(c.runJob(b1)&&c.installed.get("shared").equals("B")&&c.enabled.get("shared")
                &&c.pluginPrefs("shared").values.get("value").equals("settings-B"),"second source/settings/enable mismatched");
        expect(files(context).equals(aFiles)&&results.equals(List.of("B:1/1")),"second cleanup deleted first session or leaked");
        // Failed trial callback and duplicate callback must complete once and
        // retain prior settings; no other session files can be removed.
        expect(c.jobs.size()==3,"next source did not wait for first callback");
        PluginsController.Task a2=c.jobs.get(2);
        c.pluginPrefs("zsecond").values.put("value","prior");
        c.pluginPrefs("zsecond").fail=true;
        expect(!c.runJob(a2)&&c.pluginPrefs("zsecond").values.get("value").equals("prior")
                &&!c.installed.containsKey("zsecond"),"settings commit failure reported success");
        a2.callback.onResult(true,null,null);
        expect(files(context).isEmpty()&&results.equals(List.of("B:1/1","A:1/2")),"last/failure/duplicate cleanup incorrect");

        // The archive itself is the reviewed pre-confirmation snapshot.
        // Replacing its bytes under the same name must not bind A's manifest
        // settings to B's sources when confirmed.
        PluginsBackup.RestoreSession changedArchive=prepare(context,backup("archive A",false,false,false));
        Set<String> archiveOnly=files(context);expect(archiveOnly.size()==1,"preview expanded source");
        File archivePath=new File(new File(context.root,"no_backup/.plugin-replacements/snapshots"),archiveOnly.iterator().next());
        Files.write(archivePath.toPath(),backup("archive B",true,false,false));
        expect(changedArchive.importAll(r->results.add("archive:"+r.imported+"/"+r.total)),"archive tamper submit");
        Utilities.globalQueue.runNext();
        expect(c.jobs.size()==3&&files(context).isEmpty()&&results.contains("archive:0/1")
                &&c.installed.get("shared").equals("B")&&c.pluginPrefs("shared").values.get("value").equals("settings-B"),
                "changed confirmed archive was expanded or mixed settings");

        // A private archive changed after the initial worker proof must also
        // discard all partially extracted sources before queuing any install.
        PluginsBackup.RestoreSession mid=prepare(context,backup("mid A",false,true,false));
        Set<String> midFile=files(context);expect(midFile.size()==1,"mid fixture preview");
        File midArchive=new File(new File(context.root,"no_backup/.plugin-replacements/snapshots"),midFile.iterator().next());
        byte[] replacement=backup("mid B",true,true,false);
        PluginReplacementState.onSourceSnapshot=()->{
            // The first extraction is completed before the second callback.
            PluginReplacementState.onSourceSnapshot=()->{try{Files.write(midArchive.toPath(),replacement);}catch(IOException e){throw new RuntimeException(e);}};
        };
        expect(mid.importAll(r->results.add("mid:"+r.imported+"/"+r.total)),"mid archive claim");
        Utilities.globalQueue.runNext();
        expect(c.jobs.size()==3&&files(context).isEmpty()&&results.contains("mid:0/2"),
                "mid-extraction archive change queued partial mixed restore");

        // A mutated queued source with the same ID cannot inherit reviewed
        // settings/enable; the controller rejects the expected digest.
        PluginsBackup.RestoreSession changed=prepare(context,backup("C",false,false,false));
        expect(changed.importAll(r->results.add("C:"+r.imported+"/"+r.total)),"changed submit");
        Utilities.globalQueue.runNext();
        PluginsController.Task mutation=c.jobs.get(3);
        Files.writeString(mutation.source.toPath(),new JSONObject().put("id","shared").put("body","changed").toString());
        expect(!c.runJob(mutation)&&c.installed.get("shared").equals("B")
                &&c.pluginPrefs("shared").values.get("value").equals("settings-B")&&c.enabled.get("shared")
                &&files(context).isEmpty()&&results.contains("C:0/1"),"digest mismatch mutated installed state");

        // Unconfirmed dismissal and failures must clean their own files.
        PluginsBackup.RestoreSession cancel=prepare(context,backup("D",false,false,false));
        cancel.discard();cancel.discard();
        expect(!cancel.importAll(r->{})&&files(context).isEmpty(),"cancelled restore retained authority/files");
        int jobsBeforeIncomplete=c.jobs.size();
        expect(prepare(context,incompleteBackup("present_only","missing_source",false,false,false))==null
                &&c.jobs.size()==jobsBeforeIncomplete&&files(context).isEmpty()&&!c.installed.containsKey("present_only"),
                "manifest declared missing source but preview silently discarded it");
        expect(prepare(context,incompleteBackup("present_only","missing_source",false,true,false))==null
                &&c.jobs.size()==jobsBeforeIncomplete&&files(context).isEmpty(),
                "directory-only source satisfied a missing exact file entry");
        expect(prepare(context,incompleteBackup("present_only","missing_source",false,false,true))==null
                &&c.jobs.size()==jobsBeforeIncomplete&&files(context).isEmpty(),
                "invalid manifest record silently discarded instead of rejecting incomplete backup");
        expect(prepare(context,backup("dup",true,false,true))==null&&files(context).isEmpty(),"duplicate manifest authorized or leaked");
        expect(prepare(context,Files.readAllBytes(Path.of(args[1])))==null&&files(context).isEmpty(),"duplicate ZIP member authorized or leaked");
        expect(prepare(context,new byte[]{1,2,3})==null&&files(context).isEmpty(),"invalid archive leaked");
        PluginReplacementState.failAfter=PluginReplacementState.created+1;
        PluginsBackup.RestoreSession extractFailure=prepare(context,backup("E",true,false,false));
        expect(extractFailure!=null&&files(context).size()==1&&extractFailure.importAll(r->results.add("E:"+r.imported+"/"+r.total)),
                "extraction failure fixture preview");
        Utilities.globalQueue.runNext();
        expect(results.contains("E:0/1")&&files(context).isEmpty(),"extraction failure cleanup");
        PluginReplacementState.failAfter=-1;
        // An unavailable free-space budget must clean an incomplete archive
        // before any confirmation and an incomplete source after claim.
        PluginReplacementState.lowSpace=true;
        expect(prepare(context,backup("low",true,false,false))==null&&files(context).isEmpty(),"low-space preview left staged data");
        PluginReplacementState.lowSpace=false;
        PluginReplacementState.spaceChecks=0;PluginReplacementState.lowAfterChecks=1;
        expect(PluginsBackup.prepareRestore(context,new ByteArrayInputStream(new byte[2*1024*1024]))==null
                &&files(context).isEmpty()&&PluginReplacementState.spaceChecks>=2,"partial low-space archive copy not cleaned");
        PluginReplacementState.lowAfterChecks=-1;
        PluginsBackup.RestoreSession low=prepare(context,backup("low",true,false,false));
        PluginReplacementState.lowSpace=true;
        expect(low.importAll(r->results.add("low:"+r.imported+"/"+r.total)),"low-space claim");
        Utilities.globalQueue.runNext();
        PluginReplacementState.lowSpace=false;
        expect(results.contains("low:0/1")&&files(context).isEmpty(),"low-space extraction left staged data or reported success");
        PluginsBackup.RestoreSession queueFailure=prepare(context,backup("F",true,false,false));
        Utilities.globalQueue.fail=true;
        expect(queueFailure.importAll(r->results.add("F:"+r.imported+"/"+r.total))&&files(context).isEmpty()
                &&results.contains("F:0/1"),"batch queue refusal leaked");
        Utilities.globalQueue.fail=false;
        PluginsBackup.RestoreSession controllerFailure=prepare(context,backup("G",true,true,false));
        c.rejectQueue=true;
        expect(controllerFailure.importAll(r->results.add("G:"+r.imported+"/"+r.total)),"controller failure submit");
        Utilities.globalQueue.runNext();
        expect(!files(context).isEmpty()&&!results.contains("G:0/2"),"one enqueue failure discarded other queued file");
        c.pluginPrefs("zsecond").fail=false;
        expect(c.runJob(c.jobs.get(4))&&files(context).isEmpty()&&results.contains("G:1/2"),"controller queue failure completion/cleanup");

        c.recovery=true;
        expect(prepare(context,backup("H",true,false,false))==null&&files(context).isEmpty(),"staging ran during startup recovery");
        c.recovery=false;
        // A confirmed backup waiting on its separate worker must not expand
        // or queue anything if recovery became blocked after it was claimed.
        PluginsBackup.RestoreSession blocked=prepare(context,backup("blocked",true,true,false));
        int snapshots=PluginReplacementState.created,jobsBefore=c.jobs.size();
        expect(blocked.importAll(r->results.add("blocked:"+r.imported+"/"+r.total)),"blocked fixture claim");
        c.recovery=true;
        Utilities.globalQueue.runNext();
        expect(PluginReplacementState.created==snapshots&&c.jobs.size()==jobsBefore&&files(context).isEmpty()
                &&results.contains("blocked:0/2"),"blocked worker expanded or queued sources, or failed to clean");
        c.recovery=false;
        // If recovery blocks during the second extraction, discard every
        // unsubmitted partial source, including the first successful one.
        PluginsBackup.RestoreSession blockedMid=prepare(context,backup("blocked mid",true,true,false));
        PluginReplacementState.onSourceSnapshot=()->{
            PluginReplacementState.onSourceSnapshot=()->c.recovery=true;
        };
        expect(blockedMid.importAll(r->results.add("blocked-mid:"+r.imported+"/"+r.total)),"blocked mid fixture claim");
        Utilities.globalQueue.runNext();
        expect(c.jobs.size()==jobsBefore&&files(context).isEmpty()&&results.contains("blocked-mid:0/2"),
                "mid-extraction recovery closure queued partial sources");
        c.recovery=false;
        // If one source was already submitted, a newly blocked gate fails
        // only remaining entries. Await the actual submitted callback before cleanup.
        PluginsBackup.RestoreSession blockedQueue=prepare(context,backup("blocked queue",true,true,false));
        c.blockAfterQueue=true;
        expect(blockedQueue.importAll(r->results.add("blocked-queue:"+r.imported+"/"+r.total)),"blocked queue fixture claim");
        Utilities.globalQueue.runNext();
        expect(c.jobs.size()==jobsBefore+1&&!files(context).isEmpty()&&!results.contains("blocked-queue:0/2"),
                "blocked enqueue lost submitted source or queued after recovery closure");
        c.jobs.get(jobsBefore).callback.onResult(false,"recovery blocked",null);
        expect(files(context).isEmpty()&&results.contains("blocked-queue:0/2"),"blocked remaining counters or callback cleanup broken");
        c.recovery=false;
        // Preview staging itself must not publish a confirmation after the
        // recovery gate closes during its archive copy.
        InputStream interrupted=new FilterInputStream(new ByteArrayInputStream(backup("interrupted",true,false,false))){
            @Override public int read(byte[] b,int off,int len)throws IOException{
                int read=super.read(b,off,len);if(read>0)c.recovery=true;return read;
            }
        };
        expect(PluginsBackup.prepareRestore(context,interrupted)==null&&files(context).isEmpty(),"recovery closure exposed incomplete preview");
        c.recovery=false;
        PluginSinkGate.plugin=true;
        expect(prepare(context,backup("I",true,false,false))==null,"plugin caller prepared host restore");
        PluginSinkGate.plugin=false;
        PluginsBackup.RestoreSession held=prepare(context,backup("I",true,false,false));
        PluginSinkGate.plugin=true;
        expect(!held.importAll(r->{}),"plugin caller submitted host restore");
        held.discard();expect(!files(context).isEmpty(),"plugin caller discarded host restore");
        PluginSinkGate.plugin=false;held.discard();expect(files(context).isEmpty(),"host cleanup");

        // A manifest may list a dependent before its prerequisite. Plan from
        // the verified structured source, not the manifest list order.
        List<PluginsBackup.ImportResult> reports=new ArrayList<>();
        int before=c.jobs.size();
        PluginsBackup.RestoreSession reversed=prepare(context,structuredBackup(new JSONObject[]{
                source("dependent","1.0","required","2.0"),source("required","2.1",null,null)},new boolean[]{true,true}));
        c.deferInspection=true;
        expect(reversed.importAll(reports::add),"reverse dependency claim");
        Utilities.globalQueue.runNext();
        expect(c.jobs.size()==before&&c.inspections.size()==1&&files(context).size()==3,
                "global worker installed or lost sources before deferred IO preflight");
        c.deferInspection=false;c.inspections.remove(0).run();
        expect(c.jobs.size()==before+1&&c.jobs.get(before).id.equals("required")&&reports.isEmpty(),
                "dependent queued before verified prerequisite");
        c.deferInspection=true;
        expect(c.runJob(c.jobs.get(before))&&c.jobs.size()==before+1&&c.inspections.size()==1,"next plugin queued before acknowledged IO continuation");
        c.deferInspection=false;c.inspections.remove(0).run();
        expect(c.jobs.size()==before+2&&c.jobs.get(before+1).id.equals("dependent"),"dependent not queued after successful prerequisite");
        expect(c.runJob(c.jobs.get(before+1))&&reports.get(0).imported==2&&reports.get(0).failures.isEmpty()
                &&files(context).isEmpty(),"reverse order restore failed");

        // Rejecting the controller's preflight task must not leave the
        // claimed session stranded or issue an unverified installation.
        before=c.jobs.size();reports.clear();c.rejectInspection=true;
        PluginsBackup.RestoreSession noInspection=prepare(context,structuredBackup(new JSONObject[]{
                source("preflight_rejected","1.0",null,null)},new boolean[]{true}));
        expect(noInspection.importAll(reports::add),"rejected inspect claim");Utilities.globalQueue.runNext();
        c.rejectInspection=false;
        expect(c.jobs.size()==before&&files(context).isEmpty()&&reports.get(0).preflightBlocked
                &&hasFailure(reports.get(0),"preflight_rejected","preflight executor rejected"),"rejected IO preflight leaked or queued");
        // A gate closure while metadata inspection waits on the IO queue
        // cancels before the first installation even after sources were extracted.
        before=c.jobs.size();reports.clear();c.deferInspection=true;
        PluginsBackup.RestoreSession stoppedInspect=prepare(context,structuredBackup(new JSONObject[]{
                source("inspection_blocked","1.0",null,null)},new boolean[]{true}));
        expect(stoppedInspect.importAll(reports::add),"blocked inspect claim");Utilities.globalQueue.runNext();
        expect(c.inspections.size()==1&&c.jobs.size()==before,"inspection not deferred");
        c.recovery=true;c.deferInspection=false;c.inspections.remove(0).run();
        expect(c.jobs.size()==before&&files(context).isEmpty()&&reports.get(0).stopKind==PluginsBackup.StopKind.RECOVERY
                &&reports.get(0).preflightBlocked,"blocked IO preflight leaked or queued");
        c.recovery=false;

        // The same dependency plan is driven by actual Elyx ZIP source bytes.
        // The Java bridge stand-in returns the real Python parser output keyed
        // by exact digest, never dependency metadata from the outer manifest.
        JSONObject wireMap=new JSONObject(Files.readString(Path.of(args[3])));
        for(Iterator<String> it=wireMap.keys();it.hasNext();){String hash=it.next();PythonPluginsEngine.getInstance().actualWire.put(hash,wireMap.getString(hash));}
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession actualReverse=prepare(context,Files.readAllBytes(Path.of(args[2])));
        expect(actualReverse.importAll(reports::add),"actual Elyx reverse dependency claim");Utilities.globalQueue.runNext();
        expect(c.jobs.size()==before+1&&c.jobs.get(before).id.equals("elyx_required")&&c.runJob(c.jobs.get(before)),
                "actual Elyx prerequisite was not queued first");
        expect(c.jobs.size()==before+2&&c.jobs.get(before+1).id.equals("elyx_dependent")&&c.runJob(c.jobs.get(before+1))
                &&reports.get(0).imported==2&&reports.get(0).failures.isEmpty()&&files(context).isEmpty(),
                "actual Elyx reverse dependency restore failed");

        // The requested prerequisite is installed and compatible already, but
        // this backup explicitly declares its replacement. A missing ZIP
        // member must never make that requested ID disappear and silently
        // substitute the installed version for the missing backup source.
        int beforeMissingRequested=c.jobs.size();
        String previousRequired=c.installed.get("elyx_required");
        Map<String,String> previousRequiredSettings=new HashMap<>(c.pluginPrefs("elyx_required").values);
        expect(previousRequired!=null&&c.enabled.get("elyx_required"),"installed prerequisite fixture unavailable");
        expect(prepare(context,incompleteBackup("missing_requested_child","elyx_required",true,false,false))==null,
                "missing requested prerequisite incorrectly produced a restorable preview");
        expect(c.jobs.size()==beforeMissingRequested&&Utilities.globalQueue.tasks.isEmpty()&&files(context).isEmpty()
                &&!c.installed.containsKey("missing_requested_child")
                &&Objects.equals(previousRequired,c.installed.get("elyx_required"))
                &&previousRequiredSettings.equals(c.pluginPrefs("elyx_required").values)&&c.enabled.get("elyx_required"),
                "incomplete manifest substituted installed prerequisite or changed state");

        // A failed prerequisite must not cause a dependent to trial against
        // old/missing code. An unrelated source may still restore, with reasons.
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession failedDep=prepare(context,structuredBackup(new JSONObject[]{
                source("childbad","1.0","parentbad",null),source("parentbad","1.0",null,null),
                source("zindependent","1.0",null,null)},new boolean[]{true,true,false}));
        c.pluginPrefs("parentbad").fail=true;
        expect(failedDep.importAll(reports::add),"failed prerequisite claim");
        Utilities.globalQueue.runNext();
        expect(c.jobs.get(before).id.equals("parentbad")&&!c.runJob(c.jobs.get(before)),"failed prerequisite fixture");
        c.pluginPrefs("parentbad").fail=false;
        expect(c.jobs.size()==before+2&&c.jobs.get(before+1).id.equals("zindependent")&&c.runJob(c.jobs.get(before+1)),
                "failed prerequisite did not skip dependent or preserve independent source");
        expect(reports.get(0).imported==1&&hasFailure(reports.get(0),"childbad","parentbad")
                &&hasFailure(reports.get(0),"parentbad","failed to restore plugin settings")&&files(context).isEmpty(),"actual per-entry failure reasons missing");

        // Cycles, missing dependencies, disabled dependencies, too-old backup
        // prerequisites and an app-floor mismatch fail clearly before trial.
        before=c.jobs.size();reports.clear();
        JSONObject incompatible=source("incompatible","1.0",null,null).put("app_version",">=@FUTURE_APP_VERSION@");
        PluginsBackup.RestoreSession invalidDeps=prepare(context,structuredBackup(new JSONObject[]{
                source("cycle_a","1.0","cycle_b",null),source("cycle_b","1.0","cycle_a",null),
                source("missing_child","1.0","not_installed",null),source("disabled_child","1.0","disabled_parent",null),
                source("disabled_parent","1.0",null,null),source("old_child","1.0","old_parent","3.0"),
                source("old_parent","2.0",null,null),source("disabled_missing","1.0","not_installed",null),incompatible
            },new boolean[]{true,true,true,true,false,true,true,false,true}));
        expect(invalidDeps.importAll(reports::add),"invalid dependency claim");
        Utilities.globalQueue.runNext();
        int at=before;
        while(reports.isEmpty()){
            expect(c.jobs.size()==at+1,"more than one installation in flight");
            expect(c.runJob(c.jobs.get(at++)),"eligible source failed");
        }
        PluginsBackup.ImportResult invalid=reports.get(0);
        expect(invalid.imported==3&&invalid.failures.size()==6&&invalid.stopKind==PluginsBackup.StopKind.NONE
                &&hasFailure(invalid,"cycle_a","cycle")&&hasFailure(invalid,"cycle_b","cycle")
                &&hasFailure(invalid,"missing_child","not_installed")&&hasFailure(invalid,"disabled_child","disabled")
                &&hasFailure(invalid,"old_child","3.0")&&hasFailure(invalid,"incompatible","requires app")
                &&c.installed.containsKey("disabled_missing")&&!c.enabled.get("disabled_missing")&&files(context).isEmpty(),
                "dependency/cycle/compatibility reason missing or disabled source wrongly blocked");

        // Dependencies outside the backup are checked from exact registered
        // metadata and enabled state, rather than a backup's manifest claims.
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession external=prepare(context,structuredBackup(new JSONObject[]{
                source("external_child","1.0","required","2.0")},new boolean[]{true}));
        expect(external.importAll(reports::add),"external prerequisite claim");Utilities.globalQueue.runNext();
        expect(c.jobs.size()==before+1&&c.runJob(c.jobs.get(before))&&reports.get(0).imported==1,"verified installed prerequisite rejected");
        File requiredFile=c.installedFiles.get("required");Files.writeString(requiredFile.toPath(),source("required","1.0",null,null).toString());
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession externalOld=prepare(context,structuredBackup(new JSONObject[]{
                source("external_old","1.0","required","2.0")},new boolean[]{true}));
        expect(externalOld.importAll(reports::add),"old installed prerequisite claim");Utilities.globalQueue.runNext();
        expect(c.jobs.size()==before&&reports.get(0).imported==0&&hasFailure(reports.get(0),"external_old","installed 1.0")&&files(context).isEmpty(),
                "stale installed prerequisite version accepted");

        // Whole-batch mode preflight holds even an otherwise installable
        // independent entry when an enabled existing replacement needs a trial.
        for(boolean safe:new boolean[]{false,true}){
            before=c.jobs.size();reports.clear();c.master=safe;c.safeMode=safe;
            PluginsBackup.RestoreSession heldMode=prepare(context,structuredBackup(new JSONObject[]{
                    source("aaa_new","1.0",null,null),source("shared","2.0",null,null)},new boolean[]{true,true}));
            expect(heldMode.importAll(reports::add),"mode hold claim");Utilities.globalQueue.runNext();
            PluginsBackup.ImportResult heldResult=reports.get(0);
            expect(c.jobs.size()==before&&heldResult.imported==0&&heldResult.preflightBlocked&&heldResult.failures.size()==2
                    &&heldResult.stopKind==(safe?PluginsBackup.StopKind.SAFE_MODE:PluginsBackup.StopKind.ENGINE_OFF)
                    &&!c.installed.containsKey("aaa_new")&&c.installed.get("shared").equals("B")&&files(context).isEmpty(),
                    "mode preflight silently partially installed or hid reason");
        }
        c.master=true;c.safeMode=false;
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession modeChanged=prepare(context,structuredBackup(new JSONObject[]{
                source("aaa_mode","1.0",null,null),source("shared","2.0",null,null)},new boolean[]{false,true}));
        expect(modeChanged.importAll(reports::add),"mode transition claim");Utilities.globalQueue.runNext();
        c.deferInspection=true;
        expect(c.jobs.size()==before+1&&c.jobs.get(before).id.equals("aaa_mode")&&c.runJob(c.jobs.get(before))
                &&c.inspections.size()==1,"first independent restore failed or continuation not deferred");
        c.master=false;c.deferInspection=false;c.inspections.remove(0).run();
        expect(c.jobs.size()==before+1&&reports.get(0).imported==1&&!reports.get(0).preflightBlocked
                &&reports.get(0).stopKind==PluginsBackup.StopKind.ENGINE_OFF&&c.installed.get("shared").equals("B")&&files(context).isEmpty(),
                "mode changed mid-batch yet queued enabled replacement");
        c.master=true;
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession lateMode=prepare(context,structuredBackup(new JSONObject[]{
                source("shared","2.0",null,null)},new boolean[]{true}));
        expect(lateMode.importAll(reports::add),"late mode claim");Utilities.globalQueue.runNext();
        c.safeMode=true;
        expect(c.jobs.size()==before+1&&!c.runJob(c.jobs.get(before))&&reports.get(0).stopKind==PluginsBackup.StopKind.SAFE_MODE
                &&!reports.get(0).preflightBlocked&&c.installed.get("shared").equals("B")&&files(context).isEmpty(),
                "mode change between queue and install accepted enabled replacement");
        c.safeMode=false;c.master=false;
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession offAllowed=prepare(context,structuredBackup(new JSONObject[]{
                source("brandnew","1.0",null,null),source("shared","3.0",null,null)},new boolean[]{true,false}));
        expect(offAllowed.importAll(reports::add),"off valid claim");Utilities.globalQueue.runNext();
        int done=before;while(reports.isEmpty()){expect(c.runJob(c.jobs.get(done++)),"off safe restore failed");}
        expect(reports.get(0).imported==2&&reports.get(0).stopKind==PluginsBackup.StopKind.NONE
                &&c.enabled.get("brandnew")&&!c.enabled.get("shared")&&files(context).isEmpty(),"disabled/new restore wrongly blocked while off");

        // A cold OFF registry has not registered this real canonical dep yet.
        // Verify its exact disk metadata and stored enable, never guess a legacy ID.
        File cold=new File(c.pluginDirectory,"coldbase.elyx");
        Files.writeString(cold.toPath(),source("coldbase","2.1",null,null).toString());
        expect(c.getPlugin("coldbase")==null,"cold registry fixture accidentally registered");
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession coldValid=prepare(context,structuredBackup(new JSONObject[]{
                source("cold_child","1.0","coldbase","2.0")},new boolean[]{true}));
        expect(coldValid.importAll(reports::add),"cold dependency claim");Utilities.globalQueue.runNext();
        expect(c.jobs.size()==before+1&&c.runJob(c.jobs.get(before))&&reports.get(0).imported==1
                &&c.enabled.get("cold_child")&&c.getPlugin("coldbase")==null,"cold canonical prerequisite rejected or registered/executed");
        for(String denial:List.of("ambiguous","disabled","too-old","invalid","incompatible","runtime-active")){
            File alternate=new File(c.pluginDirectory,"coldbase.py");
            if(denial.equals("ambiguous"))alternate.mkdir();
            if(denial.equals("disabled"))c.preferences.values.put("enabled_coldbase","false");
            if(denial.equals("too-old"))Files.writeString(cold.toPath(),source("coldbase","1.0",null,null).toString());
            if(denial.equals("invalid"))Files.writeString(cold.toPath(),source("wrong_id","2.1",null,null).toString());
            if(denial.equals("incompatible"))Files.writeString(cold.toPath(),source("coldbase","2.1",null,null).put("sdk_version",">=99.0").toString());
            if(denial.equals("runtime-active"))c.master=true;
            before=c.jobs.size();reports.clear();
            PluginsBackup.RestoreSession denied=prepare(context,structuredBackup(new JSONObject[]{
                    source("cold_denied","1.0","coldbase","2.0")},new boolean[]{true}));
            expect(denied.importAll(reports::add),"cold denial claim");Utilities.globalQueue.runNext();
            expect(c.jobs.size()==before&&reports.size()==1&&reports.get(0).imported==0&&hasFailure(reports.get(0),"cold_denied","coldbase")
                    &&files(context).isEmpty(),"cold dependency denial ignored: "+denial);
            alternate.delete();c.preferences.values.remove("enabled_coldbase");
            Files.writeString(cold.toPath(),source("coldbase","2.1",null,null).toString());c.master=false;
        }

        // Read-only complete static identity proof detects a noncanonical
        // existing target in a cold OFF registry without registering it.
        File legacy=new File(c.pluginDirectory,"oldname.py");
        Files.writeString(legacy.toPath(),source("legacycold","1.0",null,null).toString());
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession legacyBlocked=prepare(context,structuredBackup(new JSONObject[]{
                source("aaa_other","1.0",null,null),source("legacycold","2.0",null,null)},new boolean[]{true,true}));
        expect(legacyBlocked.importAll(reports::add),"legacy hold claim");Utilities.globalQueue.runNext();
        expect(c.jobs.size()==before&&reports.size()==1&&reports.get(0).preflightBlocked
                &&reports.get(0).stopKind==PluginsBackup.StopKind.ENGINE_OFF&&reports.get(0).failures.size()==2
                &&legacy.isFile()&&c.getPlugin("legacycold")==null&&files(context).isEmpty(),
                "cold legacy replacement bypassed trial or registered a source");
        // Disabled cold and warm/unscanned legacy targets must hold the whole
        // confirmed batch rather than creating a canonical shadow or modifying settings.
        for(boolean warm:new boolean[]{false,true}){
            c.master=warm;before=c.jobs.size();reports.clear();
            PluginsBackup.RestoreSession legacyDisabled=prepare(context,structuredBackup(new JSONObject[]{
                    source("aaa_other","1.0",null,null),source("legacycold","2.0",null,null)},new boolean[]{false,false}));
            expect(legacyDisabled.importAll(reports::add),"disabled legacy claim");Utilities.globalQueue.runNext();
            expect(c.jobs.size()==before&&reports.get(0).preflightBlocked&&reports.get(0).stopKind==PluginsBackup.StopKind.SOURCE_CONFLICT
                    &&legacy.isFile()&&c.getPlugin("legacycold")==null&&!new File(c.pluginDirectory,"legacycold.py").exists()&&files(context).isEmpty(),
                    "disabled legacy source shadowed or batch partially submitted");
        }
        // Existing canonical and another legacy claim are ambiguous, even if
        // the canonical target itself is valid. Do not silently remove/shadow either.
        File canonicalShadow=new File(c.pluginDirectory,"legacycold.py");
        Files.writeString(canonicalShadow.toPath(),source("legacycold","3.0",null,null).toString());
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession ambiguousIdentity=prepare(context,structuredBackup(new JSONObject[]{
                source("legacycold","4.0",null,null)},new boolean[]{false}));
        expect(ambiguousIdentity.importAll(reports::add),"ambiguous claim");Utilities.globalQueue.runNext();
        expect(c.jobs.size()==before&&reports.get(0).preflightBlocked&&reports.get(0).stopKind==PluginsBackup.StopKind.SOURCE_CONFLICT
                &&legacy.isFile()&&canonicalShadow.isFile()&&files(context).isEmpty(),"ambiguous source proof allowed replacement");
        canonicalShadow.delete();
        // A canonical path occupied by another verified ID (or a nonfile)
        // cannot be treated as available for a first install.
        for(boolean nonFile:new boolean[]{false,true}){
            File occupy=new File(c.pluginDirectory,"occupied.py");
            if(nonFile) expect(occupy.mkdir(),"nonfile identity fixture");
            else Files.writeString(occupy.toPath(),source("other_owner","1.0",null,null).toString());
            before=c.jobs.size();reports.clear();
            PluginsBackup.RestoreSession collision=prepare(context,structuredBackup(new JSONObject[]{source("occupied","2.0",null,null)},new boolean[]{false}));
            expect(collision.importAll(reports::add),"occupied canonical claim");Utilities.globalQueue.runNext();
            expect(c.jobs.size()==before&&reports.get(0).preflightBlocked&&reports.get(0).stopKind==PluginsBackup.StopKind.SOURCE_CONFLICT&&occupy.exists()&&files(context).isEmpty(),"conflicting canonical occupant overwritten");
            occupy.delete();
        }
        // A previously verified legacy path that became a nonfile is negative
        // ownership evidence, never authority to infer a new installation.
        File oldNonFile=new File(c.pluginDirectory,"prior-old-name.py");expect(oldNonFile.mkdir(),"prior legacy nonfile fixture");
        c.verifiedSourceOwners.put(oldNonFile.getAbsolutePath(),"prior_owner");before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession priorNonFile=prepare(context,structuredBackup(new JSONObject[]{source("prior_owner","2.0",null,null)},new boolean[]{false}));
        expect(priorNonFile.importAll(reports::add),"prior owner nonfile claim");Utilities.globalQueue.runNext();
        expect(c.jobs.size()==before&&reports.get(0).preflightBlocked&&reports.get(0).stopKind==PluginsBackup.StopKind.SOURCE_CONFLICT&&oldNonFile.isDirectory()&&files(context).isEmpty(),"prior verified owner treated as fresh");
        c.verifiedSourceOwners.remove(oldNonFile.getAbsolutePath());oldNonFile.delete();
        // A legacy source can appear after preflight while a queued job waits.
        // The actual install must rerun the identity proof under its lock.
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession racedLegacy=prepare(context,structuredBackup(new JSONObject[]{
                source("late_legacy","1.0",null,null)},new boolean[]{false}));
        expect(racedLegacy.importAll(reports::add),"late legacy claim");Utilities.globalQueue.runNext();
        File lateLegacy=new File(c.pluginDirectory,"appeared.py");Files.writeString(lateLegacy.toPath(),source("late_legacy","1.0",null,null).toString());
        expect(c.jobs.size()==before+1&&!c.runJob(c.jobs.get(before))&&reports.get(0).stopKind==PluginsBackup.StopKind.SOURCE_CONFLICT
                &&lateLegacy.isFile()&&!new File(c.pluginDirectory,"late_legacy.py").exists()&&files(context).isEmpty(),"queued disabled restore skipped fresh identity proof");
        lateLegacy.delete();c.master=false;
        File unknown=new File(c.pluginDirectory,"unavailable.py");Files.writeString(unknown.toPath(),"unavailable");
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession proofUnavailable=prepare(context,structuredBackup(new JSONObject[]{
                source("unknown_target","1.0",null,null)},new boolean[]{true}));
        expect(proofUnavailable.importAll(reports::add),"incomplete proof claim");Utilities.globalQueue.runNext();
        expect(c.jobs.size()==before&&reports.size()==1&&reports.get(0).preflightBlocked
                &&reports.get(0).stopKind==PluginsBackup.StopKind.OTHER&&hasFailure(reports.get(0),"unknown_target","Cannot verify")
                &&unknown.isFile()&&files(context).isEmpty(),"incomplete identity proof treated target as fresh");
        unknown.delete();

        // A failed full listing or changed source after static parsing cannot
        // prove a first install absent, even when the target ID is not yet seen.
        before=c.jobs.size();reports.clear();
        Files.setPosixFilePermissions(c.pluginDirectory.toPath(),PosixFilePermissions.fromString("-wx------"));
        try {
            expect(c.pluginDirectory.listFiles()==null,"offline listing fixture not effective");
            PluginsBackup.RestoreSession unreadable=prepare(context,structuredBackup(new JSONObject[]{
                    source("unlisted_target","1.0",null,null)},new boolean[]{true}));
            expect(unreadable.importAll(reports::add),"offline listing claim");Utilities.globalQueue.runNext();
            expect(c.jobs.size()==before&&reports.get(0).preflightBlocked&&reports.get(0).stopKind==PluginsBackup.StopKind.OTHER
                    &&files(context).isEmpty(),"failed complete directory listing authorized first install");
        }finally{Files.setPosixFilePermissions(c.pluginDirectory.toPath(),PosixFilePermissions.fromString("rwx------"));}
        File proofRace=new File(c.pluginDirectory,"proof-race.py");
        Files.writeString(proofRace.toPath(),source("other_proof","1.0",null,null).toString());
        String racedProof=source("proof_target","1.0",null,null).toString();
        c.afterProofRead=f->{if(f.equals(proofRace)){try{Files.writeString(f.toPath(),racedProof);}catch(IOException e){throw new RuntimeException(e);}}};
        before=c.jobs.size();reports.clear();
        PluginsBackup.RestoreSession racedIdentity=prepare(context,structuredBackup(new JSONObject[]{
                source("proof_target","2.0",null,null)},new boolean[]{true}));
        expect(racedIdentity.importAll(reports::add),"raced identity claim");Utilities.globalQueue.runNext();c.afterProofRead=null;
        expect(c.jobs.size()==before&&reports.get(0).preflightBlocked&&reports.get(0).stopKind==PluginsBackup.StopKind.OTHER
                &&Files.readString(proofRace.toPath()).equals(racedProof)&&files(context).isEmpty(),
                "changed legacy source during static proof authorized first install");
    }
}
'''.replace("// CONTROLLER METHODS", methods)))
    sources = [str(file) for file in tmp_path.rglob("*.java")]
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-cp", str(jar), *sources], check=True)
    duplicate = tmp_path / "duplicate.zip"
    with warnings.catch_warnings():
        warnings.simplefilter("ignore", UserWarning)
        with zipfile.ZipFile(duplicate, "w") as archive:
            archive.writestr("plugins/shared.py", json.dumps({"id": "shared", "body": "first"}))
            archive.writestr("plugins/shared.py", json.dumps({"id": "shared", "body": "zsecond"}))
            archive.writestr("manifest.json", json.dumps({"format": "exteraless-plugins",
                "plugins": [{"id": "shared", "file": "plugins/shared.py", "settings": {"value": "first"}}]}))
    actual_backup = tmp_path / "actual-elyx-backup.zip"
    parser_wires = {}
    manifest = {"format": "exteraless-plugins", "version": 1, "plugins": []}
    python_root = PLUGINS.parents[3] / "python"
    env = dict(os.environ, PYTHONPATH=f"{python_root}:{os.environ.get('PYTHONPATH', '')}")
    with zipfile.ZipFile(actual_backup, "w") as outer:
        for plugin_id, minimum in (("elyx_dependent", "2.0"), ("elyx_required", None)):
            archive = io.BytesIO()
            meta = {"id": plugin_id, "name": plugin_id, "version": "2.1" if minimum is None else "1.0"}
            if minimum:
                meta["requires"] = {f"elyx_required (>= {minimum})": None}
            with zipfile.ZipFile(archive, "w") as inner:
                inner.writestr("refmap.yml", "metainfo: metainfo.json\nmain: main.py\n")
                inner.writestr("metainfo.json", json.dumps(meta))
                inner.writestr("main.py", "raise RuntimeError('metadata scanner must never execute plugin')")
            raw = archive.getvalue()
            path = tmp_path / f"{plugin_id}.elyx"
            path.write_bytes(raw)
            wire = subprocess.check_output([sys.executable, "-B", "-c",
                "import sys;from elyx_runtime.metadata import read_metadata_json;print(read_metadata_json(sys.argv[1]))",
                str(path)], env=env, text=True).splitlines()[-1]
            parsed = json.loads(wire)
            assert parsed["ok"] and parsed["meta"]["id"] == plugin_id
            if minimum:
                assert parsed["meta"]["requires"]["elyx_required"]["min_version"] == minimum
            parser_wires[hashlib.sha256(raw).hexdigest()] = wire
            member = f"plugins/{plugin_id}.elyx"
            outer.writestr(member, raw)
            manifest["plugins"].append({"id": plugin_id, "name": plugin_id, "file": member, "enabled": True})
        outer.writestr("manifest.json", json.dumps(manifest))
    wire_file = tmp_path / "actual-elyx-parser-wires.json"
    wire_file.write_text(json.dumps(parser_wires))
    subprocess.run(["java", "-ea", "-cp", os.pathsep.join((str(tmp_path), str(jar))),
                    "app.exteraless.plugins.BackupRestoreTest", str(tmp_path), str(duplicate),
                    str(actual_backup), str(wire_file)], check=True)
