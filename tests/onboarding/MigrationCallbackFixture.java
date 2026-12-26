package app.exteraless.onboarding;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;

/** Synthetic content provider, journal, callback transport. No plugin code is parsed or run. */
public class MigrationCallbackFixture {
    static final long TEST_TIMEOUT = 4_000;
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    interface Condition { boolean ready() throws Exception; }
    static void until(Condition condition, String message) throws Exception {
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TEST_TIMEOUT);
        while (!condition.ready()) {
            check(System.nanoTime() < end, message);
            Thread.sleep(1);
        }
    }
    static <T> T poll(BlockingQueue<T> q, String message) throws Exception {
        T value = q.poll(TEST_TIMEOUT, TimeUnit.MILLISECONDS);
        check(value != null, message);
        return value;
    }
    static Context context;
    static OnboardingImportSession.Snapshot snapshot() { return OnboardingPluginImport.latest(context); }
    static String start(int n) {
        OnboardingImportSession.Snapshot s = OnboardingPluginImport.importResult(context, new Intent(n));
        check(s != null, "must admit a job");
        return s.id;
    }
    static void assertActive(String id, PluginsController.Submission sub, int count) throws Exception {
        OnboardingImportSession.Snapshot s = snapshot();
        check(s.busy() && s.id.equals(id), "same job retains ownership");
        check(sub.source.isFile(), "in-flight source must still exist");
        check(Arrays.equals(Files.readAllBytes(sub.source.toPath()), ContentResolver.DATA), "source unchanged");
        check(PluginsController.submitted == count, "only one candidate at a time");
        check(s.imported + s.skipped + s.failed == count-1, "no invented outcome for outstanding callback: " + s.state);
        check(sub.source.getParentFile().isDirectory(), "cache retained while admitted");
        check(start(1).equals(id), "reject overlapping migration while admitted source owned");
        check(PluginsController.submitted == count, "overlap cannot submit");
    }
    static OnboardingImportSession.Snapshot terminal(String id, OnboardingImportSession.State state, int imported, int skipped, int failed) throws Exception {
        until(() -> { OnboardingImportSession.Snapshot s = snapshot(); return !s.busy(); }, "job must reach terminal state");
        OnboardingImportSession.Snapshot s = snapshot();
        check(s.id.equals(id) && s.state == state, "wrong terminal state: " + s.state + " expected " + state);
        check(s.imported == imported && s.skipped == skipped && s.failed == failed, "wrong known terminal counts");
        check(context.cache.listFiles().length == 0, "terminal publication only after cache release");
        check(context.prefs.getString("id", "").equals(id), "journal matches job");
        check(context.prefs.getString("state", "").equals(state.name()), "journal persisted terminal state");
        check(context.prefs.getInt("imported", -1) == imported && context.prefs.getInt("skipped", -1) == skipped
                && context.prefs.getInt("failed", -1) == failed, "journal matches known terminal counts");
        return s;
    }
    static PluginsController.Submission submitted() throws Exception { return poll(PluginsController.SUBMISSIONS, "expected installer admission"); }
    static void stop(String id) { OnboardingPluginImport.stopRemaining(context, id); }
    static void awaiting(PluginsController.Submission sub) throws Exception {
        until(() -> sub.worker.getState() == Thread.State.TIMED_WAITING, "installer worker must enter bounded wait");
    }
    static void quarantined(String id, PluginsController.Submission sub) throws Exception {
        until(() -> snapshot().state.name().equals("WAITING_INSTALLER"), "callback timeout must be distinguishable from ordinary progress");
        sub.worker.join(TEST_TIMEOUT);
        check(!sub.worker.isAlive(), "missing callback must not hold copy worker indefinitely");
        assertActive(id, sub, 1);
        check(snapshot().afterProcessDeath().state == OnboardingImportSession.State.INTERRUPTED,
              "unknown outcome after process death is not failure/success");
        check(context.prefs.getString("state", "").equals("WAITING_INSTALLER"), "quarantine persisted before worker exits");
    }
    static void settleLate(String id, PluginsController.Submission first, String mode) throws Exception {
        int imported = 0, skipped = 0, failed = 0;
        if (mode.equals("timeout-duplicate")) {
            skipped = 1;
            first.callback.onResult(false, PluginsController.MIGRATION_ALREADY_PRESENT, null);
        } else if (mode.equals("timeout-failure")) {
            failed = 1;
            first.callback.onResult(false, "fake failure", null);
        } else {
            imported = 1;
            first.callback.onResult(true, null, null);
        }
        // The outstanding candidate was not counted until a real callback arrived.
        first.callback.onResult(false, "duplicate", null);
        terminal(id, OnboardingImportSession.State.CANCELED, imported, skipped, failed);
        check(PluginsController.submitted == 1, "timeout stopped remaining candidates");
        check(!first.source.exists(), "source released after real callback");
        PluginsController.mode = "deferred";
        String newId = start(1);
        check(!newId.equals(id), "new migration allowed only after old job finishes");
        PluginsController.Submission next = submitted();
        first.callback.onResult(false, "stale", null);
        check(snapshot().id.equals(newId) && snapshot().imported == 0, "late duplicate cannot mutate next job");
        next.callback.onResult(false, PluginsController.MIGRATION_ALREADY_PRESENT, null);
        terminal(newId, OnboardingImportSession.State.DONE, 0, 1, 0);
    }
    /** Missing callback must become distinguishable from ordinary progress, without fake counts/release. */
    static void timeout(String mode) throws Exception {
        if (mode.equals("ambiguous-submission")) PluginsController.mode = "admit-then-throw";
        String id = start(2);
        PluginsController.Submission first = submitted();
        if (mode.equals("timeout-after-stop")) stop(id);
        if (mode.equals("interrupt")) { awaiting(first); first.worker.interrupt(); }
        quarantined(id, first);
        if (mode.equals("timeout-stop")) {
            stop(id); assertActive(id, first, 1);
        }
        settleLate(id, first, mode);
    }
    static void timeoutHandoffRace() throws Exception {
        context.prefs.pauseWaiting = true;
        String id = start(2);
        PluginsController.Submission first = submitted();
        poll(context.prefs.waitingStarted, "timeout state must be persisted before transfer");
        assertActive(id, first, 1);
        check(snapshot().state.name().equals("WAITING_INSTALLER"), "waiting state visible before handoff");
        // Callback wins in the explicit interval after deadline and before handoff.
        first.callback.onResult(true, null, null);
        first.callback.onResult(false, "duplicate", null);
        assertActive(id, first, 1);
        context.prefs.waitingReleased.offer(true);
        terminal(id, OnboardingImportSession.State.CANCELED, 1, 0, 0);
        check(PluginsController.submitted == 1, "callback during handoff cannot restart remaining candidates");
    }
    static void callbackWins() throws Exception {
        String id = start(2);
        PluginsController.Submission first = submitted();
        awaiting(first);
        assertActive(id, first, 1);
        first.callback.onResult(true, null, null);
        PluginsController.Submission second = submitted();
        first.callback.onResult(false, "stale", null);
        awaiting(second);
        assertActive(id, second, 2);
        second.callback.onResult(false, "fake failure", null);
        terminal(id, OnboardingImportSession.State.DONE, 1, 0, 1);
    }
    static void immediate() throws Exception {
        PluginsController.mode = "immediate";
        String id = start(3);
        terminal(id, OnboardingImportSession.State.DONE, 3, 0, 0);
        check(PluginsController.submitted == 3, "immediate duplicate callback cannot increment count");
    }
    static void submissionReject() throws Exception {
        PluginsController.mode = "throw";
        String id = start(2);
        terminal(id, OnboardingImportSession.State.DONE, 0, 0, 2);
    }
    static void stopBeforeCallback() throws Exception {
        String id = start(2);
        PluginsController.Submission first = submitted();
        awaiting(first);
        stop(id);
        assertActive(id, first, 1);
        check(snapshot().state == OnboardingImportSession.State.STOPPING, "stop remains busy");
        first.callback.onResult(false, PluginsController.MIGRATION_ALREADY_PRESENT, null);
        terminal(id, OnboardingImportSession.State.CANCELED, 0, 1, 0);
        check(PluginsController.submitted == 1, "stop prevents next ticket");
    }
    static void finalizing(boolean late) throws Exception {
        context.prefs.pauseTerminal = true;
        String id = start(1);
        PluginsController.Submission first = submitted();
        if (late) quarantined(id, first); else awaiting(first);
        // If late, the callback must not block on journal I/O or cache cleanup.
        first.callback.onResult(true, null, null);
        poll(context.prefs.terminalStarted, "final journal commit entered");
        OnboardingImportSession.Snapshot s = snapshot();
        check(s.state == OnboardingImportSession.State.FINALIZING && s.busy(), "publication barrier retains ownership");
        check(start(1).equals(id), "cannot admit another job during terminal commit");
        check(PluginsController.submitted == 1 && s.imported == 1, "finalizing count visible after real callback");
        check(!first.source.exists(), "once callback arrived, cleanup may complete");
        context.prefs.terminalReleased.offer(true);
        terminal(id, late ? OnboardingImportSession.State.CANCELED : OnboardingImportSession.State.DONE, 1, 0, 0);
    }
    static void reportEngineUnavailable(PluginsController.Submission sub) {
        sub.callback.onResult(false, PluginsController.MIGRATION_ENGINE_UNAVAILABLE, null);
    }
    static OnboardingImportSession.Snapshot terminalEngine(String id, int expectedSubmitted, int imported, int skipped, int failed, int notAttempted) throws Exception {
        until(() -> !snapshot().busy() || PluginsController.submitted > expectedSubmitted,
                "known engine unavailability must finish batch promptly");
        check(PluginsController.submitted == expectedSubmitted, "engine unavailable must not submit remaining candidates");
        OnboardingImportSession.Snapshot value = snapshot();
        check(value.state.name().equals("ENGINE_UNAVAILABLE"), "typed terminal engine reason: " + value.state);
        OnboardingImportSession.Snapshot finished = terminal(id, value.state, imported, skipped, failed);
        check(finished.notAttempted == notAttempted, "unchecked admitted and remaining staged files must be not-attempted, not failed");
        check(context.prefs.getInt("not_attempted", -1) == notAttempted, "journal persists exact not-attempted count");
        check(finished.afterProcessDeath().state == value.state && finished.afterProcessDeath().notAttempted == notAttempted,
              "terminal engine reason/count survive process-death conversion");
        return finished;
    }
    static void retryAfterEngineFailure(String id, PluginsController.Submission old, int admittedBeforeRetry) throws Exception {
        PluginsController.mode = "deferred";
        String nextId = start(2);
        check(!nextId.equals(id), "fresh retry admitted only after unavailable batch finalized");
        PluginsController.Submission first = submitted();
        if(old != null) reportEngineUnavailable(old); // stale duplicate old batch must not abort fresh owner
        OnboardingImportSession.Snapshot active = snapshot();
        check(active.id.equals(nextId) && active.busy() && active.failed == 0 && active.notAttempted == 0, "old unavailable receipt cannot poison fresh retry");
        first.callback.onResult(true, null, null);
        PluginsController.Submission second = submitted();
        second.callback.onResult(true, null, null);
        check(terminal(nextId, OnboardingImportSession.State.DONE, 2, 0, 0).notAttempted == 0, "fresh retry clears prior unavailable count");
        check(PluginsController.submitted == admittedBeforeRetry + 2, "fresh retry admits all candidates, no permanent engine lockout");
    }
    static void engineUnavailable(String mode) throws Exception {
        if(mode.equals("engine-immediate")) {
            PluginsController.mode = "immediate-engine-unavailable";
            String id = start(5);
            terminalEngine(id, 1, 0, 0, 0, 5);
            retryAfterEngineFailure(id, null, 1);
            return;
        }
        String id = start(5);
        PluginsController.Submission first = submitted();
        int admitted = 1, imported = 0;
        PluginsController.Submission affected = first;
        if(mode.equals("engine-after-valid")) {
            awaiting(first); assertActive(id, first, 1);
            first.callback.onResult(true, null, null);
            affected = submitted(); admitted = 2; imported = 1;
            first.callback.onResult(false, "stale prior result", null);
        }
        if(mode.equals("engine-after-timeout")) quarantined(id, affected);
        else {
            awaiting(affected); assertActive(id, affected, admitted);
            if(mode.equals("engine-after-stop")) {
                stop(id); assertActive(id, affected, admitted);
                check(snapshot().state == OnboardingImportSession.State.STOPPING, "user stop holds admitted source");
            }
        }
        reportEngineUnavailable(affected);
        // Once the first actual typed result is known a conflicting duplicate cannot overwrite it.
        affected.callback.onResult(true, null, null);
        terminalEngine(id, admitted, imported, 0, 0, 5-imported);
        check(!affected.source.exists(), "unavailable result releases source only after actual callback");
        retryAfterEngineFailure(id, affected, admitted);
    }
    static void engineHandoffRace() throws Exception {
        context.prefs.pauseWaiting = true;
        String id = start(3);
        PluginsController.Submission first = submitted();
        poll(context.prefs.waitingStarted, "timeout state must be journaled before typed callback handoff");
        assertActive(id, first, 1);
        reportEngineUnavailable(first);
        first.callback.onResult(false, PluginsController.MIGRATION_ALREADY_PRESENT, null);
        // The real completion arrived, but transfer is paused before settling its receipt.
        assertActive(id, first, 1);
        context.prefs.waitingReleased.offer(true);
        terminalEngine(id, 1, 0, 0, 0, 3);
        retryAfterEngineFailure(id, first, 1);
    }
    static void ordinaryResultsContinue() throws Exception {
        String id = start(4);
        PluginsController.Submission first = submitted();
        first.callback.onResult(false, PluginsController.MIGRATION_ALREADY_PRESENT, null);
        PluginsController.Submission second = submitted();
        // An unavailable duplicate for an already settled ticket must not poison active batch.
        reportEngineUnavailable(first);
        second.callback.onResult(false, "invalid or incompatible plugin metadata", null);
        PluginsController.Submission third = submitted();
        reportEngineUnavailable(second);
        // Ordinary error text is not the typed engine infrastructure result.
        third.callback.onResult(false, "Python engine failed to start (ordinary fake text)", null);
        PluginsController.Submission fourth = submitted();
        fourth.callback.onResult(true, null, null);
        terminal(id, OnboardingImportSession.State.DONE, 1, 1, 2);
        check(PluginsController.submitted == 4, "ordinary per-item errors and conflicts continue the batch");
    }
    static void engineAfterPriorOutcomes() throws Exception {
        String id = start(5);
        PluginsController.Submission first = submitted();
        first.callback.onResult(false, PluginsController.MIGRATION_ALREADY_PRESENT, null);
        PluginsController.Submission second = submitted();
        second.callback.onResult(false, "invalid or incompatible plugin metadata", null);
        PluginsController.Submission third = submitted();
        awaiting(third); assertActive(id, third, 3);
        reportEngineUnavailable(third);
        terminalEngine(id, 3, 0, 1, 1, 3);
        retryAfterEngineFailure(id, third, 3);
    }
    static void engineAfterStagingFailure() throws Exception {
        Uri.invalidFirst = true;
        String id = start(5);
        PluginsController.Submission first = submitted();
        awaiting(first);
        OnboardingImportSession.Snapshot active = snapshot();
        check(active.failed == 1 && active.notAttempted == 0 && active.busy(), "invalid staged file counted before engine result; no premature unchecked count");
        check(first.source.isFile() && PluginsController.submitted == 1 && start(1).equals(id), "admitted cache retained despite staging failure");
        reportEngineUnavailable(first);
        terminalEngine(id, 1, 0, 0, 1, 4);
        Uri.invalidFirst = false;
        retryAfterEngineFailure(id, first, 1);
    }
    static void engineFinalizingBarrier() throws Exception {
        context.prefs.pauseTerminal = true;
        String id = start(3);
        PluginsController.Submission first = submitted();
        awaiting(first); assertActive(id, first, 1);
        reportEngineUnavailable(first);
        poll(context.prefs.terminalStarted, "engine-unavailable terminal journal entered");
        OnboardingImportSession.Snapshot active = snapshot();
        check(active.state == OnboardingImportSession.State.FINALIZING && active.busy(), "unavailable batch keeps finalizing publication ownership");
        check(active.failed == 0 && active.imported == 0 && active.skipped == 0 && active.notAttempted == 3, "known infrastructure failure did not check any selected plugin; finalizing carries exact unchecked count");
        check(start(1).equals(id), "new import remains blocked before cache and terminal receipt committed");
        check(PluginsController.submitted == 1 && !first.source.exists(), "no remaining admission; cleanup precedes publication");
        context.prefs.pauseTerminal = false;
        context.prefs.terminalReleased.offer(true);
        terminalEngine(id, 1, 0, 0, 0, 3);
        retryAfterEngineFailure(id, first, 1);
    }
    public static void main(String[] args) throws Exception {
        context = new Context(new File(args[1]));
        try {
            switch (args[0]) {
                case "immediate": immediate(); break;
                case "reject": submissionReject(); break;
                case "callback-wins": callbackWins(); break;
                case "timeout": case "timeout-stop": case "timeout-after-stop": case "timeout-duplicate":
                case "timeout-failure": case "interrupt": case "ambiguous-submission": timeout(args[0]); break;
                case "timeout-handoff-race": timeoutHandoffRace(); break;
                case "stop": stopBeforeCallback(); break;
                case "finalize": finalizing(false); break;
                case "late-finalize": finalizing(true); break;
                case "engine-immediate": case "engine-first": case "engine-after-valid":
                case "engine-after-timeout": case "engine-after-stop": engineUnavailable(args[0]); break;
                case "engine-handoff-race": engineHandoffRace(); break;
                case "engine-ordinary-results": ordinaryResultsContinue(); break;
                case "engine-finalize": engineFinalizingBarrier(); break;
                case "engine-prior-outcomes": engineAfterPriorOutcomes(); break;
                case "engine-staging-failure": engineAfterStagingFailure(); break;
                default: throw new AssertionError(args[0]);
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            // Avoid leaving a synthetic blocked worker alive on test failure.
            System.exit(1);
        }
    }
}

