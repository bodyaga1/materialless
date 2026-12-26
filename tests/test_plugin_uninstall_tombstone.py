"""Exercise production scanner/uninstall decisions with real files and cached named preferences."""
from pathlib import Path
import importlib.util
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

PLUGINS = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"

@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginUninstallTombstone(unittest.TestCase):
    def test_real_strict_metadata_failure_then_corrected_identity(self):
        parser_path = PLUGINS.parents[3] / "python/extera_utils/metadata_parser.py"
        spec = importlib.util.spec_from_file_location("malformed_uninstall_parser", parser_path)
        parser = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(parser)
        raw = b'__id__="sample"\n__name__="Sample"\n__beta__="invalid"\nraise RuntimeError("never execute")\n'
        with self.assertRaisesRegex(parser.PluginMetadataError, "__beta__ must be a boolean"):
            parser.source_policy(raw, "sample.py", allow_headerless=False)
        meta, _ = parser.source_policy(raw.replace(b'"invalid"', b'False'), "sample.py", allow_headerless=False)
        self.assertEqual(meta["id"], "sample")
        self.assertFalse(meta["beta"])

    def test_failed_delete_shadowed_source_and_malformed_upgrade_identity(self):
        src = (PLUGINS / "PluginsController.java").read_text()
        methods = "\n".join(java_block(src, sig) for sig in (
            "private static final class MalformedSource", "private static final class MetadataRead", "private static boolean isMetadataIdentity(",
            "public boolean isMalformedPluginSource(", "public String getMalformedCleanupId(", "public String getMalformedSourceDigest(", "public boolean hasVerifiedMalformedIdentity(",
            "private static String canonicalManagedId(", "private boolean isDirectManagedSource(", "private boolean isRegularDirectManagedSource(", "private boolean matchesScannedSource(",
            "private static void addIdentityPath(", "private static boolean isCanonicalFile(",
            "private File normalizeInstalledName(", "private boolean hasCanonicalFile(String id)",
            "private boolean incompleteSourceScan()", "private boolean rescanPluginsLocked()", "private Plugin parsePluginMetadata(",
            "private Plugin readPluginMetadata(", "private MetadataRead readPluginMetadataForScan(",
            "private static String metadataCacheKey(", "private String readPersistedMetadata(", "private void persistMetadata(",
            "private static void copyFile(", "private static String pluginFileExtension(",
            "public static final class InstalledUninstallReview", "public boolean isInstalledUninstallPending(",
            "public boolean prepareInstalledUninstallReview(", "private InstalledUninstallReview inspectInstalledUninstallReview(",
            "public boolean uninstallInstalledSourceAsync(", "private boolean uninstallReviewedInstalledSource(",
            "public boolean isMalformedUninstallPending(", "public boolean uninstallMalformedSourceAsync(",
            "private boolean uninstallMalformedSource(", "private boolean uninstallPluginLocked(String id)",
            "private boolean hasOtherInstalledSource(", "private boolean deleteRegisteredSource(",
            "private void forgetRemovedSource(", "private boolean clearInstalledSettings(", "private boolean uninstallRegisteredSource(",
            "private static final class ActiveUninstallCleanup", "private void cleanupUninstalledPlugin(",
        ))
        version_src = (PLUGINS / "PluginVersionRequirements.java").read_text()
        version_methods = "\n".join(java_block(version_src, sig) for sig in ("static boolean matchesReview(", "static String fingerprint("))
        harness = r'''
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
class Plugin {
    String id,path,name,description,author,version,icon,appVersion,sdkVersion,loadError,loadDebug;
    boolean enabled=true,loaded=true,beta,permissionsDeclared;
    List<String> requirements,permissions; Map<String,String[]> requires;
    String getDisplayName(){return name==null?id:name;}
}
// Wire fixture: parser failure and success use the same fields as real metadata JSON.
// The production Java parsePluginMetadata, not a fake error-row mapping, is used.
class JSONObject {
    final String wire; JSONObject(String wire){this.wire=wire;}
    boolean optBoolean(String key,boolean fallback){
        if(key.equals("ok"))return !wire.startsWith("error:")&&!wire.startsWith("unavailable:");
        if(key.equals("invalid_source"))return wire.startsWith("error:");
        return fallback;
    }
    boolean optBoolean(String key){return optBoolean(key,false);}
    JSONObject getJSONObject(String key){return this;}
    JSONObject optJSONObject(String key){return null;}
    JSONArray optJSONArray(String key){return null;}
    String optString(String key,String fallback){if(key.equals("error")&&wire.startsWith("error:"))return wire.substring(6);if(key.equals("id"))return wire.contains("|")?wire.substring(0,wire.indexOf('|')):wire;if(key.equals("name"))return wire;return fallback;}
    String optString(String key){return optString(key,"");}
    Iterator<String> keys(){return Collections.emptyIterator();}
}
class JSONArray {int length(){return 0;}String optString(int i){return "";}}
class JsonUtils {static String optStringOrNull(JSONObject v,String k){return v.optString(k,null);}}
class PluginSinkGate { static boolean pluginCalling; static boolean refuseFromPlugin(String what,boolean trusted){return pluginCalling&&!trusted;} }
class AndroidUtilities { static final List<Runnable> posted = Collections.synchronizedList(new ArrayList<>()); static void runOnUIThread(Runnable r){posted.add(r);} }
class Utilities { interface Callback<T> { void run(T value); } }
class PluginPermissions {
    static boolean hasRecord(String id){return PluginGrantStore.grants.containsKey(id);}
    static boolean isKnown(String key){return true;}
    static void forgetClearedConsent(String id){}
}
class PluginGrantStore {
    static boolean available=true; static final Map<String,String> grants=new HashMap<>(),levels=new HashMap<>(),approvals=new HashMap<>();static final List<String> cleared=new ArrayList<>();
    static boolean clearForUninstall(String id){if(!available)return false;cleared.add(id);grants.remove(id);levels.remove(id);approvals.remove(id);return true;}
}
class PluginCapabilityScan { static void clear(String id){} }
class FileLog { static void w(String msg){} static void e(String msg,Throwable t){} }
class PluginsConstants { static final String KEY_PLUGIN_ENABLED_PREFIX="enabled_", SETTINGS_PREFS_PREFIX="settings_", PLUGIN_EXT=".plugin",PLUGIN_EXT_PY=".py",PLUGIN_EXT_EAF=".eaf",PLUGIN_EXT_ELYX=".elyx"; }
class Context { static final int MODE_PRIVATE=0; }
class ErrnoException extends Exception { ErrnoException(Exception e){super(e);} }
class OsConstants { static boolean S_ISREG(int mode){return mode==1;} }
class Os {
    static class Stat { final int st_mode; Stat(int mode){st_mode=mode;} }
    static Stat lstat(String path)throws ErrnoException {
        try{return new Stat(Files.readAttributes(Path.of(path),BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS).isRegularFile()?1:0);}
        catch(IOException e){throw new ErrnoException(e);}
    }
}
class PluginVersionRequirements {
    // VERSION METHODS
}
class PluginReplacementState {
    static boolean failSnapshot;
    static File snapshotFile(PluginsController context,String prefix,String extension)throws IOException {
        if(failSnapshot)throw new IOException("injected snapshot failure");
        return Files.createTempFile(context.directory.getParentFile().toPath(),prefix,extension).toFile();
    }
}
class PythonPluginsEngine {
    static final PythonPluginsEngine INSTANCE=new PythonPluginsEngine();
    static PythonPluginsEngine getInstance(){return INSTANCE;}
    int unloads;
    Runnable afterMetadataRead, duringUnload;
    String readMetadataJsonUncached(String path) {
        try {
            String result=Files.readString(Path.of(path));
            Runnable after=afterMetadataRead;afterMetadataRead=null;if(after!=null)after.run();
            return result;
        }catch(IOException e){return null;}
    }
    final List<String> uninstalled=new ArrayList<>(),invalidated=new ArrayList<>();
    boolean isStarted(){return true;}
    void unload(Plugin p){unloads++;Runnable r=duringUnload;duringUnload=null;if(r!=null)r.run();p.loaded=false;}
    void uninstallPlugin(String id){uninstalled.add(id);}
    void forgetAudit(String id){}
    void invalidateSettingsMirror(String id){invalidated.add(id);}
}
class SharedPreferences {
    final Map<String,Object> enabled=new HashMap<>();
    final File persisted;
    boolean fail;
    SharedPreferences(){this(null);}
    SharedPreferences(File file){persisted=file;}
    Map<String,?> getAll(){return new HashMap<>(enabled);}
    boolean getBoolean(String key,boolean fallback){Object v=enabled.get(key);return v instanceof Boolean?(Boolean)v:fallback;}
    String getString(String key,String fallback){Object v=enabled.get(key);return v instanceof String?(String)v:fallback;}
    Editor edit(){return new Editor();}
    class Editor {
        final Map<String,Object> writes=new HashMap<>();final Set<String> removals=new HashSet<>();boolean clear;
        Editor putBoolean(String key,boolean value){writes.put(key,value);return this;}
        Editor putString(String key,String value){writes.put(key,value);return this;}
        Editor remove(String key){removals.add(key);return this;}
        Editor clear(){clear=true;return this;}
        void apply(){commit();}
        boolean commit(){if(fail)return false;if(clear)enabled.clear();for(String key:removals)enabled.remove(key);enabled.putAll(writes);try{if(persisted!=null)Files.writeString(persisted.toPath(),enabled.toString());}catch(IOException e){return false;}return true;}
    }
}
class PluginsController {
    volatile ActiveUninstallCleanup activeUninstallCleanup;
    final Map<String,Plugin> plugins=new HashMap<>();
    final Map<String,String> knownPaths=new HashMap<>(), metadataJsonCache=new HashMap<>();
    final Map<String,SharedPreferences> settings=new HashMap<>();
    final SharedPreferences preferences=new SharedPreferences(), metadata=new SharedPreferences();
    final File directory;
    final PluginsController appContext=this;
    final Object replacementSettingsMonitor=new Object();
    final ReentrantLock lifecycleMutation=new ReentrantLock();
    final ExecutorService fileExecutor=Executors.newSingleThreadExecutor();
    final Set<String> pendingMalformedUninstalls=ConcurrentHashMap.newKeySet(),pendingInstalledUninstalls=ConcurrentHashMap.newKeySet();
    String replacingPluginId; boolean isReplacementRecoveryUnavailable(){return false;}
    void unlockLifecycleMutation(){lifecycleMutation.unlock();}
    Map<String,MalformedSource> malformedSources=Collections.emptyMap();
    Map<String,Set<String>> scannedIdentityPaths=Collections.emptyMap();
    Map<String,String> verifiedSourceOwners=Collections.emptyMap();
    static final Pattern PLUGIN_ID=Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,31}$");
    static final String[] PLUGIN_FILE_EXTS={".py",".plugin",".elyx",".eaf"};
    PluginsController(File directory){this.directory=directory;}
    File getPluginsDir(){return directory;}
    SharedPreferences getSharedPreferences(String name,int mode){return settings.computeIfAbsent(name,k->new SharedPreferences(new File(new File(directory.getParentFile(),"shared_prefs"),k+".xml")));}
    Plugin getPlugin(String id){return plugins.get(id);}
    SharedPreferences metadataPrefs(){return metadata;}
    void unregisterPluginHooks(String id){}
    void setPluginPinned(String id,boolean p){}
    void setPluginNew(String id,boolean p){}
    int notifications;
    void notifyPluginsChanged(){AndroidUtilities.runOnUIThread(()->notifications++);}
    void rescanPlugins(Runnable done){rescanPluginsLocked();done.run();}
    void markUnconsented(String id){PluginGrantStore.levels.put(id,"isolated");}
    String checkVersionConstraints(Plugin p){return null;}
    // Current UI confirmation captures its digest at dialog construction.
    boolean uninstallMalformedSource(String row,boolean clear){return uninstallMalformedSource(row,clear,getMalformedSourceDigest(row));}
    boolean uninstallMalformedSource(String row,boolean clear,String digest){
        String id=clear?canonicalManagedId(new File(directory,row)):null;
        return uninstallMalformedSource(row,clear&&id==null?"invalid-request":id,digest);
    }
    // METHODS
    static void expect(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    Plugin register(String id,File source){Plugin p=new Plugin();p.id=id;p.path=source.getPath();plugins.put(id,p);knownPaths.put(id,source.getPath());preferences.enabled.put("enabled_"+id,true);return p;}
    boolean disabled(String id){return Boolean.FALSE.equals(preferences.enabled.get("enabled_"+id));}
    SharedPreferences state(String id){return getSharedPreferences("settings_"+id,0);}
    static void write(File file,String bytes)throws IOException{Files.writeString(file.toPath(),bytes);}
    static void drainUi(){List<Runnable> jobs;synchronized(AndroidUtilities.posted){jobs=new ArrayList<>(AndroidUtilities.posted);AndroidUtilities.posted.clear();}for(Runnable job:jobs)job.run();}
    InstalledUninstallReview review(String id,Plugin row)throws Exception{
        List<InstalledUninstallReview> results=new ArrayList<>();Thread main=Thread.currentThread();
        expect(prepareInstalledUninstallReview(id,row,r->{expect(Thread.currentThread()==main,"review callback ran on worker");results.add(r);}),"ordinary review not admitted");
        fileExecutor.submit(()->{}).get(5,TimeUnit.SECONDS);expect(results.isEmpty(),"review delivered inline");drainUi();
        expect(results.size()==1&&results.get(0)!=null,"ordinary exact review failed");return results.get(0);
    }
    public static void main(String[] args) throws Exception {
        File dir=Files.createDirectory(Path.of(args[0],"plugins")).toFile();
        File settingsDir=Files.createDirectory(Path.of(args[0],"shared_prefs")).toFile();
        PluginsController c=new PluginsController(dir);
        File file=new File(dir,"demo.py"), outside=new File(args[0],"unrelated");
        write(file,"demo");write(outside,"not the plugin");
        Plugin demo=c.register("demo",file); demo.path=outside.getPath(); // exposed model is not authority
        c.preferences.fail=true;
        expect(!c.uninstallPluginLocked("demo") && file.exists() && demo.enabled && demo.loaded,"disable persistence failure mutated plugin");
        c.preferences.fail=false;
        PluginGrantStore.available=false;
        expect(!c.uninstallPluginLocked("demo") && file.exists() && c.disabled("demo") && !demo.loaded && c.getPlugin("demo")==demo,"consent cleanup failure did not preserve disabled source");
        PluginGrantStore.available=true;
        // Force genuine delete failure with a nonempty directory at the old exact path.
        Files.delete(file.toPath()); expect(file.mkdir(),"cannot build deterministic failed-delete fixture");
        write(new File(file,"child"),"blocked");demo=c.register("demo",file);
        expect(!c.uninstallPluginLocked("demo")&&c.disabled("demo")&&c.getPlugin("demo")==demo,"forced deletion failure lost tombstone or row");
        Files.delete(new File(file,"child").toPath());Files.delete(file.toPath());write(file,"demo");
        c.metadataJsonCache.put(file.getPath()+"|hash","cached");
        SharedPreferences cached=c.state("demo");cached.edit().putBoolean("old",true).commit();
        File settings=new File(settingsDir,"settings_demo.xml");
        File shadow=new File(dir,"demo.elyx");write(shadow,"demo");
        expect(!c.uninstallPluginLocked("demo")&&!file.exists()&&shadow.exists()&&c.disabled("demo"),"shadowed plugin source defaulted enabled or false success");
        expect(!c.metadataJsonCache.containsKey(file.getPath()+"|hash")&&outside.exists(),"wrong cache/source removed");
        expect(c.getPlugin("demo")!=null&&!c.getPlugin("demo").enabled&&cached.getBoolean("old",false)&&Files.readString(settings.toPath()).contains("old"),"partial uninstall discarded settings or disabled manager row without rescanning");
        c.register("demo",shadow);cached.fail=true;
        expect(!c.uninstallPluginLocked("demo")&&shadow.exists()&&c.disabled("demo")&&c.getPlugin("demo")!=null,"failed durable settings clear deleted source or reported success");
        cached.fail=false;
        expect(c.uninstallPluginLocked("demo")&&!shadow.exists()&&c.disabled("demo")&&c.getPlugin("demo")==null,"successful uninstall lost disabled tombstone");
        expect(c.state("demo")==cached&&cached.getAll().isEmpty()&&Files.readString(settings.toPath()).equals("{}"),"same-process cached settings or persisted state resurrected");
        // A cold upgrade rejects old metadata; the exact canonical source is
        // still the real owner, not the filename-with-extension error ID.
        File sample=new File(dir,"sample.py");write(sample,"error:malformed beta field");
        PluginGrantStore.grants.put("sample","prior approved consent");PluginGrantStore.levels.put("sample","trusted");PluginGrantStore.approvals.put("sample","old digest");c.state("sample").edit().putBoolean("old",true).commit();
        c.preferences.enabled.put("enabled_sample",true);c.rescanPluginsLocked();
        expect(c.isMalformedPluginSource("sample.py")&&c.hasVerifiedMalformedIdentity("sample.py")&&!c.getPlugin("sample.py").enabled,"canonical malformed source not quarantined with verified ownership");
        expect(!PluginGrantStore.grants.containsKey("sample.py")&&!PluginGrantStore.levels.containsKey("sample.py")&&!c.preferences.enabled.containsKey("enabled_sample.py"),"malformed row got fake consent or enable state");
        expect(!c.uninstallPluginLocked("sample.py"),"legacy SDK entry accepted malformed destructive delete");
        expect(c.uninstallMalformedSource("sample.py",true)&&!sample.exists()&&c.disabled("sample"),"canonical malformed delete failed real disabled tombstone");
        expect(c.getPlugin("sample.py")==null&&c.isMalformedPluginSource("sample.py")&&!c.isMalformedPluginSource("sample")
                && !c.uninstallMalformedSource("sample.py",true),"stale synthetic row escaped quarantine or retained deletion authorization");
        expect(!PluginGrantStore.grants.containsKey("sample")&&!PluginGrantStore.levels.containsKey("sample")&&!PluginGrantStore.approvals.containsKey("sample")&&c.state("sample").getAll().isEmpty()&&PythonPluginsEngine.INSTANCE.uninstalled.contains("sample")&&PythonPluginsEngine.INSTANCE.invalidated.contains("sample"),"real identity cleanup incomplete");
        write(sample,"sample");c.rescanPluginsLocked();
        expect(c.getPlugin("sample")!=null&&!c.getPlugin("sample").enabled&&!PluginGrantStore.grants.containsKey("sample")&&PluginGrantStore.levels.get("sample").equals("isolated")&&c.state("sample").getAll().isEmpty(),"corrected backup inherited old state");
        expect(c.uninstallPluginLocked("sample"),"cleanup sample fixture");
        // A malformed canonical name cannot steal the real identity's state
        // when a separately valid legacy file owns it.
        File malformed=new File(dir,"victim.py"),legacy=new File(dir,"legacy.py");write(malformed,"error:claimed other");write(legacy,"victim");
        PluginGrantStore.grants.put("victim","keep consent");c.state("victim").edit().putBoolean("keep",true).commit();
        c.rescanPluginsLocked();expect(!c.hasVerifiedMalformedIdentity("victim.py"),"valid legacy owner failed to protect identity");
        expect(!c.uninstallMalformedSource("victim.py",true)&&malformed.exists(),"ambiguous state clear accepted");
        expect(c.uninstallMalformedSource("victim.py",false)&&!malformed.exists()&&legacy.exists(),"source-only ambiguous removal failed");
        expect(PluginGrantStore.grants.get("victim").equals("keep consent")&&c.state("victim").getBoolean("keep",false),"malformed alias cleared real legacy owner");
        // Previously verified legacy ownership remains negative evidence even
        // when both sources now fail and the old runtime row is gone.
        write(malformed,"error:bad");write(legacy,"error:bad");c.rescanPluginsLocked();c.rescanPluginsLocked();
        expect(!c.hasVerifiedMalformedIdentity("victim.py")&&!c.hasVerifiedMalformedIdentity("legacy.py"),"repeat scan lost conflicting prior verified legacy ownership");
        expect(c.uninstallMalformedSource("victim.py",false)&&c.uninstallMalformedSource("legacy.py",false),"ambiguous prior legacy files cannot be removed source-only");
        expect(PluginGrantStore.grants.get("victim").equals("keep consent")&&c.state("victim").getBoolean("keep",false),"unverified legacy deletion mutated prior real owner");
        // Confirmation made while source-only must not gain destructive rights
        // when an alternate disappears before the user presses Delete.
        File alt1=new File(dir,"ambiguous.py"),alt2=new File(dir,"ambiguous.elyx");write(alt1,"error:a");write(alt2,"error:b");
        PluginGrantStore.grants.put("ambiguous","keep");c.rescanPluginsLocked();expect(!c.hasVerifiedMalformedIdentity("ambiguous.py"),"ambiguous canonical variants not quarantined");
        Files.delete(alt2.toPath());expect(!c.uninstallMalformedSource("ambiguous.py",false)&&alt1.exists()&&PluginGrantStore.grants.get("ambiguous").equals("keep"),"stale source-only confirmation acquired real state authority");
        expect(c.hasVerifiedMalformedIdentity("ambiguous.py")&&c.uninstallMalformedSource("ambiguous.py",true),"reconfirmed canonical state removal failed");
        // A non-file canonical alternate is ambiguity evidence too, not a
        // verified owner. Offer source-only removal instead of impossible consent.
        File blocked=new File(dir,"blocked.py"),blockedDir=new File(dir,"blocked.elyx");write(blocked,"error:bad");
        expect(blockedDir.mkdir(),"cannot build alternate directory");write(new File(blockedDir,"sentinel"),"keep");
        PluginGrantStore.grants.put("blocked","keep");c.state("blocked").edit().putBoolean("keep",true).commit();
        c.rescanPluginsLocked();expect(!c.hasVerifiedMalformedIdentity("blocked.py"),"alternate directory falsely offered state delete");
        expect(!c.uninstallMalformedSource("blocked.py",true)&&c.uninstallMalformedSource("blocked.py",false)
                && !blocked.exists()&&new File(blockedDir,"sentinel").isFile()
                && PluginGrantStore.grants.get("blocked").equals("keep")&&c.state("blocked").getBoolean("keep",false),"alternate directory prevented safe source-only removal or lost state");
        File dangling=new File(dir,"dangling.py"),danglingLink=new File(dir,"dangling.eaf");write(dangling,"error:bad");
        Files.createSymbolicLink(danglingLink.toPath(),new File(dir,"missing-target").toPath());
        PluginGrantStore.grants.put("dangling","keep");c.rescanPluginsLocked();
        expect(!c.hasVerifiedMalformedIdentity("dangling.py")&&c.uninstallMalformedSource("dangling.py",false)
                && !dangling.exists()&&Files.isSymbolicLink(danglingLink.toPath())&&PluginGrantStore.grants.get("dangling").equals("keep"),"dangling alternate was missed or deleted");
        // A stale confirmation cannot use the old map after a live listing
        // failure. Directory -wx permits unlink but forbids enumeration.
        File listing=new File(dir,"unknown.legacy.py");write(listing,"error:bad");
        expect(c.rescanPluginsLocked(),"listing fixture initial scan");
        String listingReview=c.getMalformedSourceDigest(listing.getName());
        expect(listingReview!=null&&!c.hasVerifiedMalformedIdentity(listing.getName()),"source-only listing fixture");
        write(listing,"repaired");
        Files.setPosixFilePermissions(dir.toPath(),PosixFilePermissions.fromString("-wx------"));
        try {
            expect(dir.listFiles()==null&&listing.isFile(),"listing failure fixture is not effective");
            expect(!c.uninstallMalformedSource(listing.getName(),false,listingReview)&&listing.isFile(),"failed listing reused stale malformed authority");
        } finally {Files.setPosixFilePermissions(dir.toPath(),PosixFilePermissions.fromString("rwx------"));}
        expect(c.rescanPluginsLocked()&&Files.readString(listing.toPath()).equals("repaired")&&c.getPlugin("repaired")!=null,"listing failure lost repaired source");
        expect(c.uninstallPluginLocked("repaired"),"repaired listing fixture cleanup");
        // Snapshot failure on a changed, valid source is indeterminate, not
        // a renewed malformed rejection. Verify both confirmation modes.
        for(boolean clear:new boolean[]{false,true}) {
            File changed=new File(dir,clear?"snap.py":"snap.legacy.py");write(changed,"error:bad");
            PluginGrantStore.grants.put("snap","keep");c.state("snap").edit().putBoolean("keep",true).commit();
            expect(c.rescanPluginsLocked()&&c.hasVerifiedMalformedIdentity(changed.getName())==clear,"snapshot confirmation fixture");
            String reviewed=c.getMalformedSourceDigest(changed.getName());
            write(changed,"snap");
            PluginReplacementState.failSnapshot=true;
            try {
                expect(!c.uninstallMalformedSource(changed.getName(),clear,reviewed)&&changed.isFile()
                        && c.getMalformedSourceDigest(changed.getName())==null
                        && PluginGrantStore.grants.get("snap").equals("keep")
                        && c.state("snap").getBoolean("keep",false),"snapshot failure became malformed delete authority");
            } finally {PluginReplacementState.failSnapshot=false;}
            expect(c.rescanPluginsLocked()&&c.getPlugin("snap")!=null&&Files.readString(changed.toPath()).equals("snap"),"snapshot failure lost repaired source");
            expect(c.uninstallPluginLocked("snap"),"snapshot fixture cleanup");
        }
        // A valid but inaccessible legacy file could claim any ID. Even a
        // definitively malformed target cannot acquire sole ownership then.
        File owned=new File(dir,"owned.py"),unknown=new File(dir,"unreadable.py");
        write(owned,"error:bad");write(unknown,"unrelated");
        expect(c.rescanPluginsLocked()&&c.hasVerifiedMalformedIdentity("owned.py"),"incomplete ownership fixture");
        String ownedReview=c.getMalformedSourceDigest("owned.py");
        PluginGrantStore.grants.put("owned","keep");
        write(unknown,"owned");Files.setPosixFilePermissions(unknown.toPath(),PosixFilePermissions.fromString("---------"));
        try {
            expect(!c.uninstallMalformedSource("owned.py",true,ownedReview)&&owned.exists()&&PluginGrantStore.grants.get("owned").equals("keep"),"unreadable competing legacy source ignored");
        }finally{Files.setPosixFilePermissions(unknown.toPath(),PosixFilePermissions.fromString("rw-------"));}
        expect(c.rescanPluginsLocked()&&!c.hasVerifiedMalformedIdentity("owned.py"),"repaired competing legacy ownership missed");
        expect(c.uninstallMalformedSource("owned.py",false)&&c.rescanPluginsLocked()&&c.uninstallPluginLocked("owned"),"incomplete ownership fixture cleanup");
        // Source bytes must be the same as the dialog's reviewed digest, even
        // if a background scan produced another malformed row with the same ID.
        File newer=new File(dir,"newer.py");write(newer,"error:old");expect(c.rescanPluginsLocked(),"newer fixture");
        String oldDigest=c.getMalformedSourceDigest("newer.py");write(newer,"error:new");
        expect(c.rescanPluginsLocked()&&!c.uninstallMalformedSource("newer.py",true,oldDigest)&&newer.isFile(),"old dialog consumed replaced malformed bytes");
        expect(c.uninstallMalformedSource("newer.py",true),"new exact confirmation failed");
        // The real metadata snapshot reader detects repair between parsing
        // its private bytes and revalidation of the original path.
        File raced=new File(dir,"raced.py");write(raced,"error:bad");expect(c.rescanPluginsLocked(),"snapshot race fixture");
        String raceDigest=c.getMalformedSourceDigest("raced.py");c.metadataJsonCache.clear();
        // Keep only this fixture for the callback, since the wire stub is invoked on cache misses.
        PythonPluginsEngine.INSTANCE.afterMetadataRead=()->{try{write(raced,"raced");}catch(IOException e){throw new RuntimeException(e);}};
        expect(!c.uninstallMalformedSource("raced.py",true,raceDigest)&&Files.readString(raced.toPath()).equals("raced"),"snapshot/source race deleted repaired file");
        expect(c.rescanPluginsLocked()&&c.uninstallPluginLocked("raced"),"race fixture cleanup");
        // Invalid metadata's claimed ID never authorizes deleting that identity.
        File fake=new File(dir,"other.py");write(fake,"error:claimed victim");c.rescanPluginsLocked();
        expect(c.uninstallMalformedSource("other.py",true)&&PluginGrantStore.grants.get("victim").equals("keep consent"),"invalid claimed ID influenced deletion");
        File symlink=new File(dir,"unsafe.py");Files.createSymbolicLink(symlink.toPath(),outside.toPath());c.rescanPluginsLocked();
        expect(c.getPlugin("unsafe.py")==null&&outside.exists(),"symlink accepted as managed source identity");
        // The Python archive fixture establishes this typed invalid-source wire
        // for encrypted metadata: it does not make all other scans indeterminate.
        File encrypted=new File(dir,"legacy.encrypted.elyx"), other=new File(dir,"other.py");
        write(encrypted,"error:encrypted metadata");write(other,"error:bad");
        PluginGrantStore.grants.put("unrelated","keep");
        expect(c.rescanPluginsLocked()&&c.getMalformedSourceDigest(encrypted.getName())!=null
                && !c.hasVerifiedMalformedIdentity(encrypted.getName())&&c.hasVerifiedMalformedIdentity(other.getName()),"definite encrypted archive invalidity blocked unrelated malformed authority");
        expect(c.uninstallMalformedSource(other.getName(),true)&&encrypted.exists()
                && PluginGrantStore.grants.get("unrelated").equals("keep"),"unrelated encrypted legacy state/source changed");
        // Use the real async API and a blocked worker, with main-thread result delivery
        // deliberately controlled so no callback can accidentally run on plugins-io.
        AndroidUtilities.posted.clear();
        File queued=new File(dir,"queued.py");write(queued,"error:first");
        PluginGrantStore.grants.put("queued","keep");c.state("queued").edit().putBoolean("keep",true).commit();
        expect(c.rescanPluginsLocked(),"queued fixture scan");
        String firstDigest=c.getMalformedSourceDigest("queued.py");
        List<Boolean> results=new ArrayList<>();Thread main=Thread.currentThread();
        Utilities.Callback<Boolean> callback=result->{expect(Thread.currentThread()==main,"delete result ran on worker");results.add(result);};
        CountDownLatch occupied=new CountDownLatch(1),release=new CountDownLatch(1);
        c.fileExecutor.execute(()->{occupied.countDown();try{release.await();}catch(InterruptedException ignored){Thread.currentThread().interrupt();}});
        try {
            expect(occupied.await(5,TimeUnit.SECONDS),"worker was not occupied");
            PluginSinkGate.pluginCalling=true;
            expect(!c.uninstallMalformedSourceAsync("queued.py","queued",firstDigest,callback),"plugin origin crossed host queue");
            PluginSinkGate.pluginCalling=false;
            expect(!c.uninstallMalformedSourceAsync("queued.py",null,firstDigest,callback),"wrong cleanup ID queued");
            expect(c.uninstallMalformedSourceAsync("queued.py","queued",firstDigest,callback),"valid delete not queued");
            expect(c.isMalformedUninstallPending("queued.py")&&queued.exists()&&results.isEmpty(),"submission did source work or UI callback synchronously");
            expect(!c.uninstallMalformedSourceAsync("queued.py","queued",firstDigest,callback),"duplicate delete queued");
            write(queued,"error:changed");release.countDown();c.fileExecutor.submit(()->{}).get(5,TimeUnit.SECONDS);
            expect(queued.exists()&&!c.isMalformedUninstallPending("queued.py")&&results.isEmpty()
                    && PluginGrantStore.grants.get("queued").equals("keep")&&c.state("queued").getBoolean("keep",false),"queued stale confirmation removed source/state or bypassed UI delivery");
            for(Runnable r:new ArrayList<>(AndroidUtilities.posted))r.run();AndroidUtilities.posted.clear();
            expect(results.equals(List.of(false)),"stale queue result not delivered exactly once");
            String secondDigest=c.getMalformedSourceDigest("queued.py");
            expect(secondDigest!=null&&!secondDigest.equals(firstDigest)&&c.uninstallMalformedSourceAsync("queued.py","queued",secondDigest,callback),"fresh exact confirmation did not queue");
            c.fileExecutor.submit(()->{}).get(5,TimeUnit.SECONDS);
            expect(!queued.exists()&&!c.isMalformedUninstallPending("queued.py")&&results.equals(List.of(false))
                    && !PluginGrantStore.grants.containsKey("queued")&&c.state("queued").getAll().isEmpty(),"fresh worker removal or callback timing incorrect");
            for(Runnable r:new ArrayList<>(AndroidUtilities.posted))r.run();AndroidUtilities.posted.clear();
            expect(results.equals(List.of(false,true)),"fresh worker result lost or repeated");
            // Ordinary valid delete uses a static worker preview too; the UI
            // never hashes a source or runs plugin teardown synchronously.
            File ordinary=new File(dir,"ordinary.py");write(ordinary,"ordinary|first bytes");
            Plugin row=c.register("ordinary",ordinary);row.path=outside.getPath();
            PluginGrantStore.grants.put("ordinary","keep");SharedPreferences ordinarySettings=c.state("ordinary");ordinarySettings.edit().putBoolean("keep",true).commit();
            CountDownLatch previewOccupied=new CountDownLatch(1),previewRelease=new CountDownLatch(1);
            List<InstalledUninstallReview> previews=new ArrayList<>();
            c.fileExecutor.execute(()->{previewOccupied.countDown();try{previewRelease.await();}catch(InterruptedException ex){throw new RuntimeException(ex);}});
            expect(previewOccupied.await(5,TimeUnit.SECONDS),"preview queue not held");
            PluginSinkGate.pluginCalling=true;
            expect(!c.prepareInstalledUninstallReview("ordinary",row,previews::add),"plugin caller got review authority");
            PluginSinkGate.pluginCalling=false;
            expect(c.prepareInstalledUninstallReview("ordinary",row,r->{expect(Thread.currentThread()==main,"preview callback not main");previews.add(r);}),"ordinary preview not queued");
            expect(c.isInstalledUninstallPending("ordinary")&&previews.isEmpty()&&ordinary.exists(),"ordinary preview ran synchronously");
            expect(!c.prepareInstalledUninstallReview("ordinary",row,previews::add),"duplicate ordinary preview queued");
            previewRelease.countDown();c.fileExecutor.submit(()->{}).get(5,TimeUnit.SECONDS);expect(previews.isEmpty(),"preview bypassed UI queue");
            drainUi();expect(previews.size()==1&&previews.get(0)!=null&&previews.get(0).getDisplayName().equals("ordinary|first bytes")
                    &&!c.isInstalledUninstallPending("ordinary"),"preview lost exact current source or trusted mutable SDK path");
            InstalledUninstallReview stale=previews.get(0);List<Boolean> normalResults=new ArrayList<>();
            Utilities.Callback<Boolean> normalCallback=result->{expect(Thread.currentThread()==main,"ordinary result ran on worker");normalResults.add(result);};
            // Same ID/path, changed but valid bytes before the worker gets the lock.
            CountDownLatch deleteOccupied=new CountDownLatch(1),deleteRelease=new CountDownLatch(1);
            c.fileExecutor.execute(()->{deleteOccupied.countDown();try{deleteRelease.await();}catch(InterruptedException ex){throw new RuntimeException(ex);}});
            expect(deleteOccupied.await(5,TimeUnit.SECONDS),"delete queue not held");
            PluginSinkGate.pluginCalling=true;expect(!c.uninstallInstalledSourceAsync(stale,normalCallback),"plugin caller crossed normal delete queue");PluginSinkGate.pluginCalling=false;
            expect(c.uninstallInstalledSourceAsync(stale,normalCallback)&&!c.uninstallInstalledSourceAsync(stale,normalCallback)
                    &&normalResults.isEmpty()&&ordinary.exists(),"ordinary delete not deferred or duplicate queued");
            write(ordinary,"ordinary|second bytes");deleteRelease.countDown();c.fileExecutor.submit(()->{}).get(5,TimeUnit.SECONDS);drainUi();
            expect(normalResults.equals(List.of(false))&&ordinary.exists()&&row.enabled&&row.loaded&&!c.disabled("ordinary")
                    &&ordinarySettings.getBoolean("keep",false)&&PluginGrantStore.grants.get("ordinary").equals("keep"),"stale valid-source confirmation changed replacement state");
            // A consumed review cannot be replayed after its async failure.
            write(ordinary,"ordinary|first bytes");expect(!c.uninstallInstalledSourceAsync(stale,normalCallback)
                    && !c.isInstalledUninstallPending("ordinary"),"old consumed confirmation replayed after failure");
            write(ordinary,"ordinary|second bytes");
            // A same-byte host replacement creates a new registered row. Even
            // an identical digest is not authority over a later installation.
            InstalledUninstallReview prior=c.review("ordinary",row);Plugin replacement=c.register("ordinary",ordinary);
            expect(!c.uninstallInstalledSourceAsync(prior,normalCallback)&&ordinary.exists(),"old confirmation accepted same-byte replacement row");
            InstalledUninstallReview current=c.review("ordinary",replacement);
            CountDownLatch unloadStarted=new CountDownLatch(1),mainServiced=new CountDownLatch(1);
            PythonPluginsEngine.INSTANCE.duringUnload=()->{
                expect(Thread.currentThread()!=main,"ordinary on_unload ran on UI");
                AndroidUtilities.runOnUIThread(mainServiced::countDown);unloadStarted.countDown();
                try{expect(mainServiced.await(5,TimeUnit.SECONDS),"on_unload awaiting main deadlocked");}catch(InterruptedException ex){throw new RuntimeException(ex);}
            };
            expect(c.uninstallInstalledSourceAsync(current,normalCallback),"ordinary confirmation not queued");
            expect(unloadStarted.await(5,TimeUnit.SECONDS)&&ordinary.exists()&&normalResults.equals(List.of(false))
                    &&c.isInstalledUninstallPending("ordinary")&&c.disabled("ordinary"),"slow teardown did not leave UI free/disabled tombstone");
            expect(!c.uninstallInstalledSourceAsync(current,normalCallback),"duplicate while unloading accepted");
            drainUi();c.fileExecutor.submit(()->{}).get(5,TimeUnit.SECONDS);
            expect(!ordinary.exists()&&normalResults.equals(List.of(false))&&!c.isInstalledUninstallPending("ordinary")
                    &&c.disabled("ordinary")&&ordinarySettings.getAll().isEmpty()&&!PluginGrantStore.grants.containsKey("ordinary"),"worker ordinary cleanup or main callback timing wrong");
            drainUi();expect(normalResults.equals(List.of(false,true)),"ordinary result missing or repeated");
            // A valid source with a canonical alternate keeps its normal partial
            // removal semantics, not malformed sole-owner rejection or state clear.
            File partial=new File(dir,"normalalt.py"),alternate=new File(dir,"normalalt.elyx");write(partial,"normalalt");write(alternate,"normalalt");
            Plugin partialRow=c.register("normalalt",partial);c.state("normalalt").edit().putBoolean("keep",true).commit();
            expect(c.uninstallInstalledSourceAsync(c.review("normalalt",partialRow),normalCallback),"ordinary partial delete not queued");
            c.fileExecutor.submit(()->{}).get(5,TimeUnit.SECONDS);
            expect(!partial.exists()&&alternate.exists()&&c.disabled("normalalt")&&c.state("normalalt").getBoolean("keep",false),"reviewed ordinary partial removal lost settings or became malformed branch");
            drainUi();expect(normalResults.equals(List.of(false,true,false)),"partial ordinary removal reported complete");
            // An out-of-band edit while on_unload is running must not erase the
            // changed source or clear its consent/settings after the stale review.
            File late=new File(dir,"late.py");write(late,"late|old");Plugin lateRow=c.register("late",late);
            PluginGrantStore.grants.put("late","keep");c.state("late").edit().putBoolean("keep",true).commit();
            InstalledUninstallReview lateReview=c.review("late",lateRow);
            PythonPluginsEngine.INSTANCE.duringUnload=()->{try{write(late,"late|new");}catch(IOException ex){throw new RuntimeException(ex);}};
            expect(c.uninstallInstalledSourceAsync(lateReview,normalCallback),"late-source fixture not queued");c.fileExecutor.submit(()->{}).get(5,TimeUnit.SECONDS);drainUi();
            expect(normalResults.equals(List.of(false,true,false,false))&&late.exists()&&c.disabled("late")
                    &&PluginGrantStore.grants.get("late").equals("keep")&&c.state("late").getBoolean("keep",false),"changed during unload erased source, consent or settings");
            write(queued,"error:retry");expect(c.rescanPluginsLocked(),"rejected queue fixture");
            File rejected=new File(dir,"rejectvalid.py");write(rejected,"rejectvalid");Plugin rejectedRow=c.register("rejectvalid",rejected);
            InstalledUninstallReview rejectedReview=c.review("rejectvalid",rejectedRow);
            c.fileExecutor.shutdown();
            expect(!c.prepareInstalledUninstallReview("rejectvalid",rejectedRow,previews::add)&&!c.isInstalledUninstallPending("rejectvalid")
                    &&!c.uninstallInstalledSourceAsync(rejectedReview,normalCallback)&&!c.isInstalledUninstallPending("rejectvalid")&&rejected.exists(),"executor rejection stranded ordinary review/delete");
            expect(!c.uninstallMalformedSourceAsync("queued.py","queued",c.getMalformedSourceDigest("queued.py"),callback)
                    && !c.isMalformedUninstallPending("queued.py")&&queued.exists(),"executor rejection stranded pending delete");
        } finally {PluginSinkGate.pluginCalling=false;release.countDown();c.fileExecutor.shutdownNow();}
    }
}
'''.replace("// METHODS", methods).replace("// VERSION METHODS", version_methods)
        with tempfile.TemporaryDirectory() as directory:
            file = Path(directory) / "PluginsController.java"
            file.write_text(harness)
            subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", str(file)], check=True)
            subprocess.run(["java", "-ea", "-cp", directory, "PluginsController", directory], check=True)
