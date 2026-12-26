package app.exteraless.onboarding;

import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.os.CancellationSignal;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.FileLog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import app.exteraless.plugins.PluginsController;
import app.exteraless.plugins.PluginSinkGate;

/**
 * User-selected migration only. Never requests broad storage access or reads
 * another application's private files. Copies code into an isolated cache
 * before validating/installing it disabled, without restoring backup settings,
 * grants, or enabled states.
 */
public final class OnboardingPluginImport {
    public static final int REQUEST_CODE = 27101;
    private static final String BACKUP = ".plugins.zip";
    private static final Pattern ID = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,31}$");
    private static final int MAX_DOCUMENTS = 32;
    private static final int MAX_PLUGINS = 64;
    private static final long MAX_SOURCE = 4L * 1024 * 1024;
    private static final long MAX_PACKAGE = 32L * 1024 * 1024;
    private static final long MAX_MANIFEST = 1024L * 1024;
    private static final long MAX_BACKUP_DIRECTORY_BYTES = 2L * 1024 * 1024;
    private static final long MAX_BATCH = 128L * 1024 * 1024;
    private static final long INSTALL_WAIT_MILLIS = 60_000L;
    private static final String JOURNAL = "materialless_plugin_migration";
    private static OnboardingImportSession current;
    private static ImportIo currentIo;
    private static OnboardingImportSession.Snapshot recovered;
    private static boolean journalLoaded;
    private static volatile boolean terminalPublished;

    /** Best effort provider interruption; stop never invokes a blocking binder or stream close on UI. */
    private static final class ImportIo {
        final CancellationSignal signal = new CancellationSignal();
        volatile InputStream stream;

        void cancel() {
            try {
                new Thread(() -> {
                    try { signal.cancel(); } catch (RuntimeException e) { FileLog.e(e); }
                }, "onboarding-plugin-cancel").start();
                new Thread(() -> {
                    InputStream currentStream = stream;
                    if (currentStream != null) {
                        try { currentStream.close(); } catch (Exception e) { FileLog.e(e); }
                    }
                }, "onboarding-plugin-close").start();
            } catch (RuntimeException e) { FileLog.e(e); }
        }
    }

    private static OnboardingImportSession.Snapshot visibleSnapshot() {
        OnboardingImportSession.Snapshot value = current.snapshot();
        if (!value.busy() && !terminalPublished) {
            return new OnboardingImportSession.Snapshot(value.id, OnboardingImportSession.State.FINALIZING,
                    value.imported, value.skipped, value.failed, value.notAttempted);
        }
        return value;
    }
    static synchronized OnboardingImportSession.Snapshot latest(Context context) {
        if (context == null || PluginSinkGate.refuseFromPlugin("onboardingMigrationStatus", false)) return null;
        restoreJournal(context);
        return current != null ? visibleSnapshot() : recovered;
    }

    static synchronized void stopRemaining(Context context, String id) {
        if (context == null || id == null
                || PluginSinkGate.refuseFromPlugin("onboardingMigrationStop", false)) return;
        if (current != null && id.equals(current.snapshot().id) && current.stop() && currentIo != null) currentIo.cancel();
    }

    private static void restoreJournal(Context context) {
        if (journalLoaded) return;
        journalLoaded = true;
        try {
            SharedPreferences prefs = context.getSharedPreferences(JOURNAL, Context.MODE_PRIVATE);
            String id = prefs.getString("id", null);
            if (id == null) return;
            OnboardingImportSession.State state = OnboardingImportSession.State.valueOf(
                    prefs.getString("state", OnboardingImportSession.State.INTERRUPTED.name()));
            recovered = new OnboardingImportSession.Snapshot(id, state,
                    Math.max(0, prefs.getInt("imported", 0)),
                    Math.max(0, prefs.getInt("skipped", 0)),
                    Math.max(0, prefs.getInt("failed", 0)),
                    Math.max(0, Math.min(MAX_PLUGINS, prefs.getInt("not_attempted", 0)))).afterProcessDeath();
        } catch (Exception e) {
            FileLog.e("OnboardingPluginImport: could not read previous import status", e);
        }
    }

    private static boolean persist(Context context, OnboardingImportSession.Snapshot value) {
        try {
            return context.getSharedPreferences(JOURNAL, Context.MODE_PRIVATE).edit()
                    .putString("id", value.id).putString("state", value.state.name())
                    .putInt("imported", value.imported).putInt("skipped", value.skipped)
                    .putInt("failed", value.failed)
                    .putInt("not_attempted", Math.max(0, Math.min(MAX_PLUGINS, value.notAttempted))).commit();
        } catch (Exception e) {
            FileLog.e("OnboardingPluginImport: could not record import status", e);
            return false;
        }
    }

    private static final class Candidate {
        final File file;
        final String expectedId;

        Candidate(File file, String expectedId) {
            this.file = file;
            this.expectedId = expectedId;
        }
    }

    /** Counts bytes actually read, even when a partial copy fails. */
    private static final class Budget {
        long consumed;

        void consume(int bytes) throws IOException {
            if (bytes < 0 || bytes > MAX_BATCH - consumed) {
                throw new IOException("migration batch too large");
            }
            consumed += bytes;
        }
    }

    private OnboardingPluginImport() {
    }

    static boolean isPickerRequest(int code) {
        return OnboardingPickerOrigin.isPickerRequest(code);
    }

    public static Intent createPickerIntent() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // Android providers disagree about MIME types for Python/plugin files;
        // the actual filename is checked before any data is read.
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
    }

    static synchronized OnboardingImportSession.Snapshot importResult(Context context, Intent data) {
        if (PluginSinkGate.refuseFromPlugin("onboardingPluginImport", false) || context == null || data == null) return null;
        restoreJournal(context);
        if (current != null && visibleSnapshot().busy()) return visibleSnapshot();
        LinkedHashSet<Uri> uris = new LinkedHashSet<>();
        if (data.getData() != null) uris.add(data.getData());
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < Math.min(clip.getItemCount(), MAX_DOCUMENTS + 1); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) uris.add(uri);
            }
        }
        if (uris.isEmpty()) return null;
        final Context app = context.getApplicationContext();
        OnboardingImportSession job = new OnboardingImportSession(UUID.randomUUID().toString());
        current = job;
        ImportIo io = new ImportIo();
        currentIo = io;
        terminalPublished = false;
        recovered = null;
        final boolean tooMany = uris.size() > MAX_DOCUMENTS || (clip != null && clip.getItemCount() > MAX_DOCUMENTS);
        Runnable work = () -> {
            if (!persist(app, job.snapshot())) {
                finishUnstaged(app, job, Math.max(1, uris.size()));
                return;
            }
            if (tooMany) {
                finishUnstaged(app, job, Math.max(1, uris.size()));
            } else if (!job.mayCopy()) {
                finishUnstaged(app, job, 0);
            } else {
                stage(app, new ArrayList<>(uris), job, io);
            }
        };
        try {
            new Thread(work, "onboarding-plugin-copy").start();
        } catch (RuntimeException e) {
            FileLog.e("OnboardingPluginImport: could not start migration worker", e);
            job.staged(Math.max(1, uris.size()), 0);
            job.finish();
            terminalPublished = true;
        }
        return visibleSnapshot();
    }

    private static void finishUnstaged(Context context, OnboardingImportSession job, int invalid) {
        // Stop may win while the initial journal write is in flight. Count
        // invalid admission only while still copying; never count unseen
        // documents as failures of a canceled batch.
        synchronized (job) {
            job.staged(job.mayCopy() ? invalid : 0, 0);
        }
        finish(context, null, job);
    }

    private static void stage(Context context, List<Uri> uris, OnboardingImportSession job, ImportIo io) {
        File session = null;
        final List<Candidate> files = new ArrayList<>();
        int failed = 0;
        try {
            File[] leftovers = context.getCacheDir().listFiles((dir, name) ->
                    name.startsWith("onboarding-plugins-") && name.endsWith(".cache"));
            if (leftovers != null) for (File old : leftovers) deleteTree(old);
            if (job.mayCopy()) {
                session = File.createTempFile("onboarding-plugins-", ".cache", context.getCacheDir());
                if (!session.delete() || !session.mkdir()) {
                    throw new IOException("cannot create migration cache");
                }
            }
            Budget reads = new Budget();
            Budget extracts = new Budget();
            for (Uri uri : uris) {
                if (!job.mayCopy()) break;
                File cached = null;
                boolean keep = false;
                try {
                    if (files.size() >= MAX_PLUGINS || !"content".equals(uri.getScheme())) {
                        throw new IOException("unsupported or excess migration document");
                    }
                    String ext = extensionOf(displayName(context.getContentResolver(), uri, io.signal));
                    if (!job.mayCopy()) break;
                    if (ext == null) throw new IOException("unsupported plugin format");
                    cached = File.createTempFile("document-", ext, session);
                    try {
                        requireCopying(job::mayCopy);
                        try (AssetFileDescriptor descriptor = context.getContentResolver().openAssetFileDescriptor(uri, "r", io.signal)) {
                            requireCopying(job::mayCopy);
                            try (InputStream in = descriptor == null ? null : descriptor.createInputStream()) {
                                if (in == null) throw new IOException("document cannot be read");
                                io.stream = in;
                                requireCopying(job::mayCopy);
                                try (OutputStream out = new FileOutputStream(cached)) {
                                    copyBounded(in, out, BACKUP.equals(ext) ? MAX_BATCH : pluginLimit(ext), reads, job::mayCopy);
                                }
                            }
                        }
                    } finally {
                        io.stream = null;
                    }
                    if (!job.mayCopy()) break;
                    if (cached.length() == 0) throw new IOException("empty document");
                    if (BACKUP.equals(ext)) {
                        List<Candidate> extracted = extractBackup(cached, session, MAX_PLUGINS - files.size(),
                                extracts, job::mayCopy);
                        if (!job.mayCopy()) {
                            for (Candidate candidate : extracted) candidate.file.delete();
                            break;
                        }
                        files.addAll(extracted);
                    } else {
                        files.add(new Candidate(cached, null));
                        keep = true;
                    }
                } catch (Exception e) {
                    if (job.mayCopy()) {
                        failed++;
                        FileLog.e("OnboardingPluginImport: skipped invalid document", e);
                    }
                } finally {
                    if (!keep && cached != null) cached.delete();
                }
            }
        } catch (Exception e) {
            FileLog.e("OnboardingPluginImport: could not create migration cache", e);
            if (job.mayCopy()) failed += Math.max(1, uris.size());
        }

        job.staged(failed, files.size());
        persist(context, job.snapshot());
        for (;;) {
            if (Thread.interrupted()) {
                try {
                    job.stop();
                    finish(context, session, job);
                } finally {
                    Thread.currentThread().interrupt();
                }
                return;
            }
            int ticket = job.claimNext();
            if (ticket < 0) break;
            Candidate candidate = files.get(ticket);
            OnboardingInstallWait delivery = new OnboardingInstallWait();
            PluginsController controller = null;
            boolean uncertainSubmission = false;
            try {
                controller = PluginsController.getInstance();
            } catch (Throwable e) {
                FileLog.e("OnboardingPluginImport: migration controller unavailable", e);
                // No installer was called, so no task owns this source.
            }
            if (controller == null) {
                delivery.complete(false, false);
            } else {
                try {
                    controller.installPluginForMigration(candidate.file, candidate.expectedId, (ok, error, plugin) ->
                            delivery.complete(ok, PluginsController.MIGRATION_ALREADY_PRESENT.equals(error),
                                    PluginsController.MIGRATION_ENGINE_UNAVAILABLE.equals(error)));
                } catch (RejectedExecutionException e) {
                    // The single-thread executor rejected this submission.
                    FileLog.e("OnboardingPluginImport: migration submission rejected", e);
                    delivery.complete(false, false);
                } catch (Throwable e) {
                    // An unexpected submission failure does not prove that the
                    // installer never obtained the source. Keep ownership until
                    // its actual callback (or process death).
                    FileLog.e("OnboardingPluginImport: migration submission uncertain", e);
                    uncertainSubmission = true;
                }
            }

            OnboardingInstallWait.Result result = null;
            boolean interrupted = false;
            if (!uncertainSubmission) {
                try {
                    result = delivery.await(INSTALL_WAIT_MILLIS);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            // Also stop if interrupted concurrently with a completed wait.
            // Restore the flag only after the journal/handoff work finishes.
            interrupted |= Thread.interrupted();
            if (result == null) {
                try {
                    handoffInstaller(context, session, job, ticket, delivery);
                } finally {
                    if (interrupted) Thread.currentThread().interrupt();
                }
                return;
            }
            if (interrupted) {
                try {
                    // A known receipt needs no handoff. Stop the remaining
                    // candidates and settle this actual result on our worker.
                    job.stop();
                    finishInstaller(context, session, job, ticket, result);
                } finally {
                    Thread.currentThread().interrupt();
                }
                return;
            }
            if (!job.record(ticket, result.ok, result.duplicate, result.engineUnavailable)) return;
            persist(context, job.snapshot());
        }
        finish(context, session, job);
    }

    private static void handoffInstaller(Context context, File cache, OnboardingImportSession job,
                                         int ticket, OnboardingInstallWait delivery) {
        if (!job.waitForInstaller(ticket)) return;
        // Transfer ownership only after the waiting state has been journaled.
        // Neither the active ticket nor any of its source files are released.
        persist(context, job.snapshot());
        OnboardingInstallWait.Result arrived = delivery.handoff(result -> {
            try {
                new Thread(() -> finishInstaller(context, cache, job, ticket, result),
                        "onboarding-plugin-finalize").start();
            } catch (Throwable e) {
                // A background finalizer could not start. Do not do filesystem
                // work on the callback (UI) thread or release the active source.
                FileLog.e("OnboardingPluginImport: could not finalize migration", e);
            }
        });
        // A callback won the timeout/handoff race: we still own its settlement
        // on this worker. The mailbox will not schedule a second finalizer.
        if (arrived != null) finishInstaller(context, cache, job, ticket, arrived);
    }

    private static void finishInstaller(Context context, File cache, OnboardingImportSession job,
                                        int ticket, OnboardingInstallWait.Result result) {
        if (!job.record(ticket, result.ok, result.duplicate, result.engineUnavailable)) return;
        persist(context, job.snapshot());
        finish(context, cache, job);
    }

    private static void finish(Context context, File cache, OnboardingImportSession job) {
        // A duplicate/invalid continuation must never delete an admitted
        // installer's source. visibleSnapshot remains FINALIZING until both
        // cleanup and terminal journal publication have completed.
        if (job.finish()) {
            deleteTree(cache);
            persist(context, job.snapshot());
            terminalPublished = true;
        }
    }

    private static void deleteTree(File file) {
        if (file == null) return;
        try {
            File parent = file.getParentFile();
            if (parent != null && file.getCanonicalFile().equals(new File(parent.getCanonicalFile(), file.getName()))
                    && file.isDirectory()) {
                File[] children = file.listFiles();
                if (children != null) for (File child : children) deleteTree(child);
            }
            file.delete();
        } catch (IOException | SecurityException ignored) {
            try { file.delete(); } catch (SecurityException ignoredAgain) {}
        }
    }

    private static String displayName(ContentResolver resolver, Uri uri, CancellationSignal cancellation) {
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null, cancellation)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) {
                    String name = cursor.getString(column);
                    if (name != null && !name.isEmpty()) {
                        return name;
                    }
                }
            }
        } catch (Exception ignored) {
            // Some document providers expose only the last URI component.
        }
        return uri.getLastPathSegment();
    }

    static String extensionOf(String name) {
        if (name == null) {
            return null;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(BACKUP)) {
            return BACKUP;
        }
        if (lower.endsWith(".elyx.zip")) {
            return ".elyx";
        }
        if (lower.endsWith(".eaf.zip")) {
            return ".eaf";
        }
        for (String extension : new String[]{".plugin", ".py", ".elyx", ".eaf"}) {
            if (lower.endsWith(extension)) {
                return extension;
            }
        }
        return null;
    }

    private static long pluginLimit(String ext) {
        return ".plugin".equals(ext) || ".py".equals(ext) ? MAX_SOURCE : MAX_PACKAGE;
    }

    /**
     * Only the documented compatible PluginsBackup manifest is accepted.
     * Imported archive paths are never used as destination paths; each plugin
     * is copied to a fresh generated file and its real metadata ID is checked
     * again, independently of the manifest. No enabled/settings/grants field
     * is read or restored here.
     */
    private static List<Candidate> extractBackup(File archive, File session, int remaining,
                                                 Budget budget) throws Exception {
        return extractBackup(archive, session, remaining, budget, () -> true);
    }

    private static List<Candidate> extractBackup(File archive, File session, int remaining,
                                                 Budget budget, BooleanSupplier mayCopy) throws Exception {
        List<Candidate> extracted = new ArrayList<>();
        boolean success = false;
        try {
            requireCopying(mayCopy);
            ZipCentralDirectoryGuard.validate(archive, MAX_PLUGINS + 2, MAX_BACKUP_DIRECTORY_BYTES);
            requireCopying(mayCopy);
            try (ZipFile zip = new ZipFile(archive)) {
                requireCopying(mayCopy);
                if (zip.size() > MAX_PLUGINS + 2) {
                    throw new IOException("too many backup entries");
                }
                Set<String> names = new HashSet<>();
                requireCopying(mayCopy);
                Enumeration<? extends ZipEntry> all = zip.entries();
                while (true) {
                    requireCopying(mayCopy);
                    if (!all.hasMoreElements()) break;
                    ZipEntry entry = all.nextElement();
                    String name = entry.getName();
                    if (!names.add(name)) {
                        throw new IOException("duplicate ZIP member");
                    }
                    if (!"manifest.json".equals(name) && !"plugins/".equals(name)) {
                        String ext = extensionOf(name);
                        if (ext == null || BACKUP.equals(ext) || !name.startsWith("plugins/")
                                || !name.endsWith(ext) || entry.isDirectory()) {
                            throw new IOException("invalid backup member");
                        }
                        String id = name.substring("plugins/".length(), name.length() - ext.length());
                        if (!ID.matcher(id).matches()) {
                            throw new IOException("invalid backup member path");
                        }
                    }
                }
                requireCopying(mayCopy);
                ZipEntry manifestFile = zip.getEntry("manifest.json");
                if (manifestFile == null || manifestFile.isDirectory()) {
                    throw new IOException("no backup manifest");
                }
                requireCopying(mayCopy);
                ByteArrayOutputStream manifestBytes = new ByteArrayOutputStream();
                try (InputStream in = zip.getInputStream(manifestFile)) {
                    copyBounded(in, manifestBytes, MAX_MANIFEST, budget, mayCopy);
                }
                requireCopying(mayCopy);
                JSONObject manifest = new JSONObject(new String(manifestBytes.toByteArray(), StandardCharsets.UTF_8));
                requireCopying(mayCopy);
                JSONArray entries = manifest.optJSONArray("plugins");
                if (!"exteraless-plugins".equals(manifest.optString("format"))
                        || manifest.optInt("version", -1) != 1
                        || entries == null || entries.length() == 0 || entries.length() > remaining) {
                    throw new IOException("unsupported or oversized plugin backup");
                }
                Set<String> ids = new HashSet<>();
                Set<String> referenced = new HashSet<>();
                for (int i = 0; i < entries.length(); i++) {
                    requireCopying(mayCopy);
                    JSONObject item = entries.getJSONObject(i);
                    String id = item.optString("id");
                    String name = item.optString("file");
                    String ext = extensionOf(name);
                    if (!ID.matcher(id).matches() || !ids.add(id) || ext == null || BACKUP.equals(ext)
                            || !name.equals("plugins/" + id + ext) || !referenced.add(name)) {
                        throw new IOException("invalid or duplicate plugin in backup manifest");
                    }
                    requireCopying(mayCopy);
                    ZipEntry member = zip.getEntry(name);
                    long limit = pluginLimit(ext);
                    if (member == null || member.isDirectory() || member.getSize() <= 0
                            || member.getSize() > limit) {
                        throw new IOException("missing or oversized plugin in backup");
                    }
                    requireCopying(mayCopy);
                    File target = File.createTempFile("plugin-", ext, session);
                    extracted.add(new Candidate(target, id));
                    requireCopying(mayCopy);
                    try (InputStream in = zip.getInputStream(member)) {
                        requireCopying(mayCopy);
                        try (OutputStream out = new FileOutputStream(target)) {
                            copyBounded(in, out, limit, budget, mayCopy);
                        }
                    }
                    requireCopying(mayCopy);
                    if (target.length() != member.getSize()) {
                        throw new IOException("truncated backup entry");
                    }
                }
                for (String name : names) {
                    requireCopying(mayCopy);
                    if (!"manifest.json".equals(name) && !"plugins/".equals(name) && !referenced.contains(name)) {
                        throw new IOException("unreferenced plugin in backup");
                    }
                }
            }
            // Only a fully validated, closed archive can publish candidates.
            requireCopying(mayCopy);
            success = true;
            return extracted;
        } finally {
            if (!success) {
                for (Candidate candidate : extracted) {
                    candidate.file.delete();
                }
            }
        }
    }

    private static void requireCopying(BooleanSupplier mayCopy) throws IOException {
        if (!mayCopy.getAsBoolean()) throw new IOException("migration stopped");
    }

    private static void copyBounded(InputStream in, OutputStream out, long limit, Budget budget)
            throws IOException {
        copyBounded(in, out, limit, budget, () -> true);
    }

    private static void copyBounded(InputStream in, OutputStream out, long limit, Budget budget,
                                    BooleanSupplier mayCopy) throws IOException {
        byte[] buffer = new byte[8192];
        long count = 0;
        while (true) {
            requireCopying(mayCopy);
            int n = in.read(buffer);
            // A read already in flight may have completed after Stop. Its
            // actual bytes still count, but must not be written afterward.
            if (n > 0) budget.consume(n);
            requireCopying(mayCopy);
            if (n == -1) return;
            if (n <= 0) {
                throw new IOException("invalid stream read");
            }
            if (n > limit - count) {
                throw new IOException("migration entry too large");
            }
            out.write(buffer, 0, n);
            count += n;
        }
    }
}
