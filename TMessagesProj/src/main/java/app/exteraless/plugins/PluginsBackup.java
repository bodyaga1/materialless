package app.exteraless.plugins;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Set;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class PluginsBackup {

    public static final String EXTENSION = ".plugins.zip";
    private static final String MANIFEST = "manifest.json";
    private static final String FORMAT = "exteraless-plugins";
    private static final long MAX_ENTRY_SIZE = 32L * 1024 * 1024;
    private static final long MAX_MANIFEST_SIZE = 4L * 1024 * 1024;
    // Keep room for the app's normal writes during temporary restore copies.
    // No new fixed aggregate backup-size cap: the existing per-entry bound
    // remains, and available space limits the user-selected archive/expansion.
    private static final long RESTORE_FREE_SPACE_RESERVE = 64L * 1024 * 1024;
    private static final long RESTORE_SPACE_RECHECK = 1024L * 1024;
    private static final String[] EXTENSIONS = {".elyx", ".eaf", ".plugin", ".py"};

    public static final class Entry {
        public final String id;
        public final String name;
        final String file;
        final boolean enabled;
        final String settings;

        Entry(String id, String name, String file, boolean enabled, String settings) {
            this.id = id;
            this.name = name;
            this.file = file;
            this.enabled = enabled;
            this.settings = settings;
        }
    }

    public enum StopKind { NONE, SAFE_MODE, ENGINE_OFF, ENGINE_BUSY, RECOVERY, SOURCE_CONFLICT, OTHER }

    public static final class Failure {
        public final String id, reason;
        Failure(String id, String reason) {
            this.id = id;
            this.reason = reason;
        }
    }

    public static final class ImportResult {
        public final int imported, total;
        public final List<Failure> failures;
        public final StopKind stopKind;
        public final String stopReason;
        public final boolean preflightBlocked;

        ImportResult(int imported, int total, List<Failure> failures, StopKind stopKind,
                     String stopReason, boolean preflightBlocked) {
            this.imported = imported;
            this.total = total;
            this.failures = Collections.unmodifiableList(new ArrayList<>(failures));
            this.stopKind = stopKind;
            this.stopReason = stopReason;
            this.preflightBlocked = preflightBlocked;
        }
    }

    public interface ImportCallback {
        void onDone(ImportResult result);
    }

    static String blockReason(StopKind kind, String id) {
        String target = id == null ? "" : " (" + id + ")";
        switch (kind) {
            case SAFE_MODE: return "Safe Mode is active; a replacement requires a successful runtime trial" + target;
            case ENGINE_OFF: return "Plugin engine is off; a replacement requires a successful runtime trial" + target;
            case ENGINE_BUSY: return "Plugin engine is busy or unloading; a replacement requires a successful runtime trial" + target;
            case RECOVERY: return "Plugin recovery must finish before restoring the backup";
            case SOURCE_CONFLICT: return "Installed plugin source is not uniquely verified and registered; rescan the plugins or resolve the conflicting source before restoring" + target;
            default: return "Cannot verify whether a backup plugin is already installed; rescan or retry when the engine is available" + target;
        }
    }

    private PluginsBackup() {
    }

    public static File export() {
        PluginsController controller = PluginsController.getInstance();
        List<Plugin> plugins = new ArrayList<>();
        List<File> sources = new ArrayList<>();
        for (Plugin plugin : controller.getPluginsSnapshot()) {
            String path = controller.getPluginPath(plugin.id);
            File file = path == null ? null : new File(path);
            if (file != null && file.isFile() && extensionOf(file.getName()) != null) {
                plugins.add(plugin);
                sources.add(file);
            }
        }
        if (plugins.isEmpty()) {
            return null;
        }
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(new Date());
        File out = new File(AndroidUtilities.getCacheDir(), "exteraless-" + stamp + EXTENSION);
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out))) {
            JSONArray list = new JSONArray();
            for (int i = 0; i < plugins.size(); i++) {
                Plugin plugin = plugins.get(i);
                File file = sources.get(i);
                String entryName = "plugins/" + plugin.id + extensionOf(file.getName());
                zip.putNextEntry(new ZipEntry(entryName));
                try (InputStream in = new FileInputStream(file)) {
                    copy(in, zip, MAX_ENTRY_SIZE);
                }
                zip.closeEntry();
                JSONObject item = new JSONObject();
                item.put("id", plugin.id);
                item.put("name", plugin.getDisplayName());
                item.put("version", plugin.getVersion());
                item.put("file", entryName);
                item.put("enabled", plugin.enabled);
                item.put("settings", new JSONObject(controller.exportPluginSettings(plugin.id)));
                list.put(item);
            }
            JSONObject manifest = new JSONObject();
            manifest.put("format", FORMAT);
            manifest.put("version", 1);
            manifest.put("plugins", list);
            zip.putNextEntry(new ZipEntry(MANIFEST));
            zip.write(manifest.toString(2).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        } catch (Exception e) {
            FileLog.e("PluginsBackup: export failed", e);
            out.delete();
            return null;
        }
        return out;
    }

    /** Keep each queued installation's source and manifest options together. */
    private static final class PreparedEntry {
        final Entry entry;
        final File source;
        final String digest;

        PreparedEntry(Entry entry, File source, String digest) {
            this.entry = entry;
            this.source = source;
            this.digest = digest;
        }
    }

    private static final class PlannedEntry {
        final PreparedEntry prepared;
        final PluginsController.BackupSourceMetadata metadata;

        PlannedEntry(PreparedEntry prepared, PluginsController.BackupSourceMetadata metadata) {
            this.prepared = prepared;
            this.metadata = metadata;
        }

        String id() { return prepared.entry.id; }
        boolean enabled() { return prepared.entry.enabled; }
    }

    /** Deterministic dependency-first plan of verified enabled sources. Disabled
     * dependents need no runtime trial and can be restored without their deps. */
    private static List<PlannedEntry> buildPlan(PluginsController controller, List<PlannedEntry> verified,
                                                 Set<String> requested, Map<String, String> failures) {
        Map<String, PlannedEntry> byId = new TreeMap<>();
        Map<String, Set<String>> dependents = new HashMap<>();
        for (PlannedEntry item : verified) byId.put(item.id(), item);
        for (PlannedEntry item : byId.values()) {
            if (!item.enabled()) continue;
            for (Map.Entry<String, String> dependency : new TreeMap<>(item.metadata.requires).entrySet()) {
                String id = dependency.getKey(), min = dependency.getValue();
                String error = null;
                if (requested.contains(id)) {
                    // A prerequisite included in this backup must be restored
                    // as requested, not silently substituted with its old state.
                    dependents.computeIfAbsent(id, key -> new TreeSet<>()).add(item.id());
                    PlannedEntry required = byId.get(id);
                    if (required == null) error = "requires plugin " + id + " (backup entry unavailable)";
                    else if (!required.enabled()) error = "requires plugin " + id + " (disabled in backup)";
                    else if (min != null && !PluginsController.checkVersionConstraint(">=" + min, required.metadata.version)) {
                        error = "requires plugin " + id + " >= " + min + " (backup version " + required.metadata.version + ")";
                    }
                } else {
                    error = controller.checkBackupInstalledDependency(id, min);
                }
                if (error != null) failures.putIfAbsent(item.id(), error);
            }
        }
        // Propagate preflight failures through the verified backup graph before
        // sorting, so dependents of malformed/missing prerequisites are skipped.
        ArrayDeque<String> failed = new ArrayDeque<>(failures.keySet());
        Set<String> visitedFailures = new HashSet<>();
        while (!failed.isEmpty()) {
            String id = failed.removeFirst();
            if (!visitedFailures.add(id)) continue;
            for (String dependent : dependents.getOrDefault(id, Collections.emptySet())) {
                if (!failures.containsKey(dependent)) {
                    failures.put(dependent, "requires plugin " + id + " (restore unavailable)");
                    failed.addLast(dependent);
                }
            }
        }
        Map<String, Integer> indegree = new HashMap<>();
        for (String id : byId.keySet()) if (!failures.containsKey(id)) indegree.put(id, 0);
        for (Map.Entry<String, Set<String>> edge : dependents.entrySet()) {
            if (!indegree.containsKey(edge.getKey())) continue;
            for (String dependent : edge.getValue()) {
                if (indegree.containsKey(dependent)) indegree.put(dependent, indegree.get(dependent) + 1);
            }
        }
        PriorityQueue<String> available = new PriorityQueue<>();
        for (Map.Entry<String, Integer> count : indegree.entrySet()) if (count.getValue() == 0) available.add(count.getKey());
        List<PlannedEntry> ordered = new ArrayList<>();
        Set<String> emitted = new HashSet<>();
        while (!available.isEmpty()) {
            String id = available.remove();
            ordered.add(byId.get(id));
            emitted.add(id);
            for (String dependent : dependents.getOrDefault(id, Collections.emptySet())) {
                if (!indegree.containsKey(dependent)) continue;
                int count = indegree.get(dependent) - 1;
                indegree.put(dependent, count);
                if (count == 0) available.add(dependent);
            }
        }
        for (String id : byId.keySet()) {
            if (!failures.containsKey(id) && !emitted.contains(id)) {
                failures.put(id, "dependency cycle or blocked prerequisite");
            }
        }
        return ordered;
    }

    private static String failureReason(Throwable error, String fallback) {
        return error.getMessage() == null || error.getMessage().isEmpty() ? fallback : error.getMessage();
    }

    /**
     * Host-owned one-shot restore. A confirmation owns exact immutable entries
     * from one archive, not shared cache filenames or an arbitrary later archive.
     */
    public static final class RestoreSession {
        private final Context context;
        private final File archive;
        private final String archiveDigest, prefix;
        private final List<Entry> entries;
        private final Set<String> requested = new HashSet<>();
        private List<PreparedEntry> ready = Collections.emptyList();
        private List<PlannedEntry> plan = Collections.emptyList();
        private final Set<String> succeeded = new HashSet<>();
        private final Map<String, String> failures = new LinkedHashMap<>();
        private boolean claimed, submitted, preflightCompleted, closed, attempted;
        private int cursor;
        private PlannedEntry inFlight;
        private StopKind stopKind = StopKind.NONE;
        private String stopReason;

        private RestoreSession(Context context, File archive, String archiveDigest, String prefix, List<Entry> entries) {
            this.context = context;
            this.archive = archive;
            this.archiveDigest = archiveDigest;
            this.prefix = prefix;
            this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
            for (Entry entry : entries) requested.add(entry.id);
        }

        public List<Entry> getEntries() {
            return entries;
        }

        public boolean importAll(ImportCallback callback) {
            if (PluginSinkGate.refuseFromPlugin("restorePluginBackup", false)) return false;
            synchronized (this) {
                if (claimed || closed) return false;
                // Claim synchronously before the confirmation dialog dismisses.
                claimed = true;
            }
            try {
                if (Utilities.globalQueue.postRunnable(() -> submitAll(callback))) return true;
            } catch (Exception e) {
                FileLog.e("PluginsBackup: cannot queue restore batch", e);
            }
            stop(StopKind.OTHER, "cannot queue backup restore", callback);
            return true;
        }

        private void submitAll(ImportCallback callback) {
            if (PluginSinkGate.refuseFromPlugin("submitPluginBackup", false)) return;
            synchronized (this) {
                if (!claimed || submitted || closed) return;
                submitted = true;
            }
            PluginsController controller = PluginsController.getInstance();
            if (controller.isReplacementRecoveryUnavailable()) {
                stop(StopKind.RECOVERY, blockReason(StopKind.RECOVERY, null), callback);
                return;
            }
            // Only confirmed sessions expand sources; static metadata is read
            // from those exact sealed bytes, never trusted manifest metadata.
            try {
                List<PreparedEntry> extracted = extractSources(context, archive, archiveDigest, prefix, entries, failures);
                ready = Collections.unmodifiableList(extracted);
            } catch (Exception e) {
                StopKind kind = controller.isReplacementRecoveryUnavailable() ? StopKind.RECOVERY : StopKind.OTHER;
                stop(kind, failureReason(e, "cannot prepare backup sources"), callback);
                return;
            }
            List<PluginsController.BackupSourceRequest> requests = new ArrayList<>();
            for (PreparedEntry item : ready) {
                requests.add(new PluginsController.BackupSourceRequest(item.source, item.entry.id, item.digest));
            }
            try {
                controller.inspectBackupSources(requests, inspected -> {
                    try {
                        finishPreflight(controller, inspected, callback);
                    } catch (Exception e) {
                        FileLog.e("PluginsBackup: cannot complete backup preflight", e);
                        stop(StopKind.OTHER, failureReason(e, "cannot complete backup preflight"), callback);
                    }
                });
            } catch (Exception e) {
                stop(StopKind.OTHER, failureReason(e, "cannot queue backup preflight"), callback);
            }
        }

        private void finishPreflight(PluginsController controller,
                                     List<PluginsController.BackupSourceInspection> inspected,
                                     ImportCallback callback) {
            synchronized (this) {
                if (!claimed || closed || preflightCompleted) return;
                preflightCompleted = true;
            }
            if (controller.isReplacementRecoveryUnavailable()) {
                stop(StopKind.RECOVERY, blockReason(StopKind.RECOVERY, null), callback);
                return;
            }
            if (inspected == null || inspected.size() != ready.size()) {
                stop(StopKind.OTHER, "incomplete backup metadata preflight", callback);
                return;
            }
            List<PlannedEntry> verified = new ArrayList<>();
            for (int i = 0; i < ready.size(); i++) {
                PreparedEntry item = ready.get(i);
                PluginsController.BackupSourceInspection result = inspected.get(i);
                if (result.metadata != null) verified.add(new PlannedEntry(item, result.metadata));
                else failures.put(item.entry.id, result.error == null ? "cannot verify backup source" : result.error);
            }
            List<String> targetIds = new ArrayList<>();
            for (PlannedEntry item : verified) targetIds.add(item.id());
            PluginsController.BackupIdentityProof proof = controller.inspectOfflineBackupIdentities(targetIds);
            // Before the first queue, hold the WHOLE requested restore when
            // one verified source conflicts or an enabled replacement cannot be tried.
            for (PlannedEntry item : verified) {
                StopKind block = controller.backupTrialBlock(item.id(), item.enabled(), proof);
                if (block != StopKind.NONE) {
                    stop(block, blockReason(block, item.id()), callback);
                    return;
                }
            }
            try {
                plan = Collections.unmodifiableList(buildPlan(controller, verified, requested, failures));
            } catch (Exception e) {
                FileLog.e("PluginsBackup: cannot plan restore", e);
                stop(StopKind.OTHER, failureReason(e, "cannot plan backup restore"), callback);
                return;
            }
            if (controller.isReplacementRecoveryUnavailable()) {
                stop(StopKind.RECOVERY, blockReason(StopKind.RECOVERY, null), callback);
                return;
            }
            submitNext(callback, proof);
        }

        private void submitNext(ImportCallback callback, PluginsController.BackupIdentityProof proof) {
            if (PluginSinkGate.refuseFromPlugin("submitPluginBackup", false)) return;
            PluginsController controller = PluginsController.getInstance();
            synchronized (this) {
                if (!claimed || closed || inFlight != null) return;
            }
            while (cursor < plan.size()) {
                if (controller.isReplacementRecoveryUnavailable()) {
                    stop(StopKind.RECOVERY, blockReason(StopKind.RECOVERY, null), callback);
                    return;
                }
                // A mode change after preflight cannot silently restore other
                // remaining sources first and only then fail an enabled replacement.
                for (int i = cursor; i < plan.size(); i++) {
                    PlannedEntry remaining = plan.get(i);
                    StopKind block = controller.backupTrialBlock(remaining.id(), remaining.enabled(), proof);
                    if (block != StopKind.NONE) {
                        stop(block, blockReason(block, remaining.id()), callback);
                        return;
                    }
                }
                PlannedEntry item = plan.get(cursor++);
                String missing = null;
                if (item.enabled()) for (String dependency : new TreeSet<>(item.metadata.requires.keySet())) {
                    if (requested.contains(dependency) && !succeeded.contains(dependency)) {
                        missing = "requires plugin " + dependency + " (restore failed)";
                        break;
                    }
                }
                if (missing != null) {
                    failures.put(item.id(), missing);
                    continue;
                }
                synchronized (this) {
                    attempted = true;
                    inFlight = item;
                }
                try {
                    // Wait for this actual transaction's completion before
                    // attempting any dependent; the controller rechecks the
                    // exact digest, app/SDK, mode and dependency at load.
                    controller.installPluginFromBackup(item.prepared.source, item.id(), item.prepared.digest,
                            item.enabled(), item.prepared.entry.settings,
                            (ok, error, plugin) -> complete(item, ok, error, callback));
                    return;
                } catch (Exception e) {
                    FileLog.e("PluginsBackup: cannot queue restore", e);
                    synchronized (this) {
                        // A synchronous result may already have scheduled the
                        // continuation. Never count that entry twice.
                        if (inFlight != item) return;
                        inFlight = null;
                        failures.put(item.id(), failureReason(e, "cannot queue plugin restore"));
                    }
                }
            }
            finish(callback);
        }

        private void complete(PlannedEntry item, boolean ok, String error, ImportCallback callback) {
            if (PluginSinkGate.refuseFromPlugin("completePluginBackup", false)) return;
            synchronized (this) {
                if (closed || inFlight != item) return;
                inFlight = null;
                if (ok) succeeded.add(item.id());
                else failures.put(item.id(), error == null ? "plugin restore failed" : error);
            }
            if (cursor >= plan.size() && ok) {
                finish(callback);
                return;
            }
            // An install result is delivered on UI; any new static
            // identity proof must run on the controller IO queue, not UI or
            // the shared globalQueue. The previous transaction has finished
            // before this queued continuation can acquire another trial.
            List<String> targetIds = new ArrayList<>();
            if (!ok) targetIds.add(item.id());
            for (int i = cursor; i < plan.size(); i++) {
                targetIds.add(plan.get(i).id());
            }
            try {
                PluginsController controller = PluginsController.getInstance();
                controller.inspectOfflineBackupIdentitiesAsync(targetIds, proof -> {
                    if (!ok) {
                        StopKind block = controller.backupTrialBlock(item.id(), item.enabled(), proof);
                        if (block != StopKind.NONE) {
                            stop(block, blockReason(block, item.id()), callback);
                            return;
                        }
                    }
                    submitNext(callback, proof);
                });
                return;
            } catch (Exception e) {
                FileLog.e("PluginsBackup: cannot continue backup restore", e);
            }
            stop(StopKind.OTHER, "cannot continue backup restore", callback);
        }

        private void stop(StopKind kind, String reason, ImportCallback callback) {
            synchronized (this) {
                if (closed || inFlight != null) return;
                stopKind = kind;
                stopReason = reason;
                for (Entry entry : entries) {
                    if (!succeeded.contains(entry.id)) failures.putIfAbsent(entry.id, "not attempted: " + reason);
                }
            }
            finish(callback);
        }

        private void finish(ImportCallback callback) {
            if (PluginSinkGate.refuseFromPlugin("finishPluginBackup", false)) return;
            ImportResult result;
            synchronized (this) {
                if (closed || inFlight != null) return;
                closed = true;
                List<Failure> details = new ArrayList<>();
                for (Entry entry : entries) {
                    if (!succeeded.contains(entry.id)) details.add(new Failure(entry.id,
                            failures.getOrDefault(entry.id, "plugin restore failed")));
                }
                result = new ImportResult(succeeded.size(), entries.size(), details, stopKind,
                        stopReason, stopKind != StopKind.NONE && !attempted);
            }
            cleanup(archive, ready);
            if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.onDone(result));
        }

        /** Cancel/dismiss an unclaimed confirmation; never unlink queued sources. */
        public void discard() {
            if (PluginSinkGate.refuseFromPlugin("discardPluginBackup", false)) return;
            synchronized (this) {
                if (claimed || closed) return;
                closed = true;
            }
            cleanup(archive, ready);
        }
    }

    private static List<Entry> readEntries(ZipFile zip) throws Exception {
        // An exported backup has one manifest and one entry per plugin ID.
        // Do not let duplicate manifest or ZIP members express ambiguous bytes/settings.
        Set<String> names = new HashSet<>();
        for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements();) {
            if (!names.add(e.nextElement().getName())) throw new IOException("duplicate backup archive member");
        }
        ZipEntry manifestEntry = zip.getEntry(MANIFEST);
        if (manifestEntry == null) return null;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (InputStream in = zip.getInputStream(manifestEntry)) {
            copy(in, buffer, MAX_MANIFEST_SIZE);
        }
        JSONObject manifest = new JSONObject(buffer.toString("UTF-8"));
        if (!FORMAT.equals(manifest.optString("format"))) return null;
        JSONArray list = manifest.optJSONArray("plugins");
        if (list == null) return null;
        List<Entry> entries = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null || !(item.opt("id") instanceof String) || !(item.opt("file") instanceof String)) {
                throw new IOException("invalid backup manifest entry at index " + i);
            }
            String id = item.optString("id");
            String file = item.optString("file");
            String ext = extensionOf(file);
            if (id.isEmpty() || ext == null || !file.equals("plugins/" + id + ext)) {
                throw new IOException("invalid backup manifest plugin source at index " + i);
            }
            if (!ids.add(id)) throw new IOException("duplicate restored plugin id");
            // Do not silently drop a declared plugin and turn an incomplete
            // backup into an apparently successful smaller restore. In
            // particular a missing requested prerequisite must not become an
            // unrelated installed dependency. Require the exact file ZIP
            // member (getEntry may also find a directory with a trailing '/').
            ZipEntry source = zip.getEntry(file);
            if (!names.contains(file) || source == null || !file.equals(source.getName()) || source.isDirectory()) {
                throw new IOException("backup missing plugin source " + id);
            }
            JSONObject settings = item.optJSONObject("settings");
            entries.add(new Entry(id, item.optString("name", id), file, item.optBoolean("enabled", true),
                    settings == null ? null : settings.toString()));
        }
        return entries;
    }

    /**
     * Called on a host worker with the document picker's stream. Use unique
     * files inside the existing sealed snapshots boundary; startup recovery
     * scavenges abandoned files after process death. Never create them while
     * that recovery scan is pending.
     */
    public static RestoreSession prepareRestore(Context context, InputStream input) {
        if (context == null || input == null || PluginSinkGate.refuseFromPlugin("preparePluginBackup", false)
                || PluginsController.getInstance().isReplacementRecoveryUnavailable()) return null;
        File archive = null;
        boolean transferred = false;
        String prefix = ".plugin-backup-" + UUID.randomUUID() + "-";
        try {
            archive = PluginReplacementState.snapshotFile(context, prefix, ".zip");
            try (OutputStream out = new FileOutputStream(archive)) {
                copyRestore(input, out, Long.MAX_VALUE, archive);
            }
            requireRestoreAvailable();
            String archiveDigest = PluginVersionRequirements.fingerprint(archive);
            List<Entry> entries;
            try (ZipFile zip = new ZipFile(archive)) {
                entries = readEntries(zip);
                if (entries == null || entries.isEmpty()) return null;
            }
            if (!PluginVersionRequirements.matchesReview(archive, archiveDigest)) throw new IOException("backup changed during preparation");
            requireRestoreAvailable();
            RestoreSession session = new RestoreSession(context, archive, archiveDigest, prefix, entries);
            transferred = true;
            return session;
        } catch (Exception e) {
            FileLog.e("PluginsBackup: cannot prepare restore", e);
            return null;
        } finally {
            if (!transferred) deleteOwned(archive);
        }
    }

    private static List<PreparedEntry> extractSources(Context context, File archive, String archiveDigest,
                                                        String prefix, List<Entry> entries,
                                                        Map<String, String> failures) throws Exception {
        List<PreparedEntry> ready = new ArrayList<>();
        boolean transferred = false;
        try {
            requireRestoreAvailable();
            if (!PluginVersionRequirements.matchesReview(archive, archiveDigest)) throw new IOException("backup changed; review it again");
            // Keep a conservative volume budget across retained extracted files,
            // even if the filesystem reports delayed allocation or free space
            // increases between separate copies.
            long remainingSpace = restoreSpaceBudget(archive);
            try (ZipFile zip = new ZipFile(archive)) {
                for (Entry entry : entries) {
                    // Outside the entry-level catch: a recovery gate closure
                    // aborts this batch and discards all unsubmitted sources.
                    requireRestoreAvailable();
                    File target = null;
                    boolean kept = false;
                    try {
                        ZipEntry zipEntry = zip.getEntry(entry.file);
                        if (zipEntry == null || zipEntry.getSize() > MAX_ENTRY_SIZE) throw new IOException("invalid backup source size");
                        target = PluginReplacementState.snapshotFile(context, prefix, extensionOf(entry.file));
                        long copied;
                        try (InputStream in = zip.getInputStream(zipEntry); OutputStream out = new FileOutputStream(target)) {
                            copied = copyRestore(in, out, Math.min(MAX_ENTRY_SIZE, remainingSpace), target);
                        }
                        if (zipEntry.getSize() >= 0 && copied != zipEntry.getSize()) throw new IOException("backup source size changed");
                        ready.add(new PreparedEntry(entry, target, PluginVersionRequirements.fingerprint(target)));
                        remainingSpace -= copied;
                        kept = true;
                    } catch (Exception e) {
                        FileLog.e("PluginsBackup: cannot extract " + entry.file, e);
                        failures.put(entry.id, failureReason(e, "cannot extract backup source"));
                    } finally {
                        if (!kept) deleteOwned(target);
                    }
                }
            }
            // Do not queue any sources if the archive no longer matches the
            // immutable manifest/options that were actually confirmed.
            if (!PluginVersionRequirements.matchesReview(archive, archiveDigest)) throw new IOException("backup changed during extraction");
            requireRestoreAvailable();
            transferred = true;
            return ready;
        } finally {
            if (!transferred) cleanup(null, ready);
        }
    }

    private static void cleanup(File archive, List<PreparedEntry> ready) {
        // These are unique, host-created files, never paths from the manifest.
        // No recursive deletion, shared import directory, or other session's files.
        for (PreparedEntry item : ready) deleteOwned(item.source);
        deleteOwned(archive);
    }

    private static void deleteOwned(File file) {
        if (file == null || PluginSinkGate.refuseFromPlugin("cleanupPluginBackup", false)) return;
        try {
            if (!file.delete() && file.exists()) FileLog.w("PluginsBackup: could not delete restore snapshot");
        } catch (Exception e) {
            FileLog.e("PluginsBackup: could not clean restore snapshot", e);
        }
    }

    private static String extensionOf(String name) {
        if (name == null) {
            return null;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String ext : EXTENSIONS) {
            if (lower.endsWith(ext)) {
                return ext;
            }
        }
        return null;
    }

    private static void requireRestoreAvailable() throws IOException {
        if (PluginsController.getInstance().isReplacementRecoveryUnavailable()) throw new IOException("plugin recovery required");
    }

    private static long restoreSpaceBudget(File destination) throws IOException {
        long usable = destination.getUsableSpace();
        if (usable <= RESTORE_FREE_SPACE_RESERVE) throw new IOException("not enough storage for plugin backup");
        return usable - RESTORE_FREE_SPACE_RESERVE;
    }

    private static long copyRestore(InputStream in, OutputStream out, long limit, File destination) throws IOException {
        requireRestoreAvailable();
        byte[] buffer = new byte[8192];
        long total = 0, sinceCheck = 0;
        long space = restoreSpaceBudget(destination);
        int read;
        while ((read = in.read(buffer)) != -1) {
            if (read > limit - total || read > space) throw new IOException("plugin backup exceeds source or available storage limit");
            out.write(buffer, 0, read);
            total += read;
            space -= read;
            sinceCheck += read;
            // Another app may consume free space during a large copy. Recheck
            // periodically in addition to the initial per-volume budget.
            if (sinceCheck >= RESTORE_SPACE_RECHECK) {
                requireRestoreAvailable();
                space = Math.min(space, restoreSpaceBudget(destination));
                sinceCheck = 0;
            }
        }
        return total;
    }

    private static void copy(InputStream in, OutputStream out, long limit) throws java.io.IOException {
        byte[] buffer = new byte[8192];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                throw new java.io.IOException("entry too large");
            }
            out.write(buffer, 0, read);
        }
    }
}