class PluginsController {
    interface InstallCallback { void onResult(boolean ok, String error, Object plugin); }
    static final String MIGRATION_ALREADY_PRESENT = "migration_already_present";
    static final String MIGRATION_ENGINE_UNAVAILABLE = "Python engine failed to start";
    static final PluginsController INSTANCE = new PluginsController();
    static final BlockingQueue<Submission> SUBMISSIONS = new LinkedBlockingQueue<>();
    static volatile int submitted;
    static String mode = "deferred";
    static PluginsController getInstance() { return INSTANCE; }
    static class Submission {
        final File source;
        final InstallCallback callback;
        final Thread worker;
        Submission(File source, InstallCallback callback) {
            this.source = source; this.callback = callback; this.worker = Thread.currentThread();
        }
    }
    void installPluginForMigration(File source, String expectedId, InstallCallback callback) {
        MigrationCallbackFixture.check(source.isFile(), "installer must own a live file");
        ++submitted;
        if (mode.equals("throw")) throw new RejectedExecutionException("not admitted");
        if (mode.equals("immediate-engine-unavailable")) {
            callback.onResult(false, MIGRATION_ENGINE_UNAVAILABLE, null);
            callback.onResult(true, null, null);
            return;
        }
        if (mode.equals("immediate")) {
            callback.onResult(true, null, null);
            callback.onResult(false, "duplicate", null);
            return;
        }
        SUBMISSIONS.offer(new Submission(source, callback));
        if (mode.equals("admit-then-throw")) throw new IllegalStateException("ambiguous submission after admission");
    }
}
class PluginSinkGate { static boolean refuseFromPlugin(String action, boolean fallback) { return false; } }
class Context {
    static final int MODE_PRIVATE = 0;
    final File cache;
    final SharedPreferences prefs = new SharedPreferences();
    final ContentResolver resolver = new ContentResolver();
    Context(File cache) { this.cache = cache; }
    SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
    Context getApplicationContext() { return this; }
    File getCacheDir() { return cache; }
    ContentResolver getContentResolver() { return resolver; }
}
class SharedPreferences {
    final Map<String,Object> values = new ConcurrentHashMap<>();
    volatile boolean pauseTerminal, pauseWaiting;
    final BlockingQueue<Boolean> waitingStarted = new LinkedBlockingQueue<>(), waitingReleased = new LinkedBlockingQueue<>();
    final BlockingQueue<Boolean> terminalStarted = new LinkedBlockingQueue<>(), terminalReleased = new LinkedBlockingQueue<>();
    String getString(String key, String fallback) { return (String)values.getOrDefault(key, fallback); }
    int getInt(String key, int fallback) { return (Integer)values.getOrDefault(key, fallback); }
    Editor edit() { return new Editor(); }
    class Editor {
        final Map<String,Object> changes = new HashMap<>();
        Editor putString(String key, String value) { changes.put(key, value); return this; }
        Editor putInt(String key, int value) { changes.put(key, value); return this; }
        boolean commit() {
            String state = (String)changes.get("state");
            if (pauseWaiting && "WAITING_INSTALLER".equals(state)) {
                pauseWaiting = false;
                waitingStarted.offer(true);
                try { waitingReleased.take(); } catch (InterruptedException e) { throw new AssertionError(e); }
            }
            if (pauseTerminal && ("DONE".equals(state) || "CANCELED".equals(state) || "ENGINE_UNAVAILABLE".equals(state))) {
                terminalStarted.offer(true);
                try { terminalReleased.take(); } catch (InterruptedException e) { throw new AssertionError(e); }
            }
            values.putAll(changes); return true;
        }
        void apply() { values.putAll(changes); }
    }
}
class Intent {
    static final String ACTION_OPEN_DOCUMENT = "action", CATEGORY_OPENABLE = "category", EXTRA_ALLOW_MULTIPLE = "multiple";
    static final int FLAG_GRANT_READ_URI_PERMISSION = 1;
    ClipData data;
    Intent(String ignored) {}
    Intent(int n) { data = new ClipData(n); }
    Intent addCategory(String value) { return this; }
    Intent setType(String value) { return this; }
    Intent putExtra(String key, boolean value) { return this; }
    Intent addFlags(int flags) { return this; }
    Uri getData() { return null; }
    ClipData getClipData() { return data; }
}
class ClipData {
    final int n;
    ClipData(int n) { this.n = n; }
    int getItemCount() { return n; }
    Item getItemAt(int i) { return new Item(i); }
    static class Item {
        final int i; Item(int i) { this.i = i; }
        Uri getUri() { return new Uri(i); }
    }
}
class Uri {
    static boolean invalidFirst;
    final int i; Uri(int i) { this.i = i; }
    String getScheme() { return "content"; }
    String getLastPathSegment() { return "synthetic_" + i + (invalidFirst && i == 0 ? ".txt" : ".plugin"); }
}
class ContentResolver {
    static final byte[] DATA = new byte[]{11,22,33};
    Cursor query(Uri uri, String[] a, String b, String[] c, String d, CancellationSignal ignored) { return null; }
    AssetFileDescriptor openAssetFileDescriptor(Uri uri, String mode, CancellationSignal ignored) { return new AssetFileDescriptor(); }
}
class AssetFileDescriptor implements AutoCloseable {
    InputStream createInputStream() { return new ByteArrayInputStream(ContentResolver.DATA); }
    public void close() {}
}
class Cursor implements AutoCloseable {
    boolean moveToFirst() { return false; }
    int getColumnIndex(String name) { return -1; }
    String getString(int n) { return null; }
    public void close() {}
}
class OpenableColumns { static final String DISPLAY_NAME = "display"; }
class CancellationSignal { void cancel() {} }
class FileLog { static void e(Throwable t) {} static void e(String message, Throwable t) {} }
class AndroidUtilities {}
class SystemClock { static long elapsedRealtime() { return System.nanoTime() / 1_000_000; } }
// Archive parsing is not part of this fixture and must never be reached.
class JSONObject {
    JSONObject(String ignored) { throw new AssertionError("no archive test"); }
    JSONArray optJSONArray(String key) { throw new AssertionError(); }
    int optInt(String key, int fallback) { throw new AssertionError(); }
    String optString(String key) { throw new AssertionError(); }
}
class JSONArray {
    int length() { throw new AssertionError(); }
    JSONObject getJSONObject(int n) { throw new AssertionError(); }
}
