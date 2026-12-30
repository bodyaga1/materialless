package app.exteraless.plugins;

import android.content.Context;
import android.content.SharedPreferences;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import org.telegram.messenger.FileLog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Android adapter for the durable source replacement journal; only per-ID state is captured. */
final class PluginReplacementState {
    // Deliberately outside engineKeys(): rollback must not undo the watchdog's
    // explicit user force-disable, including a process killed during a trial.
    private static final String FORCE_DISABLED_PREFIX = "plugin_replacement_force_disabled_";
    // Only the engine preference restore/verification and OFF marker edits.
    // Never hold this across Python execution, archive or filesystem work.
    private static final Object ENABLED_RESTORE_MONITOR = new Object();

    static void recordForcedDisable(SharedPreferences prefs, String id) throws IOException {
        requireHost();
        synchronized (ENABLED_RESTORE_MONITOR) {
            if (id == null || !prefs.edit().putBoolean(FORCE_DISABLED_PREFIX + id, true)
                    .putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, false).commit()) {
                throw new IOException("failed to durably disable plugin");
            }
        }
    }

    static boolean isForcedDisabled(SharedPreferences prefs, String id) {
        return prefs.getBoolean(FORCE_DISABLED_PREFIX + id, false);
    }

    static void finishForcedDisable(SharedPreferences prefs, String id) throws IOException {
        requireHost();
        synchronized (ENABLED_RESTORE_MONITOR) {
            if (!prefs.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, false)
                    .remove(FORCE_DISABLED_PREFIX + id).commit()) {
                // SharedPreferences can publish a failed commit in memory. Keep
                // the fence closed and allow startup/explicit retry to settle it.
                recordForcedDisable(prefs, id);
                throw new IOException("failed to finalize forced plugin disable");
            }
        }
    }

    static boolean hasForcedDisableMarkers(SharedPreferences prefs) {
        return prefs.getAll().keySet().stream().anyMatch(key -> key.startsWith(FORCE_DISABLED_PREFIX));
    }

    static void finishForcedDisableRecovery(SharedPreferences prefs) throws IOException {
        requireHost();
        SharedPreferences.Editor editor = prefs.edit();
        boolean changed = false;
        for (String key : prefs.getAll().keySet()) {
            if (!key.startsWith(FORCE_DISABLED_PREFIX)) continue;
            editor.putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + key.substring(FORCE_DISABLED_PREFIX.length()), false)
                    .remove(key);
            changed = true;
        }
        if (changed && !editor.commit()) throw new IOException("failed to finalize forced plugin disable");
    }

    private static void requireHost() throws IOException {
        if (PluginSinkGate.refuseFromPlugin("pluginReplacementJournal", false)) throw new IOException("not allowed");
    }

    private static Set<String> engineKeys(String id) {
        return Set.of(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id,
                PluginsConstants.KEY_PLUGIN_NEW_PREFIX + id, "plugin_pinned_" + id, "plugin_scan_" + id);
    }

    private static Set<String> grantKeys(String id) {
        return Set.of(PluginsConstants.KEY_PLUGIN_PERMS_PREFIX + id,
                PluginsConstants.KEY_PLUGIN_LEVEL_PREFIX + id, PluginsConstants.KEY_PLUGIN_APP_APPROVAL_PREFIX + id,
                PluginsConstants.KEY_PLUGIN_ELYX_GENERATION_PREFIX + id);
    }

    private static SharedPreferences settings(Context context, String id) {
        return context.getSharedPreferences(PluginsConstants.SETTINGS_PREFS_PREFIX + id, Context.MODE_PRIVATE);
    }

    private static SharedPreferences metadata(Context context) {
        return context.getSharedPreferences(PluginsConstants.PREFS_NAME + "_metadata", Context.MODE_PRIVATE);
    }

    private static SharedPreferences engine(Context context) {
        return context.getSharedPreferences(PluginsConstants.PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static SharedPreferences grants() throws IOException {
        SharedPreferences store = PluginGrantStore.get();
        if (!(store instanceof SignedGrantPreferences)) throw new IOException("signed plugin grant store unavailable");
        return store;
    }

    private static JSONObject snapshot(SharedPreferences prefs, Set<String> only) throws Exception {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (only != null && !only.contains(key)) continue;
            Object v = entry.getValue();
            JSONObject item = new JSONObject();
            if (v instanceof String) item.put("t", "s").put("v", v);
            else if (v instanceof Integer) item.put("t", "i").put("v", v);
            else if (v instanceof Long) item.put("t", "l").put("v", v.toString());
            else if (v instanceof Float) item.put("t", "f").put("v", v.toString());
            else if (v instanceof Boolean) item.put("t", "b").put("v", v);
            else if (v instanceof Set<?>) item.put("t", "ss").put("v", new JSONArray((Set<?>) v));
            else throw new IOException("unsupported plugin preference type");
            out.put(key, item);
        }
        return out;
    }

    private static void restore(SharedPreferences prefs, JSONObject old, Set<String> only) throws Exception {
        SharedPreferences.Editor editor = prefs.edit();
        if (only == null) editor.clear();
        else for (String key : only) editor.remove(key);
        Map<String, Object> expected = new LinkedHashMap<>();
        Iterator<String> keys = old.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (only != null && !only.contains(key)) throw new IOException("replacement snapshot escaped the plugin's keys");
            JSONObject item = old.getJSONObject(key);
            switch (item.getString("t")) {
                case "s": {
                    String value = item.getString("v"); editor.putString(key, value); expected.put(key, value); break;
                }
                case "i": {
                    int value = item.getInt("v"); editor.putInt(key, value); expected.put(key, value); break;
                }
                case "l": {
                    long value = Long.parseLong(item.getString("v")); editor.putLong(key, value); expected.put(key, value); break;
                }
                case "f": {
                    float value = Float.parseFloat(item.getString("v")); editor.putFloat(key, value); expected.put(key, value); break;
                }
                case "b": {
                    boolean value = item.getBoolean("v"); editor.putBoolean(key, value); expected.put(key, value); break;
                }
                case "ss": {
                    JSONArray array = item.getJSONArray("v");
                    Set<String> values = new HashSet<>();
                    for (int i = 0; i < array.length(); i++) values.add(array.getString(i));
                    editor.putStringSet(key, values); expected.put(key, values); break;
                }
                default: throw new IOException("unknown replacement preference type");
            }
        }
        if (!editor.commit()) throw new IOException("failed to durably restore plugin preferences");
        Map<String, ?> actual = prefs.getAll();
        if (only == null ? !expected.equals(actual) : !expected.entrySet().stream().allMatch(e -> e.getValue().equals(actual.get(e.getKey())))) {
            throw new IOException("plugin preference restoration could not be verified");
        }
        if (only != null) for (String key : only) {
            if (!expected.containsKey(key) && actual.containsKey(key)) throw new IOException("obsolete plugin preference still present");
        }
    }

    static String snapshot(Context context, String id, File plugins, Collection<String> names,
                           String pipRefs, boolean preservePip) throws Exception {
        requireHost();
        // Do not silently shunt an invalid previous generation into an absent
        // pointer in the authenticated rollback snapshot. Recovery must retain
        // genuine prior authority or refuse the replacement before mutation.
        PluginGrantStore.getElyxGeneration(id);
        if (preservePip ? pipRefs != null : pipRefs == null) throw new IOException("invalid plugin dependency snapshot mode");
        Set<String> paths = new HashSet<>();
        for (String name : names) paths.add(new File(plugins, name).getAbsolutePath());
        JSONObject state = new JSONObject().put("engine", snapshot(engine(context), engineKeys(id)))
                .put("grants", snapshot(grants(), grantKeys(id)))
                .put("settings", snapshot(settings(context, id), null))
                .put("metadata", snapshot(metadata(context), paths))
                .put("paths", new JSONArray(paths));
        if (preservePip) state.put("pipUnchanged", true);
        else state.put("pipRefs", new JSONObject(pipRefs));
        return state.toString();
    }

    static void restore(Context context, PluginReplacementJournal.AuthenticatedState authenticated) throws Exception {
        requireHost();
        if (authenticated == null || !PluginGrantStore.replacementAuthorized(authenticated.id, authenticated.nonce)) {
            throw new IOException("replacement restore is not authorized");
        }
        String id = authenticated.id;
        JSONObject snapshot = new JSONObject(authenticated.state);
        // Old journal formats lacked explicit prior refs; preserve them rather
        // than guess which dependencies predated the failed trial.
        if (snapshot.has("pipUnchanged")) {
            // Explicit authenticated no-pip trial: unknown prior refs were
            // never read/changed, and cannot be reconstructed on recovery.
            if (!Boolean.TRUE.equals(snapshot.get("pipUnchanged")) || snapshot.has("pipRefs")) {
                throw new IOException("invalid no-pip replacement state");
            }
        } else if (snapshot.has("pipRefs")) {
            JSONObject prior = snapshot.getJSONObject("pipRefs");
            PythonPluginsEngine python = PythonPluginsEngine.getInstance();
            if (python.isStarted()) {
                if (!python.restorePipReferences(id, prior.toString())) throw new IOException("cannot restore plugin dependency references");
            } else {
                // Startup recovery is before the interpreter or sys.path exists.
                PluginPipState.reconcileDisk(new File(context.getFilesDir(), "plugins"), id, prior, DISK::syncDirectory);
            }
        }
        // Source and its signed approval/grants must agree before it can load again.
        restore(grants(), snapshot.getJSONObject("grants"), grantKeys(id));
        PluginPermissions.invalidateCache();
        restore(settings(context, id), snapshot.getJSONObject("settings"), null);
        Set<String> paths = new HashSet<>();
        JSONArray oldPaths = snapshot.getJSONArray("paths");
        for (int i = 0; i < oldPaths.length(); i++) paths.add(oldPaths.getString(i));
        // The metadata snapshot is retained in the authenticated backup for diagnostics,
        // but caches are derived from source and may have the old mtime. Recompute them.
        restore(metadata(context), new JSONObject(), paths);
        restoreEnginePreferences(engine(context), snapshot.getJSONObject("engine"), id);
        // The public Elyx alias was needed during the trial, but a failed
        // replacement must not leave it pointing at the rejected generation
        // when the old plugin stays disabled. Also runs during crash recovery.
        restoreElyxReference(new File(context.getFilesDir(), "plugins"), id, paths,
                PluginGrantStore.getElyxGeneration(id));
    }

    private static void restoreEnginePreferences(SharedPreferences prefs, JSONObject old, String id) throws Exception {
        synchronized (ENABLED_RESTORE_MONITOR) {
            // The verification inside restore() must not mistake a concurrent
            // explicit OFF for lost/corrupt snapshot data. Restore then honor
            // the marker under the same narrow monitor as marker publication.
            restore(prefs, old, engineKeys(id));
            preserveForcedDisable(prefs, id);
        }
    }

    private static void preserveForcedDisable(SharedPreferences prefs, String id) throws IOException {
        if (isForcedDisabled(prefs, id)
                && !prefs.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, false).commit()) {
            throw new IOException("failed to preserve forced plugin disable");
        }
    }

    private static void removeReferenceTree(java.nio.file.Path path) throws IOException {
        if (!java.nio.file.Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
        if (java.nio.file.Files.isDirectory(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            try (java.nio.file.DirectoryStream<java.nio.file.Path> children = java.nio.file.Files.newDirectoryStream(path)) {
                for (java.nio.file.Path child : children) removeReferenceTree(child);
            }
        }
        java.nio.file.Files.delete(path); // a symlink is removed, never traversed
    }

    private static File verifiedElyxReferenceTarget(File plugins, String id, String digest, String generation) throws IOException {
        if (digest == null || generation == null || !digest.matches("[0-9a-f]{64}")
                || !(generation.equals(digest.substring(0, 16)) || generation.matches(digest + "-[0-9a-f]{32}"))) return null;
        File base = new File(new File(plugins, ".elyx_extracted"), id);
        File target = new File(base, generation);
        File marker = new File(target, ".elyx_complete");
        if (!base.getCanonicalFile().equals(base.getAbsoluteFile()) || !target.isDirectory()
                || !target.getCanonicalFile().equals(target.getAbsoluteFile()) || !marker.isFile()
                || !marker.getCanonicalFile().equals(marker.getAbsoluteFile()) || marker.length() != 64) return null;
        byte[] bytes = java.nio.file.Files.readAllBytes(marker.toPath());
        return digest.equals(new String(bytes, java.nio.charset.StandardCharsets.US_ASCII)) ? target : null;
    }

    static void restoreElyxReference(File plugins, String id, Set<String> paths, String pointer) throws IOException {
        requireHost();
        if (id == null || !id.matches("[A-Za-z][A-Za-z0-9_-]{1,31}")) throw new IOException("invalid Elyx reference id");
        plugins = plugins.getCanonicalFile();
        File referenceRoot = new File(plugins, "ElyxPlugins");
        if (!referenceRoot.getCanonicalFile().equals(referenceRoot.getAbsoluteFile())) {
            throw new IOException("invalid Elyx reference directory");
        }
        File alias = new File(referenceRoot, id);
        String digest = null, generation = null;
        if (pointer != null && pointer.indexOf(':') > 0) {
            int colon = pointer.indexOf(':');
            digest = pointer.substring(0, colon);
            generation = pointer.substring(colon + 1);
        }
        String onlyLegacyDigest = null;
        int structured = 0;
        boolean matching = false;
        for (String path : paths) {
            File source = new File(path);
            if (!source.isFile() || !source.getCanonicalFile().getParentFile().equals(plugins)
                    || !(source.getName().endsWith(PluginsConstants.PLUGIN_EXT_ELYX)
                         || source.getName().endsWith(PluginsConstants.PLUGIN_EXT_EAF))) continue;
            String hash = PluginVersionRequirements.fingerprint(source);
            structured++;
            onlyLegacyDigest = hash;
            if (hash.equals(digest)) matching = true;
        }
        File target = matching ? verifiedElyxReferenceTarget(plugins, id, digest, generation) : null;
        if (target == null && pointer == null && structured == 1) {
            // Legacy pre-generation archive: only use its exact digest marker.
            target = verifiedElyxReferenceTarget(plugins, id, onlyLegacyDigest, onlyLegacyDigest.substring(0, 16));
        }
        if (target == null) {
            // No valid prior committed generation, or prior plugin was plain.
            // Never retain an alias to the failed candidate.
            removeReferenceTree(alias.toPath());
            if (referenceRoot.isDirectory()) DISK.syncDirectory(referenceRoot);
            return;
        }
        if (!referenceRoot.isDirectory() && !referenceRoot.mkdirs()) throw new IOException("cannot create Elyx reference directory");
        if (!referenceRoot.getCanonicalFile().equals(referenceRoot.getAbsoluteFile())) throw new IOException("invalid Elyx reference directory");
        if (java.nio.file.Files.isSymbolicLink(alias.toPath()) && alias.getCanonicalFile().equals(target)) return;
        java.nio.file.Path temp = java.nio.file.Files.createTempFile(referenceRoot.toPath(), ".restore-", ".link");
        java.nio.file.Files.delete(temp);
        try {
            java.nio.file.Files.createSymbolicLink(temp, target.toPath());
            if (java.nio.file.Files.isDirectory(alias.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) removeReferenceTree(alias.toPath());
            try {
                java.nio.file.Files.move(temp, alias.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                java.nio.file.Files.move(temp, alias.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            DISK.syncDirectory(referenceRoot);
        } finally {
            java.nio.file.Files.deleteIfExists(temp);
        }
    }

    private static boolean validArtifactId(String id) {
        return id != null && id.matches("[A-Za-z][A-Za-z0-9_-]{1,31}");
    }

    private static boolean hasActiveArtifactJournal(File journalRoot, String id) throws IOException {
        if (!validArtifactId(id)) throw new IOException("invalid Elyx cleanup identity");
        File parent = journalRoot.getParentFile();
        if (parent == null || !journalRoot.getCanonicalFile().equals(new File(parent.getCanonicalFile(), journalRoot.getName()))) {
            throw new IOException("invalid replacement journal root");
        }
        return java.nio.file.Files.exists(new File(journalRoot, "active-" + id).toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                || java.nio.file.Files.exists(new File(journalRoot, "prepare-" + id).toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS);
    }

    /** Best effort, only after authenticated journal finalization or after all
     * startup journals recovered. Cleanup failure never rolls back a commit. */
    static void cleanupElyxArtifacts(Context context, String id, Set<String> paths) {
        cleanupElyxArtifacts(context, id, paths, false);
    }

    private static void cleanupElyxArtifacts(Context context, String id, Set<String> paths, boolean startup) {
        try {
            requireHost();
            if (hasActiveArtifactJournal(root(context), id)) return;
            String pointer = PluginGrantStore.getElyxGeneration(id); // strict signed or genuine absence
            cleanupElyxGenerations(new File(context.getFilesDir(), "plugins"), id, paths, pointer, startup);
        } catch (Throwable t) {
            FileLog.e("Plugin replacement: Elyx artifact cleanup deferred for " + id, t);
        }
    }

    /** Called on the file executor before opening the interpreter recovery gate. */
    static void reapElyxArtifactsAtStartup(Context context) {
        try {
            requireHost();
            File plugins = new File(context.getFilesDir(), "plugins").getCanonicalFile();
            Set<String> ids = new HashSet<>();
            for (String parent : new String[]{".elyx_extracted", "elyx_local_libs", "ElyxPlugins"}) {
                File base = new File(plugins, parent);
                if (!base.getCanonicalFile().equals(base.getAbsoluteFile())) continue;
                String[] children = base.list();
                if (children != null) for (String id : children) if (validArtifactId(id)) ids.add(id);
            }
            for (String id : ids) {
                Set<String> paths = new HashSet<>();
                paths.add(new File(plugins, id + PluginsConstants.PLUGIN_EXT_ELYX).getAbsolutePath());
                paths.add(new File(plugins, id + PluginsConstants.PLUGIN_EXT_EAF).getAbsolutePath());
                cleanupElyxArtifacts(context, id, paths, true);
            }
        } catch (Throwable t) {
            FileLog.e("Plugin replacement: Elyx startup artifact cleanup deferred", t);
        }
    }

    static void cleanupElyxGenerations(File plugins, String id, Set<String> paths, String pointer,
                                      boolean startup) throws IOException {
        requireHost();
        if (!validArtifactId(id)) throw new IOException("invalid Elyx cleanup identity");
        plugins = plugins.getCanonicalFile();
        File extracts = new File(new File(plugins, ".elyx_extracted"), id);
        File wheels = new File(new File(plugins, "elyx_local_libs"), id);
        if (!extracts.getCanonicalFile().equals(extracts.getAbsoluteFile())
                || !wheels.getCanonicalFile().equals(wheels.getAbsoluteFile())) {
            throw new IOException("invalid Elyx artifact cleanup path");
        }
        Set<String> keep = new HashSet<>();
        String pointerDigest = null;
        File pointerTarget = null;
        if (pointer != null) {
            int colon = pointer.indexOf(':');
            if (colon <= 0) throw new IOException("invalid committed Elyx generation");
            String digest = pointer.substring(0, colon), generation = pointer.substring(colon + 1);
            pointerDigest = digest;
            pointerTarget = verifiedElyxReferenceTarget(plugins, id, digest, generation);
            if (pointerTarget == null) {
                // Missing/corrupt target is NOT authority to remove other data.
                throw new IOException("committed Elyx generation unavailable; cleanup deferred");
            }
            keep.add(generation);
        }
        boolean knownStructured = false;
        for (String path : paths) {
            File source = new File(path);
            if (!source.isFile() || !source.getCanonicalFile().getParentFile().equals(plugins)
                    || !(source.getName().endsWith(PluginsConstants.PLUGIN_EXT_ELYX)
                         || source.getName().endsWith(PluginsConstants.PLUGIN_EXT_EAF))) continue;
            knownStructured = true;
            if (pointer == null || !startup) {
                String digest = PluginVersionRequirements.fingerprint(source);
                String legacy = digest.substring(0, 16);
                // A successfully committed generation is authoritative for its
                // digest. Preserve an exact legacy tree for a different current
                // structured source (e.g. a disabled archive update), too.
                if (!digest.equals(pointerDigest) && verifiedElyxReferenceTarget(plugins, id, digest, legacy) != null) keep.add(legacy);
            }
        }
        if (startup) {
            // Before metadata scan we cannot prove that a legacy extraction
            // belongs to an obsolete source. A signed pointer to archive A
            // may coexist with a *current disabled* archive B and B's older
            // live-synced digest tree; a noncanonical filename is also possible.
            // Preserve all legacy-shaped extraction/wheel directories until a
            // successful actual load or authenticated mutation can decide.
            // Only unreferenced trial/UUID generations are startup GC targets.
            for (File root : new File[]{extracts, wheels}) {
                String[] legacy = root.list();
                if (legacy != null) for (String name : legacy) if (name.matches("[0-9a-f]{16}")) keep.add(name);
            }
        }
        File alias = new File(new File(plugins, "ElyxPlugins"), id);
        if (!alias.getParentFile().getCanonicalFile().equals(alias.getParentFile().getAbsoluteFile())) {
            throw new IOException("invalid Elyx reference cleanup path");
        }
        boolean referenceMatchesPointer = pointerTarget != null && java.nio.file.Files.isSymbolicLink(alias.toPath())
                && alias.getCanonicalFile().equals(pointerTarget);
        if (!startup || knownStructured && (pointer == null || !referenceMatchesPointer)) {
            // After a finalized mutation the complete affected source set is
            // known; remove/repoint stale reference before deleting targets.
            // Startup also repairs a missing/stale alias when source is known,
            // but avoids rehashing a large archive whose signed alias agrees.
            restoreElyxReference(plugins, id, paths, pointer);
        } else if (java.nio.file.Files.isSymbolicLink(alias.toPath())) {
            File target = alias.getCanonicalFile();
            if (target.getParentFile().equals(extracts) && !keep.contains(target.getName())) {
                // Do not retain an alias to an uncommitted failed trial. The
                // actual engine load restores a missing alias from its pointer.
                removeReferenceTree(alias.toPath());
            }
        }
        for (File root : new File[]{extracts, wheels}) {
            File[] entries = root.listFiles();
            if (entries == null) continue;
            for (File entry : entries) {
                String name = entry.getName();
                if (keep.contains(name)) continue;
                // Leave unknown legacy/cache names alone. Only engine-shaped
                // generation and abandoned extraction temp directories qualify.
                if (name.matches("[0-9a-f]{16}|[0-9a-f]{64}-[0-9a-f]{32}")
                        || name.matches("\\.trial-[A-Za-z0-9_-]+")) {
                    removeReferenceTree(entry.toPath());
                }
            }
            DISK.syncDirectory(root);
        }
    }

    static void commit(Context context, String id) throws IOException {
        requireHost();
        // A synchronous commit waits for previous apply() writes on that preferences file.
        if (!grants().edit().commit() || !settings(context, id).edit().commit()
                || !metadata(context).edit().commit() || !engine(context).edit().commit()) {
            throw new IOException("failed to save replacement plugin state");
        }
        if (engine(context).getBoolean(FORCE_DISABLED_PREFIX + id, false)) {
            throw new IOException("plugin was disabled by the user during replacement");
        }
    }

    static File root(Context context) { return new File(context.getNoBackupFilesDir(), ".plugin-replacements"); }

    // Transient parser/review copies use the same sealed host-only boundary as journals.
    // Recovery cleans abandoned copies before starting the interpreter.
    static File snapshotFile(Context context, String prefix, String extension) throws IOException {
        requireHost();
        File root = root(context);
        if (!root.getCanonicalFile().equals(new File(root.getParentFile().getCanonicalFile(), root.getName()))
                || (!root.mkdir() && !root.isDirectory())) throw new IOException("invalid plugin snapshot root");
        File snapshots = new File(root, "snapshots");
        if (!snapshots.getCanonicalFile().equals(new File(root.getCanonicalFile(), snapshots.getName()))
                || (!snapshots.mkdir() && !snapshots.isDirectory())) throw new IOException("invalid plugin snapshot directory");
        return File.createTempFile(prefix, extension, snapshots);
    }

    // JNI returns errno from the kernel's atomic RENAME_NOREPLACE operation.
    // Java Files.move without ATOMIC_MOVE may check then overwrite on Unix;
    // with ATOMIC_MOVE the existence semantics are implementation-dependent.
    private static native int renameNoReplace(String from, String to);
    private static final String MOVE_MARKER = "user.materialless.plugin-transaction";

    private static String ioFailure(String operation, int errno) {
        return operation + " (errno " + errno + ": " + Os.strerror(errno) + ")";
    }

    private static String moveIdentity(File file, byte[] marker) throws ErrnoException, IOException {
        android.system.StructStat stat = Os.lstat(file.getAbsolutePath());
        if (!OsConstants.S_ISREG(stat.st_mode)) throw new IOException("plugin move target is not a regular file");
        return stat.st_dev + ":" + stat.st_ino + ":" + new String(marker, java.nio.charset.StandardCharsets.UTF_8);
    }

    static final PluginReplacementJournal.Disk DISK = new PluginReplacementJournal.Disk() {
        @Override public String sign(byte[] data) throws IOException {
            requireHost();
            String signature = PluginGrantStore.signReplacementJournal(data);
            if (signature == null) throw new IOException("plugin grant signature key unavailable");
            return signature;
        }

        @Override public void arm(String id, String nonce) throws IOException { requireHost(); PluginGrantStore.armReplacement(id, nonce); }
        @Override public boolean authorized(String id, String nonce) throws IOException { requireHost(); return PluginGrantStore.replacementAuthorized(id, nonce); }
        @Override public void disarm(String id, String nonce) throws IOException { requireHost(); PluginGrantStore.disarmReplacement(id, nonce); }
        @Override public void clearOrphan(String id) throws IOException { requireHost(); PluginGrantStore.clearOrphanReplacement(id); }

        @Override public boolean linkInitial(File staged, File target) throws IOException {
            requireHost();
            // Android's link(2), available from API 21, atomically fails if the
            // destination exists. Both locations are in the private app volume.
            try {
                Os.link(staged.getAbsolutePath(), target.getAbsolutePath());
                return true;
            } catch (ErrnoException e) {
                if (e.errno == OsConstants.EEXIST) return false;
                String detail = ioFailure("cannot exclusively link plugin", e.errno);
                // Android's filesystem or security policy may prohibit links.
                // Other failures (e.g. ENOSPC, EIO) must not be hidden by retry.
                if (e.errno == OsConstants.EACCES || e.errno == OsConstants.EPERM
                        || e.errno == OsConstants.EXDEV || e.errno == OsConstants.EOPNOTSUPP
                        || e.errno == OsConstants.ENOSYS || e.errno == OsConstants.EMLINK) {
                    throw new PluginReplacementJournal.LinkUnavailableException(detail, e);
                }
                throw new IOException(detail, e);
            }
        }

        @Override public boolean moveInitial(File staged, File target) throws IOException {
            requireHost();
            // The public Bionic renameat2 contract starts at API 30. Older
            // app seccomp filters may SIGSYS on the raw kernel operation.
            if (android.os.Build.VERSION.SDK_INT < 30) throw new IOException("atomic exclusive plugin move requires Android 11 or later");
            final int errno;
            try {
                errno = renameNoReplace(staged.getAbsolutePath(), target.getAbsolutePath());
            } catch (LinkageError unavailable) {
                throw new IOException("atomic exclusive plugin move unavailable", unavailable);
            }
            if (errno == 0) return true;
            if (errno == OsConstants.EEXIST) return false;
            throw new IOException(ioFailure("cannot atomically publish plugin", errno));
        }

        @Override public String sealMoveFile(File file) throws IOException {
            requireHost();
            if (android.os.Build.VERSION.SDK_INT < 26) throw new IOException("durable plugin move identity unavailable on this Android version");
            byte[] marker = java.util.UUID.randomUUID().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            try {
                String identity = moveIdentity(file, marker);
                // XATTR_CREATE: never replace an existing marker. The signed
                // proof also includes device/inode to detect a same-byte copy.
                Os.setxattr(file.getAbsolutePath(), MOVE_MARKER, marker, 1);
                if (!identity.equals(moveIdentity(file, Os.getxattr(file.getAbsolutePath(), MOVE_MARKER)))) {
                    throw new IOException("plugin move marker could not be verified");
                }
                return identity;
            } catch (ErrnoException e) {
                throw new IOException(ioFailure("cannot seal plugin move identity", e.errno), e);
            }
        }

        @Override public boolean matchesMovedFile(File file, String identity) throws IOException {
            requireHost();
            if (android.os.Build.VERSION.SDK_INT < 26) throw new IOException("plugin move identity unavailable");
            try {
                return identity.equals(moveIdentity(file, Os.getxattr(file.getAbsolutePath(), MOVE_MARKER)));
            } catch (ErrnoException e) {
                if (e.errno == OsConstants.ENODATA) return false;
                throw new IOException(ioFailure("cannot verify plugin move identity", e.errno), e);
            }
        }

        @Override public boolean sameInitialFile(File a, File b) throws IOException {
            requireHost();
            try {
                android.system.StructStat first = Os.stat(a.getAbsolutePath());
                android.system.StructStat second = Os.stat(b.getAbsolutePath());
                return first.st_dev == second.st_dev && first.st_ino == second.st_ino;
            } catch (ErrnoException e) {
                throw new IOException("cannot verify initial plugin source identity", e);
            }
        }

        @Override public void syncDirectory(File directory) throws IOException {
            requireHost();
            FileDescriptor fd = null;
            try {
                if (!directory.isDirectory()) throw new IOException("replacement sync path is not a directory");
                fd = Os.open(directory.getAbsolutePath(), OsConstants.O_RDONLY, 0);
                Os.fsync(fd);
            } catch (ErrnoException e) {
                throw new IOException("cannot sync replacement directory", e);
            } finally {
                if (fd != null) try { Os.close(fd); } catch (ErrnoException ignored) { }
            }
        }
    };
}
