"""Check real controller compatibility/install paths without running plugin code."""

from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest

from java_source import java_block
from plugin_version_fixture import upstream_and_sdk_versions, versions_for_fixture

ROOT = Path(__file__).resolve().parents[1]
PLUGINS = ROOT / "TMessagesProj/src/main/java/app/exteraless/plugins"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginAppCompatibility(unittest.TestCase):
    def test_declared_upstream_reaches_production_constants_and_policy(self):
        upstream, sdk = upstream_and_sdk_versions()
        gradle = (ROOT / "TMessagesProj/build.gradle").read_text(encoding="utf-8")
        self.assertIn("findProperty('UPSTREAM_VERSION_NAME')", gradle)
        self.assertIn("buildConfigField 'String', 'UPSTREAM_VERSION_NAME', '\"' + upstreamVersionName + '\"'", gradle)
        release = re.search(r"def appVersionName = '(\d+(?:\.\d+)+)'", gradle)
        self.assertIsNotNone(release)
        vars_source = (ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java").read_text(encoding="utf-8")
        field = re.search(r"public static final String UPSTREAM_VERSION_NAME = BuildConfig\.UPSTREAM_VERSION_NAME;", vars_source)
        self.assertIsNotNone(field)
        controller = (PLUGINS / "PluginsController.java").read_text(encoding="utf-8")
        comparator = "\n".join(java_block(controller, signature) for signature in (
            "public static boolean checkVersionConstraint(", "private static int compareVersions(",
            "private static int parseVersionPart(",
        ))
        # Compile the actual plugin constants + version policy and exact comparison
        # methods. Only Android-dependent BuildVars is reduced to its real field;
        # BuildConfig mirrors the two independent Gradle-generated values.
        constants = (PLUGINS / "PluginsConstants.java").read_text(encoding="utf-8")
        constants = constants.replace("package app.exteraless.plugins;\n", "").replace("import org.telegram.messenger.BuildVars;\n", "")
        policy = (PLUGINS / "PluginVersionRequirements.java").read_text(encoding="utf-8").replace("package app.exteraless.plugins;\n", "")
        with tempfile.TemporaryDirectory() as directory:
            tmp = Path(directory)
            (tmp / "PluginsConstants.java").write_text(constants, encoding="utf-8")
            (tmp / "PluginVersionRequirements.java").write_text(policy, encoding="utf-8")
            (tmp / "PluginsController.java").write_text("class PluginsController {\n" + comparator + "\n}", encoding="utf-8")
            (tmp / "BuildVars.java").write_text("class BuildVars {\n" + field.group() + "\n}", encoding="utf-8")
            (tmp / "BuildConfig.java").write_text(
                f'class BuildConfig {{ static final String UPSTREAM_VERSION_NAME = "{upstream}", '
                f'BUILD_VERSION_STRING = "{release.group(1)}"; }}', encoding="utf-8")
            (tmp / "CompatibilityProbe.java").write_text(versions_for_fixture("""
class CompatibilityProbe {
    public static void main(String[] args) {
        assert PluginsConstants.APP_COMPAT_VERSION.equals("@APP_COMPAT_VERSION@");
        assert PluginsConstants.SDK_VERSION.equals("@SDK_VERSION@");
        assert !PluginsConstants.APP_COMPAT_VERSION.equals(BuildConfig.BUILD_VERSION_STRING);
        assert PluginVersionRequirements.error(">=13.1.1", ">=@SDK_VERSION@", false) == null;
        assert !PluginVersionRequirements.canApproveAppMinimum(">=13.1.1", ">=@SDK_VERSION@");
        assert PluginVersionRequirements.error(">=13.1.1", ">=@FUTURE_SDK_VERSION@", true)
                .equals("requires sdk >=@FUTURE_SDK_VERSION@");
        assert PluginVersionRequirements.error(">=@FUTURE_APP_VERSION@", ">=@SDK_VERSION@", false)
                .equals("requires app >=@FUTURE_APP_VERSION@");
        assert PluginVersionRequirements.canApproveAppMinimum(">=@FUTURE_APP_VERSION@", ">=@SDK_VERSION@");
        assert PluginVersionRequirements.error(">=@FUTURE_APP_VERSION@", ">=@SDK_VERSION@", true) == null;
        assert PluginVersionRequirements.error("==@FUTURE_APP_VERSION@", null, true) != null;
        assert PluginVersionRequirements.error("<@APP_COMPAT_VERSION@", null, true) != null;
    }
}
"""), encoding="utf-8")
            subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", *map(str, tmp.glob("*.java"))], check=True)
            subprocess.run(["java", "-ea", "-cp", directory, "CompatibilityProbe"], check=True)

    def test_requirements_and_reviewed_installation(self):
        controller = (PLUGINS / "PluginsController.java").read_text(encoding="utf-8")
        policy = (PLUGINS / "PluginVersionRequirements.java").read_text(encoding="utf-8")
        policy = policy.replace("package app.exteraless.plugins;\n", "")
        methods = "\n".join(java_block(controller, signature) for signature in (
            "private String checkVersionConstraints(",
            "public static boolean checkVersionConstraint(",
            "private static int compareVersions(",
            "private static int parseVersionPart(",
            "void installReviewedPlugin(", "void installPluginFromBackup(", "PluginsBackup.StopKind backupTrialBlock(",
            "static final class BackupIdentityProof", "private boolean hasRegisteredOrCanonicalBackupSource(", "private static String canonicalManagedId(",
            "private boolean matchesBackupDirectoryFacts(", "BackupIdentityProof inspectOfflineBackupIdentities(",
            "private static String pluginFileExtension(", "private java.util.Set<String> elyxArtifactSourcePaths(",
            "private void installPlugin(File source, boolean enable, boolean keepEnabledState, String",
            "private static void copyFile(",
            "private static String metadataCacheKey(",
            "public boolean runPluginPolicyMutation(",
            "private static final class InstallationTrial", "boolean isPipMutationBlocked()",
            "File registeredPluginSourceForReview(",
            "private static boolean hasCanonicalEntry(",
            "private boolean isPluginRuntimeEnabled(", "boolean canLoadPlugin(",
            "public boolean setPluginEnabled(", "private boolean setPluginEnabledLocked(",
            "public void setPluginEnabled(String id, boolean enabled, Utilities.Callback<String> callback)",
            "private static void deliverToggleResult(", "private void requestPluginDisable(",
            "private void enqueuePendingDisables()", "private void drainPendingDisable()", "private void finishPluginDisable(",
            "private static final class PendingDisable", "private static final class ToggleCompletion", "private void unlockLifecycleMutation()",
        ))
        state_source = (PLUGINS / "PluginReplacementState.java").read_text()
        state_methods = "\n".join(line for line in state_source.splitlines() if "private static final String FORCE_DISABLED_PREFIX" in line or "private static final Object ENABLED_RESTORE_MONITOR" in line) + "\n" + "\n".join(java_block(state_source, sig) for sig in (
            "static void recordForcedDisable(", "static boolean isForcedDisabled(",
            "static void finishForcedDisable(", "private static void requireHost(", "private static void preserveForcedDisable(",
        ))
        backup_block = java_block((PLUGINS / "PluginsBackup.java").read_text(), "static String blockReason(")
        # Only the version/registered-file checks prior to Python execution are under test here.
        load = java_block(controller, "private boolean loadPluginInternal(")
        load = load[:load.index("        String result = PythonPluginsEngine")].lstrip()
        methods += "\n" + load + "if (Objects.equals(p.id, failLoadId)) { p.loaded = false; p.loadError = \"injected trial load failure\"; return false; } if(isPipMutationBlocked()){ if(p.requirements!=null&&!p.requirements.isEmpty())throw new AssertionError(\"pip requirements entered skipped trial\");noPipLoads++;if(installationTrial.restoring)noPipRollbackLoads++; } p.loaded = true; loads++; return true; }\n"
        source = """
import java.io.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.ReentrantLock;
import java.nio.file.*;
import java.util.regex.Pattern;

// POLICY

class PluginsBackup {
    enum StopKind { NONE, SAFE_MODE, ENGINE_OFF, ENGINE_BUSY, RECOVERY, SOURCE_CONFLICT, OTHER }
    // BACKUP BLOCK
}
class PluginsConstants {
    static final String APP_COMPAT_VERSION = "@APP_COMPAT_VERSION@", SDK_VERSION = "@SDK_VERSION@";
    static final String PLUGIN_EXT_PY = ".py", PLUGIN_EXT = ".plugin", PLUGIN_EXT_ELYX = ".elyx", PLUGIN_EXT_EAF = ".eaf";
    static final String KEY_PLUGIN_ENABLED_PREFIX = "enabled_";
}

class Plugin {
    String id, path, appVersion, sdkVersion, loadError, loadDebug;
    boolean enabled, loaded;
    List<String> requirements=new ArrayList<>();
}

class JSONArray {final List<String> values;JSONArray(List<String> values){this.values=values;}int length(){return values.size();}}
class JSONObject {
    final String[] fields;
    JSONObject(String wire) { fields = wire.split("[|]", -1); }
    boolean optBoolean(String key) { return fields.length == 4; }
    JSONObject getJSONObject(String key) { return this; }
    JSONArray optJSONArray(String key){return fields.length==4&&key.equals("requirements")?new JSONArray(fields[3].startsWith("req:")?List.of(fields[3].substring(4)):List.of()):null;}
    String optString(String key, String fallback) {
        return fields.length != 4 ? fallback : switch (key) {
            case "id" -> fields[0];
            case "app_version" -> fields[1];
            case "sdk_version" -> fields[2];
            default -> fallback;
        };
    }
    String optString(String key) { return optString(key, ""); }
}

class JsonUtils {
    static String optStringOrNull(JSONObject value, String key) {
        final String text = value.optString(key, null);
        return text == null || text.isEmpty() ? null : text;
    }
}

class PythonPluginsEngine {
    static final PythonPluginsEngine INSTANCE = new PythonPluginsEngine();
    static PythonPluginsEngine getInstance() { return INSTANCE; }
    String readMetadataJsonUncached(String path) { return readMetadataJson(path); }
    boolean pipUnavailable,failLeaseResponse;String pipLease;int leasesAcquired,leasesReleased;
    String snapshotPipReferences(String id){return pipUnavailable?null:"{}";}
    boolean beginPipPreserveLease(String token){if(pipLease!=null)return false;pipLease=token;leasesAcquired++;if(failLeaseResponse){failLeaseResponse=false;return false;}return true;}
    boolean endPipPreserveLease(String token){if(pipLease==null)return true;if(!pipLease.equals(token))return false;pipLease=null;leasesReleased++;return true;}
    void invalidateSettingsMirror(String id) {}
    String readMetadataJson(String path) {
        try {
            return Files.readString(Path.of(path));
        } catch (IOException e) {
            return null;
        }
    }
    void unload(Plugin plugin) { plugin.loaded = false; }
    boolean isStarted(){return true;}
    boolean unloadForDisable(String id,Plugin p){if(p!=null)p.loaded=false;return true;}
    final List<Runnable> jobs=new ArrayList<>();
    void runOnEngine(Runnable job){jobs.add(job);}
    void drain(){while(!jobs.isEmpty())jobs.remove(0).run();}
}
class Utilities {interface Callback<T>{void run(T value);}}
class AndroidUtilities {static void runOnUIThread(Runnable task){task.run();}}
class PluginToggleTrace {
    static PluginToggleTrace start(String id,boolean enabled){return new PluginToggleTrace();}
    static PluginToggleTrace current(){return null;}
    void enterEngine(){}void leaveEngine(){}void mark(String label){}void finish(boolean ok){}
}

class PluginSinkGate {
    static String caller;
    static String callingPlugin() { return caller; }
    static boolean refuseFromPlugin(String action, boolean sensitive) { return caller != null; }
}

class PluginPermissions {
    static final String HOOKS = "hooks";
    static boolean has(String id, String capability) { return false; }
    static boolean hasRecord(String id) { return true; }
    static void clear(String id) {}
}
class PluginTrustLevel { static void clear(String id) {} }
class PluginGrantStore {
    static boolean available = true;
    static final Map<String, String> APPROVALS = new HashMap<>();
    static String getAppVersionApproval(String id) { return APPROVALS.get(id); }
    static boolean setAppVersionApproval(String id, String digest) {
        if (!available) return false;
        if (digest == null) APPROVALS.remove(id);
        else APPROVALS.put(id, digest);
        return true;
    }
}
class FileLog {
    static void w(String message) {}
    static void e(String message, Throwable error) {}
}

class SharedPreferences {
    final Map<String, String> strings = new HashMap<>();
    String getString(String key, String fallback) { return strings.getOrDefault(key, fallback); }
    boolean getBoolean(String key, boolean fallback) { return Boolean.parseBoolean(strings.getOrDefault(key, String.valueOf(fallback))); }
    Editor edit() { return new Editor(); }
    class Editor {
        Editor putBoolean(String key, boolean value) { strings.put(key, Boolean.toString(value)); return this; }
        Editor putString(String key, String value) { strings.put(key, value); return this; }
        Editor remove(String key) { strings.remove(key); return this; }
        void apply() {}
        boolean commit() { return true; }
    }
}

// Real journal source is linked in; this adapter only emulates Android prefs/signing.
class PluginReplacementState {
    // STATE_METHODS
    static void cleanupElyxArtifacts(Object context,String id,Set<String> paths) {}
    static final Map<String,String> nonces = new HashMap<>();
    static boolean failNextAuthorization,failNextStartSign,refuseHardLinks;static int restores;
    static String afterPublishId;static Runnable afterJournalPublished;
    static final PluginReplacementJournal.Disk DISK = new PluginReplacementJournal.Disk() {
        public void syncDirectory(File d) {
            if(afterJournalPublished!=null&&new File(d,"active-"+afterPublishId).isDirectory()){
                Runnable action=afterJournalPublished;afterJournalPublished=null;action.run();
            }
        }
        public boolean linkInitial(File staged,File target) throws IOException {
            if(refuseHardLinks)throw new PluginReplacementJournal.LinkUnavailableException("synthetic EPERM",null);
            try { Files.createLink(target.toPath(), staged.toPath()); return true; }
            catch(FileAlreadyExistsException collision){return false;}
        }
        public boolean sameInitialFile(File a,File b) throws IOException {return Files.isSameFile(a.toPath(),b.toPath());}
        public boolean moveInitial(File staged,File target) throws IOException {
            try {Files.move(staged.toPath(), target.toPath());return true;}
            catch(FileAlreadyExistsException collision){return false;}
        }
        private java.nio.file.attribute.UserDefinedFileAttributeView attrs(File file) {
            return Files.getFileAttributeView(file.toPath(),java.nio.file.attribute.UserDefinedFileAttributeView.class);
        }
        private String fileIdentity(File file, byte[] marker) throws IOException {
            return Files.readAttributes(file.toPath(),java.nio.file.attribute.BasicFileAttributes.class).fileKey()+":"+Base64.getEncoder().encodeToString(marker);
        }
        public String sealMoveFile(File file) throws IOException {
            byte[] marker=UUID.randomUUID().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            attrs(file).write("test-plugin-move",java.nio.ByteBuffer.wrap(marker));
            return fileIdentity(file,marker);
        }
        public boolean matchesMovedFile(File file,String identity) throws IOException {
            if(!attrs(file).list().contains("test-plugin-move"))return false;
            java.nio.ByteBuffer marker=java.nio.ByteBuffer.allocate(attrs(file).size("test-plugin-move"));
            attrs(file).read("test-plugin-move",marker);return identity.equals(fileIdentity(file,marker.array()));
        }

        public String sign(byte[] data) throws IOException {
            if(failNextStartSign&&data.length>6&&data[3]==0x33&&data[5]==1){failNextStartSign=false;throw new IOException("injected mutation phase signing failure");}
            return Base64.getEncoder().encodeToString(data);
        }
        public void arm(String id,String nonce) throws IOException { if(nonces.putIfAbsent(id,nonce)!=null) throw new IOException("already armed"); }
        public boolean authorized(String id,String nonce) { if(failNextAuthorization){failNextAuthorization=false;return false;}return nonce.equals(nonces.get(id)); }
        public void disarm(String id,String nonce) { nonces.remove(id); }
        public void clearOrphan(String id) { nonces.remove(id); }
    };
    static File root(PluginsController c) { return new File(c.directory.getParentFile(),"journal"); }
    static File snapshotFile(PluginsController c,String prefix,String ext) throws IOException {
        File dir = new File(root(c),"snapshots"); dir.mkdirs(); return File.createTempFile(prefix,ext,dir);
    }
    static String snapshot(PluginsController c,String id,File dir,Collection<String> names,String pipRefs,boolean preservePip) {
        if(preservePip!=c.isPipMutationBlocked()||preservePip!=(pipRefs==null)||preservePip!=(PythonPluginsEngine.INSTANCE.pipLease!=null))throw new AssertionError("inexact skipped dependency snapshot or missing lease");
        if (c.beforeBackupSnapshot != null) { Runnable action=c.beforeBackupSnapshot; c.beforeBackupSnapshot=null; action.run(); }
        return c.preferences.getString(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX+id,"@absent") + "|" + Objects.toString(PluginGrantStore.getAppVersionApproval(id), "")
                + "|" + c.settings.getOrDefault(id,"") + "|" + c.grants.getOrDefault(id,"") + "|" + c.pipRefs.getOrDefault(id,"") + "|" + preservePip;
    }
    static void restore(PluginsController c,PluginReplacementJournal.AuthenticatedState state) throws IOException {
        restores++;
        String[] parts = state.state.split("[|]",-1);
        if(parts[0].equals("@absent")) c.preferences.edit().remove(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX+state.id).commit();
        else c.preferences.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX+state.id,Boolean.parseBoolean(parts[0])).commit();
        if(parts[1].isEmpty()) PluginGrantStore.APPROVALS.remove(state.id); else PluginGrantStore.APPROVALS.put(state.id,parts[1]);
        if(parts[2].isEmpty()) c.settings.remove(state.id); else c.settings.put(state.id,parts[2]);
        if(parts[3].isEmpty()) c.grants.remove(state.id); else c.grants.put(state.id,parts[3]);
        if(parts.length<6||!Boolean.parseBoolean(parts[5])){if(parts[4].isEmpty()) c.pipRefs.remove(state.id); else c.pipRefs.put(state.id,parts[4]);}
        preserveForcedDisable(c.preferences,state.id);
    }
    static void commit(PluginsController c,String id) throws IOException {
        c.commits.add(id+":"+c.preferences.getBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX+id,true)
                +":"+new File(root(c),"active-"+id).isDirectory());
        if(Objects.equals(id,c.failCommitId))throw new IOException("injected durable state failure");
        if(isForcedDisabled(c.preferences,id))throw new IOException("plugin was disabled by the user during replacement");
    }
}

class PluginsController {
    interface InstallCallback { void onResult(boolean ok, String error, Plugin plugin); }
    static final String[] PLUGIN_FILE_EXTS = { ".py", ".plugin", ".elyx", ".eaf" };
    static final Pattern PLUGIN_ID = Pattern.compile("[a-z][a-z0-9_]{1,31}");
    final Map<String, Plugin> plugins = new HashMap<>();
    final Map<String, String> knownPaths = new HashMap<>(), metadataJsonCache = new HashMap<>(), verifiedSourceOwners=new HashMap<>();
    final SharedPreferences preferences = new SharedPreferences();
    final Executor fileExecutor = Runnable::run;
    Runnable beforeBackupSnapshot;
    int noPipLoads,noPipRollbackLoads;
    final File directory;
    final PluginsController appContext = this;
    final ReentrantLock lifecycleMutation = new ReentrantLock();
    final Object replacementSettingsMonitor = new Object();
    final Object disableMonitor=new Object();final Map<String,PendingDisable> pendingDisables=new LinkedHashMap<>();
    final Map<String,Long> disableGenerations=new HashMap<>();boolean disableQueued;
    final java.util.concurrent.atomic.AtomicLong runtimeDispatchEpoch=new java.util.concurrent.atomic.AtomicLong();
    volatile String replacingPluginId;
    volatile InstallationTrial installationTrial;
    boolean recoveryBlocked,failBackupSettings,failStartup,safeMode,unloading;
    boolean masterRequested=true;
    String failLoadId,failCommitId;
    final Map<String,String> settings = new HashMap<>(), grants = new HashMap<>(), pipRefs=new HashMap<>();
    final List<String> commits=new ArrayList<>();
    int loads, permissionApplications;
    PluginsController(File directory) { this.directory = directory; }

    File getPluginsDir() { return directory; }
    static boolean isMetadataIdentity(String id){return id!=null&&PLUGIN_ID.matcher(id).matches();}
    boolean isRegularDirectManagedSource(File file)throws IOException{
        return Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS)
                &&file.getCanonicalFile().equals(new File(directory.getCanonicalFile(),file.getName()));
    }
    boolean matchesScannedSource(File file,String digest)throws IOException{
        return isRegularDirectManagedSource(file)&&PluginVersionRequirements.matchesReview(file,digest);
    }
    static class MetadataRead {final Plugin plugin;final String digest;final boolean invalidSource;
        MetadataRead(Plugin p,String d,boolean bad){plugin=p;digest=d;invalidSource=bad;}}
    MetadataRead readPluginMetadataForScan(File file){
        try {
            String digest=PluginVersionRequirements.fingerprint(file);
            Plugin p=readPluginMetadata(file);
            return new MetadataRead(p,digest,!isMetadataIdentity(p.id));
        }catch(Exception e){return null;}
    }
    boolean awaitEngineStarted() { if(failStartup)throw new IllegalStateException("injected startup failure");return true; }
    void applyBackupSettings(String id,String json) {
        expect(lifecycleMutation.isHeldByCurrentThread()&&Objects.equals(replacingPluginId,id),"backup settings outside journal");
        settings.put(id,json);
        if(failBackupSettings)throw new IllegalStateException("failed to restore plugin settings");
    }
    boolean isSafeMode() { return safeMode; }
    boolean isEngineRequested() { return masterRequested; }
    boolean isEngineEnabled() { return masterRequested&&!recoveryBlocked; }
    boolean isRuntimeDispatchAllowed(){return isEngineEnabled()&&!safeMode&&!unloading;}
    boolean isReplacementRecoveryUnavailable() { return recoveryBlocked; }
    void enqueuePendingUnload(){}
    void enqueuePendingRescan(){}
    void enqueuePendingReloads(){}
    void blockReplacementRecovery(Throwable error) { recoveryBlocked=true; }
    void unloadAll() {}
    void notifyPluginsChanged() {}
    void unregisterPluginHooks(String id) {}
    void markUnconsented(String id) {}
    void persistMetadata(String path, String key, String wire) {}
    Plugin getPlugin(String id) { return plugins.get(id); }
    String checkRequiredPlugins(Plugin plugin) { return null; }
    boolean uninstallPluginLocked(String id) { throw new AssertionError("unexpected new-install runtime failure"); }
    boolean hasCanonicalFile(String id) { for(String ext:PLUGIN_FILE_EXTS) if(new File(directory,id+ext).exists()) return true; return false; }
    static boolean isCanonicalFile(File file, String id) {
        for (String ext : PLUGIN_FILE_EXTS) if (file.getName().equals(id + ext)) return true;
        return false;
    }
    static void deliver(InstallCallback callback, boolean ok, String error, Plugin plugin) {
        callback.onResult(ok, error, plugin);
    }
    Plugin readPluginMetadata(File file) {
        return parsePluginMetadata(file, PythonPluginsEngine.getInstance().readMetadataJson(file.getPath()));
    }
    Plugin parsePluginMetadata(File file, String wire) {
        Plugin plugin = new Plugin();
        JSONObject meta = new JSONObject(wire);
        plugin.id = meta.optString("id");
        plugin.path = file.getAbsolutePath();
        plugin.appVersion = JsonUtils.optStringOrNull(meta, "app_version");
        plugin.sdkVersion = JsonUtils.optStringOrNull(meta, "sdk_version");
        JSONArray req=meta.optJSONArray("requirements");plugin.requirements=req==null?null:new ArrayList<>(req.values);
        plugin.loadError = checkVersionConstraints(plugin);
        return plugin;
    }

    // CONTROLLER

    static void expect(boolean good, String message) { if (!good) throw new AssertionError(message); }

    Plugin registerLegacy(Path path, String id) throws Exception {
        Files.writeString(path,id+"|>=@FUTURE_APP_VERSION@|>=@SDK_VERSION@|reviewed legacy bytes");
        Plugin p=readPluginMetadata(path.toFile()); p.enabled=false; p.loaded=false;
        expect(p.loadError.equals("requires app >=@FUTURE_APP_VERSION@"), "legacy manager did not require review");
        plugins.put(id,p);knownPaths.put(id,path.toFile().getAbsolutePath());
        preferences.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX+id,false).commit();
        settings.put(id,"prior settings");grants.put(id,"prior grants");
        return p;
    }

    void tryInstall(Path file, String id, String digest, boolean success, String expectedError) throws Exception {
        tryInstall(file,id,digest == null ? PluginVersionRequirements.fingerprint(file.toFile()) : digest,digest,success,expectedError);
    }
    void tryInstall(Path file, String id, String fileDigest, String digest, boolean success, String expectedError) {
        installReviewedPlugin(file.toFile(), true, id, fileDigest, digest, () -> permissionApplications++,
                (ok, error, plugin) -> {
                    expect(ok == success, "unexpected result: " + error);
                    expect(Objects.equals(expectedError, error), "unexpected error: " + error);
                });
    }

    public static void main(String[] args) throws Exception {
        expect(PluginVersionRequirements.error(">=13.1.1", ">=@SDK_VERSION@", false) == null, "normal upstream 13.1.1 should pass");
        expect(!PluginVersionRequirements.canApproveAppMinimum(">=13.1.1", ">=@SDK_VERSION@"), "ordinary upstream version should not request an exception");
        expect(PluginVersionRequirements.canApproveAppMinimum(">= @FUTURE_APP_VERSION@", ">=@SDK_VERSION@"), "plain lower bound");
        expect(PluginVersionRequirements.canApproveAppMinimum("@FUTURE_APP_VERSION@", null), "bare minimum");
        expect(PluginVersionRequirements.canApproveAppMinimum(">@APP_COMPAT_VERSION@", null), "strict minimum");
        for (String constraint : new String[]{ ">=12.9.2", "<=11.2", "==@FUTURE_APP_VERSION@", ">=@FUTURE_APP_VERSION@,<@FUTURE_APP_VERSION@", ">=999999999999.0" }) {
            expect(!PluginVersionRequirements.canApproveAppMinimum(constraint, null), "inadmissible override " + constraint);
        }
        expect(PluginVersionRequirements.error("==@FUTURE_APP_VERSION@", null, true) != null, "exact equality stays a gate");
        expect(PluginVersionRequirements.error("<@APP_COMPAT_VERSION@", null, true) != null, "upper bound stays a gate");
        expect(PluginVersionRequirements.error(">=@FUTURE_APP_VERSION@", ">=@FUTURE_SDK_VERSION@", true).startsWith("requires sdk "),
                "app consent cannot override an SDK requirement");

        Path directory = Files.createDirectory(Path.of(args[0], "installed"));
        Path source = Path.of(args[0], "demo.plugin");
        Path dest = directory.resolve("demo.py");
        PluginsController c = new PluginsController(directory.toFile());

        String stable = "demo|>=13.1.1||existing";
        String newer = "demo|>=@FUTURE_APP_VERSION@|>=@SDK_VERSION@|reviewed";
        Files.writeString(source, stable);
        c.tryInstall(source, "demo", null, true, null);
        Plugin active = c.getPlugin("demo");
        expect(active.loaded && c.loads == 1 && c.permissionApplications == 1
                && PluginGrantStore.getAppVersionApproval("demo") == null, "ordinary 13.1.1 installation without special approval");
        // A forged app-floor approval is not SDK consent, nor authorization for exact/upper bounds.
        for (String[] blocker : new String[][] {
                {">=13.1.1", ">=@FUTURE_SDK_VERSION@", "requires sdk >=@FUTURE_SDK_VERSION@"},
                {">=@FUTURE_APP_VERSION@", ">=@FUTURE_SDK_VERSION@", "requires sdk >=@FUTURE_SDK_VERSION@"},
                {"==@FUTURE_APP_VERSION@", "", "requires app ==@FUTURE_APP_VERSION@"},
                {"<@APP_COMPAT_VERSION@", "", "requires app <@APP_COMPAT_VERSION@"},
        }) {
            Files.writeString(source, "demo|" + blocker[0] + "|" + blocker[1] + "|blocked review");
            String blockedHash = PluginVersionRequirements.fingerprint(source.toFile());
            c.tryInstall(source, "demo", blockedHash, false, blocker[2]);
            expect(active.loaded && c.loads == 1 && c.permissionApplications == 1
                    && Files.readString(dest).equals(stable), "blocked constraint altered existing plugin or grants");
        }
        Files.writeString(source, stable);
        // Ordinary, compatible sources are also bound to the exact reviewed bytes.
        String ordinaryReview=PluginVersionRequirements.fingerprint(source.toFile());
        Files.writeString(source, stable+" changed");
        c.tryInstall(source,"demo",ordinaryReview,null,false,"plugin file changed; review it again");
        Files.writeString(source, newer);
        c.tryInstall(source, "demo", null, false, "requires app >=@FUTURE_APP_VERSION@");
        expect(active.loaded && Files.readString(dest).equals(stable), "unapproved replacement preserves working plugin");
        String reviewed = PluginVersionRequirements.fingerprint(source.toFile());
        Files.writeString(source, newer + " modified");
        c.tryInstall(source, "demo", reviewed, false, "plugin file changed; review it again");
        expect(c.permissionApplications == 1 && c.loads == 1, "rejected update never grants or loads");
        Files.writeString(source, newer);
        PluginSinkGate.caller = "not_ui";
        c.tryInstall(source, "demo", reviewed, false, "not allowed");
        PluginSinkGate.caller = null;
        PluginGrantStore.available = false;
        c.tryInstall(source, "demo", reviewed, false, "failed to save plugin compatibility approval");
        expect(active.loaded && Files.readString(dest).equals(stable), "approval storage failure preserves working plugin");
        PluginGrantStore.available = true;
        int previousLoads=c.loads;
        c.tryInstall(source, "demo", reviewed, true, null);
        active = c.getPlugin("demo");
        expect(active.loaded && c.loads == previousLoads+1 && c.permissionApplications == 2, "affirmatively reviewed update loads");
        int reviewedLoads=c.loads;
        expect(c.readPluginMetadata(dest.toFile()).loadError == null, "review persists on metadata read after restart");
        Files.writeString(dest, newer + " changed");
        active.loaded = false;
        expect(!c.loadPluginInternal(active) && c.loads == reviewedLoads, "manual re-enable checks installed bytes");
        expect(c.readPluginMetadata(dest.toFile()).loadError.equals("requires app >=@FUTURE_APP_VERSION@"), "new bytes require re-review");
        Files.writeString(source, stable);
        c.tryInstall(source, "demo", null, true, null);
        expect(PluginGrantStore.getAppVersionApproval("demo") == null, "ordinary replacement clears approval");
        // Existing same-ID trial receives an explicit OFF after the durable
        // journal captured enabled=true. Reject trial, restore prior source and
        // state, but NEVER restore the prior enabled choice or reload old code.
        String disabledPrior="demo|>=13.1.1||existing";
        String disabledCandidate="demo|>=12.9.2||trial while disabled";
        Files.writeString(source,disabledCandidate);String disableDigest=PluginVersionRequirements.fingerprint(source.toFile());
        int beforeDisableLoads=c.loads;
        c.settings.put("demo","old disable settings");c.grants.put("demo","old disable grants");
        List<String> disableResults=new ArrayList<>();
        c.installReviewedPlugin(source.toFile(),true,"demo",disableDigest,null,()->{
            c.settings.put("demo","trial settings");c.grants.put("demo","trial grants");
            Thread userDisable=new Thread(()->c.setPluginEnabled("demo",false,disableResults::add));
            userDisable.start();try{userDisable.join();}catch(InterruptedException e){throw new RuntimeException(e);}
            expect(disableResults.isEmpty()&&PluginReplacementState.isForcedDisabled(c.preferences,"demo")
                    &&!c.preferences.getBoolean("enabled_demo",true),"same-ID disable not independently persisted");
        },(ok,error,p)->expect(!ok,"disabled replacement succeeded"));
        expect(Files.readString(dest).equals(disabledPrior)&&c.settings.get("demo").equals("old disable settings")
                &&c.grants.get("demo").equals("old disable grants")&&!c.getPlugin("demo").enabled&&!c.getPlugin("demo").loaded
                &&c.loads==beforeDisableLoads&&disableResults.isEmpty()&&!c.preferences.getBoolean("enabled_demo",true),
                "same-ID rollback resurrected enabled state/old code or lost prior source/settings");
        PythonPluginsEngine.INSTANCE.drain();
        expect(disableResults.size()==1&&disableResults.get(0)==null&&!PluginReplacementState.isForcedDisabled(c.preferences,"demo")
                &&!c.preferences.getBoolean("enabled_demo",true),"same-ID disable not finalized after journal rollback");
        expect(c.setPluginEnabled("demo",true)&&c.getPlugin("demo").loaded,"explicit reenable after rollback failed");

        try (var files = Files.list(directory)) {
            expect(files.count() == 1, "no failed staging files left behind");
        }
        // A noncanonical legacy registered source needs a canonical exact-digest trial,
        // never a weaker path gate. The exposed Plugin.path is not source authority.
        Path legacy=directory.resolve("oldname.py"), canonical=directory.resolve("legacy.py");
        Plugin oldLegacy=c.registerLegacy(legacy,"legacy"); oldLegacy.path=source.toString();
        expect(c.registeredPluginSourceForReview("legacy").equals(legacy.toFile()),"manager trusted mutable Plugin.path");
        String legacyDigest=PluginVersionRequirements.fingerprint(legacy.toFile());
        c.tryInstall(legacy,"legacy",legacyDigest,true,null);
        expect(!Files.exists(legacy)&&Files.exists(canonical)&&c.getPlugin("legacy").loaded
                && c.knownPaths.get("legacy").equals(canonical.toFile().getAbsolutePath())
                && legacyDigest.equals(PluginVersionRequirements.fingerprint(canonical.toFile()))
                && "prior settings".equals(c.settings.get("legacy")),"legacy canonical review lost bytes/state or failed to load");
        // A canonical path that appeared since the manager scan must not be overwritten.
        Path collision=directory.resolve("oldcollision.py"), collisionTarget=directory.resolve("collision.py");
        Plugin collisionOld=c.registerLegacy(collision,"collision");
        Files.writeString(collisionTarget,"preexisting canonical source");
        String collisionDigest=PluginVersionRequirements.fingerprint(collision.toFile());
        c.tryInstall(collision,"collision",collisionDigest,false,"canonical plugin source already exists; rescan and review it");
        expect(Files.exists(collision)&&Files.readString(collisionTarget).equals("preexisting canonical source")
                && c.getPlugin("collision")==collisionOld && !collisionOld.enabled,"legacy collision overwrote preexisting canonical source");
        // A failed relocated trial restores the original filename, exact bytes and per-ID
        // preferences. It leaves the old manager review disabled and retryable.
        Path bad=directory.resolve("oldbad.py"), badTarget=directory.resolve("bad.py");
        Plugin badOld=c.registerLegacy(bad,"bad");String badDigest=PluginVersionRequirements.fingerprint(bad.toFile());
        c.failLoadId="bad";
        c.installReviewedPlugin(bad.toFile(),true,"bad",badDigest,badDigest,()->{
            c.settings.put("bad","candidate settings");c.grants.put("bad","candidate grants");
        },(ok,error,p)->expect(!ok&&"injected trial load failure".equals(error),"failed canonical trial reported success: "+error));
        c.failLoadId=null;
        expect(Files.exists(bad)&&!Files.exists(badTarget)&&badDigest.equals(PluginVersionRequirements.fingerprint(bad.toFile()))
                && c.getPlugin("bad")==badOld && !badOld.enabled&&!badOld.loaded && badOld.loadError.startsWith("requires app ")
                && c.knownPaths.get("bad").equals(bad.toFile().getAbsolutePath()) && PluginGrantStore.getAppVersionApproval("bad")==null
                && "prior settings".equals(c.settings.get("bad")) && "prior grants".equals(c.grants.get("bad")),"failed legacy trial lost old path/settings/grants or approval");
        // Relocation has the same optional enable choice as an in-place manager review.
        Path off=directory.resolve("oldoff.py"), offTarget=directory.resolve("off.py");
        c.registerLegacy(off,"off");String offDigest=PluginVersionRequirements.fingerprint(off.toFile());int beforeOff=c.loads;
        c.installReviewedPlugin(off.toFile(),false,"off",offDigest,offDigest,()->{},(ok,error,p)->expect(ok,"disabled legacy review failed: "+error));
        expect(!Files.exists(off)&&Files.exists(offTarget)&&!c.getPlugin("off").enabled&&!c.getPlugin("off").loaded&&c.loads==beforeOff,"disabled legacy review executed or lost file");
        // A first install must remain durably OFF throughout source publication and
        // consent/settings application. Above-floor and normal disabled choices
        // never execute and both finalize their initial journals.
        for (String id : List.of("normaloff","higheroff")) {
            Path fresh=Path.of(args[0],id+".plugin"), target=directory.resolve(id+".py");
            boolean higher=id.equals("higheroff"); Files.writeString(fresh,id+"|"+(higher?">=@FUTURE_APP_VERSION@":">=12.9.2")+"||initial review");
            String hash=PluginVersionRequirements.fingerprint(fresh.toFile());int before=c.loads;
            c.installReviewedPlugin(fresh.toFile(),false,id,hash,higher?hash:null,()->{
                expect(target.toFile().isFile() && !c.preferences.getBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX+id,true)
                        && new File(PluginReplacementState.root(c),"active-"+id).isDirectory(),"initial source/consent exposed without disabled journal");
                c.settings.put(id,"reviewed settings");c.grants.put(id,"reviewed grants");
            },(ok,error,p)->expect(ok,"disabled first install failed: "+error));
            expect(target.toFile().isFile()&&!c.getPlugin(id).enabled&&!c.getPlugin(id).loaded&&c.loads==before
                    && !c.preferences.getBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX+id,true)
                    && !new File(PluginReplacementState.root(c),"active-"+id).exists(),"disabled first install auto-enabled or left journal");
            expect(c.commits.contains(id+":false:true"),"disabled state not committed while journal active");
        }
        // Enabled first install authorizes a live trial only AFTER durable OFF
        // commit, and finalizes only after the actual runtime trial succeeds.
        Path on=Path.of(args[0],"freshon.plugin");Files.writeString(on,"freshon|>=12.9.2||enabled initial");
        String onDigest=PluginVersionRequirements.fingerprint(on.toFile());int beforeOn=c.loads;
        c.installReviewedPlugin(on.toFile(),true,"freshon",onDigest,null,()->expect(!c.preferences.getBoolean("enabled_freshon",true),"first grant callback had enabled source"),
                (ok,error,p)->expect(ok,"enabled first install failed: "+error));
        expect(c.loads==beforeOn+1&&c.getPlugin("freshon").loaded&&c.commits.contains("freshon:false:true")&&c.commits.contains("freshon:true:true")
                && c.commits.indexOf("freshon:false:true")<c.commits.indexOf("freshon:true:true"),"first live trial preceded durable reviewed OFF state");
        // A failed first trial has no old source to uninstall. Authenticated rollback
        // restores previous orphan settings/approval/dependency refs and removes just
        // the candidate source, including failure after enabling for the live trial.
        String failId="freshbad";Path fail=Path.of(args[0],failId+".plugin");Files.writeString(fail,failId+"|>=@FUTURE_APP_VERSION@||failed initial");
        String failHash=PluginVersionRequirements.fingerprint(fail.toFile());
        c.settings.put(failId,"prior orphan settings");c.grants.put(failId,"prior orphan grants");c.pipRefs.put(failId,"prior orphan refs");
        PluginGrantStore.APPROVALS.put(failId,"prior orphan approval"); c.failLoadId=failId;
        c.installReviewedPlugin(fail.toFile(),true,failId,failHash,failHash,()->{
            c.settings.put(failId,"candidate settings");c.grants.put(failId,"candidate grants");c.pipRefs.put(failId,"candidate refs");
        },(ok,error,p)->expect(!ok&&"injected trial load failure".equals(error),"initial failure reported success: "+error));
        c.failLoadId=null;
        expect(!Files.exists(directory.resolve(failId+".py"))&&c.getPlugin(failId)==null&&!c.knownPaths.containsKey(failId)
                && c.preferences.getString("enabled_"+failId,null)==null&&"prior orphan approval".equals(PluginGrantStore.getAppVersionApproval(failId))
                && "prior orphan settings".equals(c.settings.get(failId))&&"prior orphan grants".equals(c.grants.get(failId))
                && "prior orphan refs".equals(c.pipRefs.get(failId)),"failed initial trial lost prior unrelated state or left executable source");
        // Interrupted/failed durable state before enabling never runs plugin code.
        Path stop=Path.of(args[0],"firststop.plugin");Files.writeString(stop,"firststop|>=12.9.2||durability failure");
        String stopHash=PluginVersionRequirements.fingerprint(stop.toFile());int beforeStop=c.loads;c.failCommitId="firststop";
        c.installReviewedPlugin(stop.toFile(),true,"firststop",stopHash,null,()->{},
                (ok,error,p)->expect(!ok&&"injected durable state failure".equals(error),"initial commit failure reported success: "+error));
        c.failCommitId=null;
        expect(c.loads==beforeStop&&!Files.exists(directory.resolve("firststop.py"))&&c.preferences.getString("enabled_firststop",null)==null,
                "initial commit failure executed or exposed incomplete source");
        // The real controller backup adapter must carry its per-source digest
        // through the actual install journal path. Same ID is not sufficient.
        String backupId="restoreme";
        Path upload=Path.of(args[0],"restore-upload.py"), restored=directory.resolve(backupId+".py");
        String bytesA=backupId+"|>=12.9.2||backup A",bytesB=backupId+"|>=12.9.2||backup B";
        Files.writeString(upload,bytesA);String hashA=PluginVersionRequirements.fingerprint(upload.toFile());
        c.installPluginFromBackup(upload.toFile(),backupId,hashA,false,"settings A",
                (ok,error,p)->expect(ok,"initial backup restore failed: "+error));
        expect(Files.readString(restored).equals(bytesA)&&c.settings.get(backupId).equals("settings A")
                && !c.getPlugin(backupId).enabled&&PluginGrantStore.getAppVersionApproval(backupId)==null,"initial backup state mismatch");
        Files.writeString(upload,bytesB);String hashB=PluginVersionRequirements.fingerprint(upload.toFile());
        c.installPluginFromBackup(upload.toFile(),backupId,hashA,true,"stale settings",
                (ok,error,p)->expect(!ok&&"plugin file changed; review it again".equals(error),"same-ID backup digest mismatch accepted"));
        expect(Files.readString(restored).equals(bytesA)&&c.settings.get(backupId).equals("settings A")&&!c.getPlugin(backupId).enabled,
                "digest mismatch changed restored source/settings/enable");
        // Backup settings application failure after source promotion rolls back
        // the prior exact source and settings through the same actual journal.
        c.failBackupSettings=true;
        c.installPluginFromBackup(upload.toFile(),backupId,hashB,true,"settings B",
                (ok,error,p)->expect(!ok&&"failed to restore plugin settings".equals(error),"backup settings failure reported success: "+error));
        c.failBackupSettings=false;
        expect(Files.readString(restored).equals(bytesA)&&c.settings.get(backupId).equals("settings A")&&!c.getPlugin(backupId).enabled,
                "backup settings failure did not roll back old state");
        c.installPluginFromBackup(upload.toFile(),backupId,hashB,true,"settings B",
                (ok,error,p)->expect(ok,"second exact backup restore failed: "+error));
        expect(Files.readString(restored).equals(bytesB)&&c.settings.get(backupId).equals("settings B")
                &&c.getPlugin(backupId).enabled&&PluginGrantStore.getAppVersionApproval(backupId)==null,"second exact backup state mismatch");
        c.failStartup=true;
        int[] startupCalls={0};
        c.installPluginFromBackup(upload.toFile(),backupId,hashB,false,"unused",
                (ok,error,p)->{startupCalls[0]++;expect(!ok&&"Python engine failed to start".equals(error),"startup failure result");});
        c.failStartup=false;
        expect(startupCalls[0]==1&&c.settings.get(backupId).equals("settings B")&&c.getPlugin(backupId).enabled,
                "startup exception lost backup callback or changed state");
        // An enabled existing backup replacement requires an actual trial;
        // the live mode is checked under the install lifecycle lock, before
        // journaling or touching the previous source/settings.
        c.getPlugin(backupId).loaded=false;
        for(boolean safe:new boolean[]{false,true}){
            c.masterRequested=safe;c.safeMode=safe;
            int commitsBefore=c.commits.size();
            c.installPluginFromBackup(upload.toFile(),backupId,hashB,true,"must not apply",
                    (ok,error,p)->expect(!ok&&error.contains(safe?"Safe Mode":"engine is off"),"blocked replacement result: "+error));
            expect(c.commits.size()==commitsBefore&&Files.readString(restored).equals(bytesB)
                    &&c.settings.get(backupId).equals("settings B")&&c.getPlugin(backupId).enabled
                    &&!new File(PluginReplacementState.root(c),"active-"+backupId).exists(),"mode gate mutated existing source or settings");
        }
        // Do not weaken the trial requirement, but a new or explicitly OFF
        // source can be restored while the engine is off without execution.
        c.masterRequested=false;c.safeMode=false;int offLoads=c.loads;
        String newBackup="backupnew";Path newBackupPath=Path.of(args[0],"new-upload.py");
        Files.writeString(newBackupPath,newBackup+"|>=12.9.2||new while off");
        c.installPluginFromBackup(newBackupPath.toFile(),newBackup,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),true,"new settings",
                (ok,error,p)->expect(ok,"new off backup failed: "+error));
        c.installPluginFromBackup(upload.toFile(),backupId,hashB,false,"disabled settings",
                (ok,error,p)->expect(ok,"disabled off replacement failed: "+error));
        expect(c.loads==offLoads&&c.getPlugin(newBackup).enabled&&!c.getPlugin(newBackup).loaded
                &&!c.getPlugin(backupId).enabled&&!c.getPlugin(backupId).loaded
                &&c.settings.get(backupId).equals("disabled settings"),"off backup loaded code or lost valid disabled state");
        // A genuinely new source or sole proved disabled replacement is also
        // allowed in Safe Mode without executing either generation.
        c.masterRequested=true;c.safeMode=true;
        for(boolean enabled:new boolean[]{false,true}){
            String freshId=enabled?"safenewon":"safenewoff";
            Files.writeString(newBackupPath,freshId+"|>=12.9.2||new in safe mode");
            c.installPluginFromBackup(newBackupPath.toFile(),freshId,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),enabled,"safe settings",
                    (ok,error,p)->expect(ok,"true new Safe Mode backup failed: "+error));
            expect(c.getPlugin(freshId).enabled==enabled&&!c.getPlugin(freshId).loaded,"Safe Mode fresh restore ran code or lost requested enable state");
        }
        c.installPluginFromBackup(upload.toFile(),backupId,hashB,false,"safe disabled settings",
                (ok,error,p)->expect(ok,"verified disabled Safe Mode replacement failed: "+error));
        expect(c.loads==offLoads&&!c.getPlugin(backupId).enabled&&!c.getPlugin(backupId).loaded&&c.settings.get(backupId).equals("safe disabled settings"),"Safe Mode disabled restore ran code or lost settings");
        c.masterRequested=false;c.safeMode=false;
        // A cold OFF registry can hide a noncanonical existing plugin ID.
        // The actual under-lock trial check verifies static identity without
        // registering/normalizing it, and refuses to publish a canonical shadow.
        Path legacyCold=directory.resolve("unknown-old-name.py"),legacyUpload=Path.of(args[0],"legacy-backup.py");
        String oldLegacyBytes="legacycold|>=12.9.2||existing offline legacy";
        Files.writeString(legacyCold,oldLegacyBytes);Files.writeString(legacyUpload,"legacycold|>=12.9.2||new backup");
        c.settings.put("legacycold","prior legacy settings");
        expect(c.getPlugin("legacycold")==null&&!c.knownPaths.containsKey("legacycold"),"legacy cold fixture registered");
        c.installPluginFromBackup(legacyUpload.toFile(),"legacycold",PluginVersionRequirements.fingerprint(legacyUpload.toFile()),true,"must preserve legacy",
                (ok,error,p)->expect(!ok&&error.contains("engine is off"),"cold legacy replacement accepted without trial: "+error));
        expect(Files.readString(legacyCold).equals(oldLegacyBytes)&&!Files.exists(directory.resolve("legacycold.py"))
                &&c.settings.get("legacycold").equals("prior legacy settings")&&c.getPlugin("legacycold")==null
                &&!c.knownPaths.containsKey("legacycold"),"cold legacy proof changed registry/source/settings");
        // A disabled restore can shadow the same actual source too; the
        // current mode and absence of a manager row are not proof of first install.
        for(boolean warm:new boolean[]{false,true}) {
            c.masterRequested=warm;
            for(boolean enabled:new boolean[]{false,true}) {
                if(!warm&&enabled) continue; // existing enabled OFF hold tested above
                c.installPluginFromBackup(legacyUpload.toFile(),"legacycold",PluginVersionRequirements.fingerprint(legacyUpload.toFile()),enabled,"must preserve legacy",
                        (ok,error,p)->expect(!ok&&error.contains("not uniquely verified"),"unregistered legacy restore shadowed prior source: "+error));
                expect(Files.readString(legacyCold).equals(oldLegacyBytes)&&!Files.exists(directory.resolve("legacycold.py"))
                        &&c.settings.get("legacycold").equals("prior legacy settings")&&c.getPlugin("legacycold")==null
                        &&!c.knownPaths.containsKey("legacycold")&&!new File(PluginReplacementState.root(c),"active-legacycold").exists(),"unsafe legacy restore touched source, settings, or registry");
            }
        }
        // Once the sole legitimate legacy owner is explicitly discovered, it
        // can be replaced through its actual source path in the journal.
        Plugin registeredLegacy=c.readPluginMetadata(legacyCold.toFile());registeredLegacy.loaded=false;registeredLegacy.enabled=false;
        c.plugins.put("legacycold",registeredLegacy);c.knownPaths.put("legacycold",legacyCold.toFile().getAbsolutePath());
        c.masterRequested=false;
        c.failBackupSettings=true;
        c.installPluginFromBackup(legacyUpload.toFile(),"legacycold",PluginVersionRequirements.fingerprint(legacyUpload.toFile()),false,"failed settings",
                (ok,error,p)->expect(!ok&&error.contains("failed to restore plugin settings"),"registered legacy rollback fixture not reached: "+error));
        c.failBackupSettings=false;
        expect(Files.readString(legacyCold).equals(oldLegacyBytes)&&!Files.exists(directory.resolve("legacycold.py"))
                &&c.settings.get("legacycold").equals("prior legacy settings"),"registered legacy rollback lost prior source/settings");
        c.installPluginFromBackup(legacyUpload.toFile(),"legacycold",PluginVersionRequirements.fingerprint(legacyUpload.toFile()),false,"reviewed restore settings",
                (ok,error,p)->expect(ok,"sole registered disabled legacy restore failed: "+error));
        expect(!Files.exists(legacyCold)&&Files.isRegularFile(directory.resolve("legacycold.py"))
                &&c.settings.get("legacycold").equals("reviewed restore settings")&&!c.getPlugin("legacycold").enabled&&!c.getPlugin("legacycold").loaded,"registered legacy replacement not canonicalized through journal");
        // A changed source between static proof and authenticated journal
        // capture must not be overwritten as the previously verified owner.
        Path legacyCanonical=directory.resolve("legacycold.py");
        String unrelated="other_id|>=12.9.2||changed after static proof";
        c.beforeBackupSnapshot=()->{try{Files.writeString(legacyCanonical,unrelated);}catch(IOException e){throw new RuntimeException(e);}};
        c.installPluginFromBackup(legacyUpload.toFile(),"legacycold",PluginVersionRequirements.fingerprint(legacyUpload.toFile()),false,"must not change prior preferences",
                (ok,error,p)->expect(!ok&&error.contains("not uniquely verified"),"journal identity mismatch accepted: "+error));
        expect(Files.readString(legacyCanonical).equals(unrelated)&&c.settings.get("legacycold").equals("reviewed restore settings")
                &&!new File(PluginReplacementState.root(c),"active-legacycold").exists(),"journal proof mismatch changed source/settings or left active journal");
        // A fresh target can acquire a legacy owner after the locked static
        // proof, while the journal is being prepared. Name, digest, and
        // regular-file facts must all be revalidated before the first mutation.
        for(String kind:List.of("new","morph","nonfile")) {
            String target="afterproof_"+kind;
            Path lateSource=directory.resolve("late-"+kind+"-legacy.py");
            if(kind.equals("morph")) Files.writeString(lateSource,"other_owner|>=12.9.2||unrelated before proof");
            if(kind.equals("nonfile")) Files.createDirectory(lateSource);
            String incoming=target+"|>=12.9.2||incoming backup";
            String lateBytes=target+"|>=12.9.2||external source after proof";
            Files.writeString(newBackupPath,incoming);c.settings.put(target,"prior state");
            int commitsBefore=c.commits.size(),restoresBefore=PluginReplacementState.restores;
            c.beforeBackupSnapshot=()->{try{if(kind.equals("nonfile"))Files.delete(lateSource);Files.writeString(lateSource,lateBytes);}catch(IOException e){throw new RuntimeException(e);}};
            c.installPluginFromBackup(newBackupPath.toFile(),target,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),false,"must not apply",
                    (ok,error,p)->expect(!ok&&error.contains("not uniquely verified"),"postproof "+kind+" legacy source was shadowed: "+error));
            expect(Files.readString(lateSource).equals(lateBytes)&&!Files.exists(directory.resolve(target+".py"))
                    &&c.settings.get(target).equals("prior state")&&c.getPlugin(target)==null&&!c.knownPaths.containsKey(target)
                    &&c.commits.size()==commitsBefore&&PluginReplacementState.restores==restoresBefore
                    &&!new File(PluginReplacementState.root(c),"active-"+target).exists(),"postproof "+kind+" mismatch wrote or restored unmodified state");
        }
        c.masterRequested=true;
        // Another thread while a replacement holds its lifecycle ownership must not
        // write consent; trusted or untrusted plugin callers cannot mutate consent either.
        c.lifecycleMutation.lock();
        try {
            var worker = new Thread(() -> expect(!c.runPluginPolicyMutation(() -> { throw new AssertionError("concurrent consent write"); }),"policy lock bypass"));
            var failures = new ArrayList<Throwable>();
            worker.setUncaughtExceptionHandler((t,e)->failures.add(e)); worker.start(); worker.join();
            expect(failures.isEmpty(), "concurrent consent check failed");
        } finally { c.lifecycleMutation.unlock(); }
        PluginSinkGate.caller="plugin";
        expect(!c.runPluginPolicyMutation(() -> { throw new AssertionError("plugin wrote consent"); }),"plugin policy mutation bypass");
        PluginSinkGate.caller=null;
        expect(c.runPluginPolicyMutation(() -> {}), "host consent mutation denied");
        // If finalizing an untouched but mismatched journal fails, do not
        // fall through to live rollback. Block the runtime for recovery and
        // leave the external path and current preferences alone.
        String finishId="finishproof";Path finishLegacy=directory.resolve("finish-late-legacy.py");
        Files.writeString(newBackupPath,finishId+"|>=12.9.2||incoming");c.settings.put(finishId,"prior finish settings");
        int priorRestoreCalls=PluginReplacementState.restores;
        c.beforeBackupSnapshot=()->{try{Files.writeString(finishLegacy,finishId+"|>=12.9.2||late external owner");PluginReplacementState.failNextAuthorization=true;}catch(IOException e){throw new RuntimeException(e);}};
        c.installPluginFromBackup(newBackupPath.toFile(),finishId,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),false,"must not apply",
                (ok,error,p)->expect(!ok&&error.contains("recovery required"),"untouched journal finish failure not reported: "+error));
        expect(c.recoveryBlocked&&Files.isRegularFile(finishLegacy)&&!Files.exists(directory.resolve(finishId+".py"))
                &&c.settings.get(finishId).equals("prior finish settings")&&PluginReplacementState.restores==priorRestoreCalls
                &&new File(PluginReplacementState.root(c),"active-"+finishId).isDirectory(),"failed untouched journal finish ran live rollback or mutated state");
        PluginReplacementJournal.recoverAll(PluginReplacementState.root(c),directory.toFile(),PluginReplacementState.DISK,state->PluginReplacementState.restore(c,state));
        expect(PluginReplacementState.restores==priorRestoreCalls&&Files.isRegularFile(finishLegacy)&&!new File(PluginReplacementState.root(c),"active-"+finishId).exists(),"cold PREPARED initial recovery mutated state");
        c.recoveryBlocked=false;
        // Existing replacement: another canonical alternate appears AFTER the
        // signed journal captured its absence. Untouched finish loses its
        // authorization once. Cold recovery must preserve this foreign file,
        // not treat it as the candidate that was never published.
        Path foreignAlternate=directory.resolve(backupId+".plugin");
        String priorBackupSettings=c.settings.get(backupId),priorBackupBytes=Files.readString(restored);
        int priorColdRestores=PluginReplacementState.restores;
        PluginReplacementState.afterPublishId=backupId;
        PluginReplacementState.afterJournalPublished=()->{try{Files.writeString(foreignAlternate,"foreign_owner|>=12.9.2||unrelated alternate");PluginReplacementState.failNextAuthorization=true;}catch(IOException e){throw new RuntimeException(e);}};
        c.installPluginFromBackup(upload.toFile(),backupId,hashB,false,"must preserve old settings",
                (ok,error,p)->expect(!ok&&error.contains("recovery required"),"existing untouched finish failure not reported: "+error));
        expect(c.recoveryBlocked&&Files.isRegularFile(foreignAlternate)&&Files.readString(restored).equals(priorBackupBytes)&&c.settings.get(backupId).equals(priorBackupSettings)
                &&PluginReplacementState.restores==priorColdRestores,"existing PREPARED finish mutated live source/settings");
        PluginReplacementJournal.recoverAll(PluginReplacementState.root(c),directory.toFile(),PluginReplacementState.DISK,state->PluginReplacementState.restore(c,state));
        expect(Files.readString(foreignAlternate).contains("foreign_owner")&&Files.readString(restored).equals(priorBackupBytes)&&c.settings.get(backupId).equals(priorBackupSettings)
                &&PluginReplacementState.restores==priorColdRestores&&!new File(PluginReplacementState.root(c),"active-"+backupId).exists(),"existing cold PREPARED recovery deleted foreign alternate or restored untouched state");
        Files.delete(foreignAlternate);c.recoveryBlocked=false;
        // A damaged global dependency ledger does not prove there were no
        // previous refs. A verified dependency-free restore must preserve
        // those unknown refs without reading/resetting them, even on rollback.
        PythonPluginsEngine.INSTANCE.pipUnavailable=true;
        String noPipId="nopipdemo";Files.writeString(newBackupPath,noPipId+"|>=12.9.2||dependency free candidate");
        c.pipRefs.put(noPipId,"unreadable prior ownership");int noPipLoadsBefore=c.noPipLoads;
        c.installPluginFromBackup(newBackupPath.toFile(),noPipId,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),true,"first no-pip settings",
                (ok,error,p)->expect(ok,"corrupt ledger blocked verified no-pip first backup: "+error));
        expect(c.noPipLoads==noPipLoadsBefore+1&&c.getPlugin(noPipId).loaded&&c.pipRefs.get(noPipId).equals("unreadable prior ownership")&&!c.isPipMutationBlocked()&&PythonPluginsEngine.INSTANCE.pipLease==null,"no-pip install reset unknown refs or leaked runtime fence");
        Path noPipInstalled=directory.resolve(noPipId+".py");String noPipOld=Files.readString(noPipInstalled);
        Files.writeString(newBackupPath,noPipId+"|>=12.9.2||updated no-pip");c.failBackupSettings=true;int noPipRollbackBefore=c.noPipRollbackLoads;
        c.installPluginFromBackup(newBackupPath.toFile(),noPipId,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),true,"must roll back",
                (ok,error,p)->expect(!ok&&error.contains("failed to restore plugin settings"),"no-pip rollback fixture failed: "+error));
        c.failBackupSettings=false;
        expect(Files.readString(noPipInstalled).equals(noPipOld)&&c.settings.get(noPipId).equals("first no-pip settings")&&c.noPipRollbackLoads==noPipRollbackBefore+1&&c.pipRefs.get(noPipId).equals("unreadable prior ownership"),"no-pip rollback reset unknown refs or did not reapply fence");
        Files.writeString(newBackupPath,noPipId+"|>=12.9.2||req:dependency==1");
        c.installPluginFromBackup(newBackupPath.toFile(),noPipId,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),false,"must not apply",
                (ok,error,p)->expect(!ok&&error.contains("dependency data could not be verified"),"dependency-bearing candidate bypassed corrupt ledger: "+error));
        expect(Files.readString(noPipInstalled).equals(noPipOld)&&c.settings.get(noPipId).equals("first no-pip settings"),"blocked candidate modified source/settings");
        // An existing source with requirements cannot be assumed ref-free just
        // because the candidate declares none (including disabled installs).
        Files.writeString(noPipInstalled,noPipId+"|>=12.9.2||req:prior==1");
        Files.writeString(newBackupPath,noPipId+"|>=12.9.2||dependency free update");
        c.installPluginFromBackup(newBackupPath.toFile(),noPipId,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),false,"must not apply",
                (ok,error,p)->expect(!ok&&error.contains("dependency data could not be verified"),"prior requirements bypassed corrupt ledger: "+error));
        expect(Files.readString(noPipInstalled).contains("req:prior")&&c.pipRefs.get(noPipId).equals("unreadable prior ownership"),"prior requirement refusal changed data");
        Files.writeString(noPipInstalled,noPipOld);
        c.beforeBackupSnapshot=()->{try{Files.writeString(noPipInstalled,noPipId+"|>=12.9.2||req:raced==1");}catch(IOException e){throw new RuntimeException(e);}};
        c.installPluginFromBackup(newBackupPath.toFile(),noPipId,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),false,"must not apply",
                (ok,error,p)->expect(!ok&&error.contains("not uniquely verified"),"changed prior source after no-pip proof accepted: "+error));
        expect(Files.readString(noPipInstalled).contains("req:raced")&&c.settings.get(noPipId).equals("first no-pip settings")&&c.pipRefs.get(noPipId).equals("unreadable prior ownership"),"changed prior no-pip proof mutated state");
        // An ordinary reviewed first install uses the same no-pip path; an
        // unregistered legacy owner must not be treated as absence.
        String ordinary="nopipordinary";Files.writeString(newBackupPath,ordinary+"|>=12.9.2||ordinary dependency free");
        c.installReviewedPlugin(newBackupPath.toFile(),false,ordinary,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),null,null,
                (ok,error,p)->expect(ok,"ordinary no-pip first install failed: "+error));
        expect(Files.isRegularFile(directory.resolve(ordinary+".py"))&&!c.getPlugin(ordinary).loaded,"ordinary no-pip installation not retained");
        String hidden="nopiphidden";Path hiddenLegacy=directory.resolve("nopip-legacy.py");Files.writeString(hiddenLegacy,hidden+"|>=12.9.2||legacy source");Files.writeString(newBackupPath,hidden+"|>=12.9.2||ordinary candidate");
        c.installReviewedPlugin(newBackupPath.toFile(),false,hidden,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),null,null,
                (ok,error,p)->expect(!ok&&error.contains("dependency data could not be verified"),"hidden prior no-pip path shadowed: "+error));
        expect(Files.isRegularFile(hiddenLegacy)&&!Files.exists(directory.resolve(hidden+".py")),"hidden prior source mutated");
        // A lease acquisition response can fail after Python acquired it;
        // finally must release that exact token without admitting the trial.
        String lostLease="lostlease";Files.writeString(newBackupPath,lostLease+"|>=12.9.2||dependency free");
        PythonPluginsEngine.INSTANCE.failLeaseResponse=true;int lostBefore=PythonPluginsEngine.INSTANCE.leasesReleased;
        c.installPluginFromBackup(newBackupPath.toFile(),lostLease,PluginVersionRequirements.fingerprint(newBackupPath.toFile()),false,"must not apply",
                (ok,error,p)->expect(!ok&&error.contains("safely preserve"),"failed lease response authorized no-pip transaction: "+error));
        expect(PythonPluginsEngine.INSTANCE.pipLease==null&&PythonPluginsEngine.INSTANCE.leasesReleased==lostBefore+1&&!Files.exists(directory.resolve(lostLease+".py"))&&!c.settings.containsKey(lostLease)&&!c.isPipMutationBlocked(),"lost lease response leaked lease or mutated source/settings");
        expect(PythonPluginsEngine.INSTANCE.leasesAcquired==PythonPluginsEngine.INSTANCE.leasesReleased,"successful/failed/rolled-back no-pip trials leaked a lease");
        PythonPluginsEngine.INSTANCE.pipUnavailable=false;
        // A failed STARTED signature cannot authorize an initial disabled-pref
        // commit, source publication, or an ordinary existing replacement.
        for(boolean initial:new boolean[]{true,false}){
            String target=initial?"phasefailure":backupId;Path incomingPath=initial?newBackupPath:upload;
            if(initial){Files.writeString(incomingPath,target+"|>=12.9.2||new");c.settings.put(target,"prior phase state");}
            String previousSettings=c.settings.get(target);int priorCommits=c.commits.size(),previousRestores=PluginReplacementState.restores;
            PluginReplacementState.failNextStartSign=true;
            c.installPluginFromBackup(incomingPath.toFile(),target,PluginVersionRequirements.fingerprint(incomingPath.toFile()),false,"must not apply",
                    (ok,error,p)->expect(!ok&&error.contains("recovery required"),"failed phase signing not reported: "+error));
            expect(c.recoveryBlocked&&c.commits.size()==priorCommits&&PluginReplacementState.restores==previousRestores&&c.settings.get(target).equals(previousSettings)
                    &&(initial?!Files.exists(directory.resolve(target+".py")):Files.readString(restored).equals(priorBackupBytes)),"mutation authorized before STARTED fsync");
            PluginReplacementJournal.recoverAll(PluginReplacementState.root(c),directory.toFile(),PluginReplacementState.DISK,state->PluginReplacementState.restore(c,state));
            expect(PluginReplacementState.restores==previousRestores&&!new File(PluginReplacementState.root(c),"active-"+target).exists(),"failed phase signature authorized cold restore");
            c.recoveryBlocked=false;
        }
        // Actual reviewed-install controller route on a volume denying hard links.
        // Synthetic archive metadata, no third-party plugin code executed.
        PluginReplacementState.refuseHardLinks=true;
        Path archive=Path.of(args[0],"synthetic.elyx"), installedArchive=directory.resolve("movearchive.elyx");
        Files.writeString(archive,"movearchive|>=13.1.1||fixture candidate");
        String moveHash=PluginVersionRequirements.fingerprint(archive.toFile());
        int beforeMove=c.loads;
        c.failLoadId="movearchive";
        c.installReviewedPlugin(archive.toFile(),true,"movearchive",moveHash,null,()->{},
                (ok,error,p)->expect(!ok&&"injected trial load failure".equals(error),"hardlink-free trial failure changed: "+error));
        expect(!Files.exists(installedArchive)&&c.getPlugin("movearchive")==null&&!c.recoveryBlocked,
                "move-only failed trial left installed source or blocked recovery");
        c.failLoadId=null;
        c.installReviewedPlugin(archive.toFile(),false,"movearchive",moveHash,null,()->{},
                (ok,error,p)->expect(ok,"hardlink-free archive install retry failed: "+error));
        expect(Files.readString(installedArchive).equals("movearchive|>=13.1.1||fixture candidate")
                &&!c.getPlugin("movearchive").loaded&&!c.getPlugin("movearchive").enabled
                &&c.loads==beforeMove&&!new File(PluginReplacementState.root(c),"active-movearchive").exists(),
                "move-only disabled install retry executed source or left journal");
        PluginReplacementState.refuseHardLinks=false;
    }
}
"""
        source = versions_for_fixture(source.replace("// STATE_METHODS", state_methods).replace("// POLICY", policy).replace("// CONTROLLER", methods).replace("// BACKUP BLOCK", backup_block))
        with tempfile.TemporaryDirectory() as directory:
            file = Path(directory) / "PluginsController.java"
            file.write_text(source, encoding="utf-8")
            journal = Path(directory) / "PluginReplacementJournal.java"
            journal.write_text((PLUGINS / "PluginReplacementJournal.java").read_text(encoding="utf-8").replace("package app.exteraless.plugins;\n", ""), encoding="utf-8")
            subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", str(file),str(journal)], check=True)
            subprocess.run(["java", "-cp", directory, "PluginsController", directory], check=True)
