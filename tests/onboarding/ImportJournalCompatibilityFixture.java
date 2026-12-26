package app.exteraless.onboarding;

import java.util.*;

/** Production journal and session with a deterministic, in-memory preference backend. */
public class ImportJournalCompatibilityFixture {
    private static final String JOURNAL = "materialless_plugin_migration";
    private static OnboardingImportSession current;
    private static OnboardingImportSession.Snapshot recovered;
    private static boolean journalLoaded;
    private static volatile boolean terminalPublished;
    private static ImportIo currentIo;
    // PRODUCTION_JOURNAL_METHODS

    static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static void counts(OnboardingImportSession.Snapshot s, int added, int skipped, int failed) {
        require(s != null && s.imported == added && s.skipped == skipped && s.failed == failed,
                "expected known counts " + added + "/" + skipped + "/" + failed + ", got " +
                    (s == null ? "no receipt" : s.imported + "/" + s.skipped + "/" + s.failed));
    }
    static void simulateProcessDeath() {
        current = null;
        currentIo = null;
        recovered = null;
        journalLoaded = false;
        terminalPublished = false;
    }
    static Context stored(String id, String state, int imported, int skipped, int failed) {
        Context context = new Context();
        context.getSharedPreferences(JOURNAL, Context.MODE_PRIVATE).edit()
                .putString("id", id).putString("state", state)
                .putInt("imported", imported).putInt("skipped", skipped).putInt("failed", failed).commit();
        return context;
    }
    static void recoveredWaiting() {
        // A previous process could have ended after the timeout but before the
        // admitted installer reported. The stored count is an honest receipt,
        // not an assumption that all selected files failed or completed.
        Context context = stored("waiting", "WAITING_INSTALLER", 2, 1, 0);
        simulateProcessDeath();
        OnboardingImportSession.Snapshot value = latest(context);
        counts(value, 2, 1, 0);
        require("waiting".equals(value.id), "recover original session identity");
        require(value.state == OnboardingImportSession.State.INTERRUPTED && !value.busy(),
                "unknown installer outcome is safely retryable only in a new process");
        // Journal restoration is idempotent and must not invent more counts.
        require(latest(context) == value, "same recovered snapshot on repeated polling");
        simulateProcessDeath();
        OnboardingImportSession.Snapshot again = latest(context);
        counts(again, 2, 1, 0);
        require(again.state == OnboardingImportSession.State.INTERRUPTED, "repeated recovery remains honest");
    }
    static void legacyStates() {
        for (String state : new String[]{"COPYING", "INSTALLING", "STOPPING", "FINALIZING", "DONE", "CANCELED", "INTERRUPTED"}) {
            Context context = stored("old-" + state, state, 3, 5, 6);
            simulateProcessDeath();
            OnboardingImportSession.Snapshot value = latest(context);
            counts(value, 3, 5, 6);
            require(("old-" + state).equals(value.id), "legacy identity preserved");
            String expected = Set.of("COPYING", "INSTALLING", "STOPPING", "FINALIZING").contains(state)
                    ? "INTERRUPTED" : state;
            require(value.state.name().equals(expected) && !value.busy(), "legacy state " + state + " recovers as " + expected);
        }
        // Existing clamping behavior remains unchanged for old journals.
        simulateProcessDeath();
        counts(latest(stored("old-negative", "DONE", -1, 2, -3)), 0, 2, 0);
        simulateProcessDeath();
        require(latest(new Context()) == null, "absent journal remains absent");
    }
    static void liveWaitingAndLateSettlement() throws Exception {
        Context context = new Context();
        simulateProcessDeath();
        current = new OnboardingImportSession("live");
        currentIo = new ImportIo();
        current.staged(2, 3);
        int a = current.claimNext();
        require(current.record(a, true, false), "prior completion counted");
        int b = current.claimNext();
        // Use the real timeout transition when present. The separate recovery
        // scenario remains executable against pre-feature revisions too.
        try {
            OnboardingImportSession.class.getDeclaredMethod("waitForInstaller", int.class).invoke(current, b);
        } catch (NoSuchMethodException absent) {
            throw new AssertionError("missing real installer-wait transition", absent);
        }
        OnboardingImportSession.Snapshot waiting = current.snapshot();
        require(waiting.busy() && waiting.state.name().equals("WAITING_INSTALLER"), "unknown live outcome is busy");
        counts(waiting, 1, 0, 2);
        require(persist(context, waiting), "persist waiting receipt");
        require(context.getSharedPreferences(JOURNAL, Context.MODE_PRIVATE).getString("state", "").equals("WAITING_INSTALLER"),
                "durable journal distinguishes unknown wait from completed work");
        OnboardingImportSession.Snapshot visible = latest(context);
        require(visible.busy() && visible.state.name().equals("WAITING_INSTALLER"), "live job takes precedence over recovered interrupted journal");
        counts(visible, 1, 0, 2);
        require(!current.finish() && current.claimNext() == -1, "cannot finalize or dispatch another file before actual callback");
        stopRemaining(context, "live");
        require(latest(context).state.name().equals("WAITING_INSTALLER"), "stop retains explicit wait state");
        require(currentIo.cancels == 0, "stopping an already-admitted delayed result must not close an active source");
        require(current.record(b, false, true), "late actual duplicate result counted");
        require(!current.record(b, true, false), "duplicate stale response ignored");
        require(current.claimNext() == -1 && current.finish(), "remaining files stopped, late receipt can now finalize");
        // Before terminal durability/cache cleanup is announced, existing
        // FINALIZING gate keeps a new import from racing cleanup.
        OnboardingImportSession.Snapshot finalizing = latest(context);
        require(finalizing.busy() && finalizing.state == OnboardingImportSession.State.FINALIZING,
                "terminal result not visible as retryable prematurely");
        counts(finalizing, 1, 1, 2);
        require(persist(context, current.snapshot()), "persist terminal actual receipt");
        terminalPublished = true;
        OnboardingImportSession.Snapshot result = latest(context);
        require(!result.busy() && result.state == OnboardingImportSession.State.CANCELED, "settled receipt now retryable");
        counts(result, 1, 1, 2);
        simulateProcessDeath();
        result = latest(context);
        require(!result.busy() && result.state == OnboardingImportSession.State.CANCELED, "late settlement survives new process");
        counts(result, 1, 1, 2);
    }
    static int notAttempted(OnboardingImportSession.Snapshot value) throws Exception {
        return OnboardingImportSession.Snapshot.class.getDeclaredField("notAttempted").getInt(value);
    }
    static void recoveredUnavailable() throws Exception {
        // A batch-wide startup failure is not an invalid file or an unknown
        // outstanding installer. Its terminal receipt must survive process
        // death without counting any unattempted candidates as failures.
        Context context = stored("unavailable", "ENGINE_UNAVAILABLE", 2, 1, 1);
        context.getSharedPreferences(JOURNAL, Context.MODE_PRIVATE).edit().putInt("not_attempted", 4).commit();
        simulateProcessDeath();
        OnboardingImportSession.Snapshot value = latest(context);
        require(value != null, "recover durable global-unavailable receipt");
        counts(value, 2, 1, 1);
        require(notAttempted(value) == 4, "recover four files never validated due to unavailable engine");
        require("unavailable".equals(value.id), "recover original session identity");
        require(value.state.name().equals("ENGINE_UNAVAILABLE") && !value.busy(),
                "global engine failure remains terminal and explicitly unavailable");
        require(latest(context) == value, "polling must not alter known outcomes");
        Context roundtrip = new Context();
        require(persist(roundtrip, value), "write recovered terminal receipt unchanged");
        require(roundtrip.getSharedPreferences(JOURNAL, Context.MODE_PRIVATE).getInt("not_attempted", -1) == 4,
                "independent journal writes exact optional count");
        simulateProcessDeath();
        OnboardingImportSession.Snapshot again = latest(roundtrip);
        counts(again, 2, 1, 1);
        require(notAttempted(again) == 4, "unattempted count survives roundtrip");
        require(again.state.name().equals("ENGINE_UNAVAILABLE") && !again.busy(),
                "unavailable receipt is stable across repeated process recovery");
    }
    static void optionalNotAttemptedCompatibility() throws Exception {
        // Pre-feature journal records never carried this optional field; do
        // not infer unattempted counts from existing failures or cancellation.
        for (String state : new String[]{"DONE", "CANCELED", "INTERRUPTED", "WAITING_INSTALLER"}) {
            simulateProcessDeath();
            OnboardingImportSession.Snapshot value = latest(stored("legacy-" + state, state, 3, 5, 6));
            counts(value, 3, 5, 6);
            require(notAttempted(value) == 0, "legacy journal defaults absent count to zero: " + state);
        }
        OnboardingImportSession.Snapshot oldConstructor = new OnboardingImportSession.Snapshot("old-constructor",
                OnboardingImportSession.State.DONE, 1, 2, 3);
        require(notAttempted(oldConstructor) == 0, "old snapshot constructor remains compatible");
        for (int input : new int[]{-1, 65, Integer.MAX_VALUE}) {
            simulateProcessDeath();
            Context value = stored("bounded", "ENGINE_UNAVAILABLE", 2, 1, 1);
            value.getSharedPreferences(JOURNAL, Context.MODE_PRIVATE).edit().putInt("not_attempted", input).commit();
            OnboardingImportSession.Snapshot result = latest(value);
            counts(result, 2, 1, 1);
            require(notAttempted(result) == (input < 0 ? 0 : 64), "clamp optional count to migration candidate bounds");
        }
        simulateProcessDeath();
        Context finalizing = stored("interrupted-finalize", "FINALIZING", 2, 1, 1);
        finalizing.getSharedPreferences(JOURNAL, Context.MODE_PRIVATE).edit().putInt("not_attempted", 4).commit();
        OnboardingImportSession.Snapshot interrupted = latest(finalizing);
        counts(interrupted, 2, 1, 1);
        require(interrupted.state == OnboardingImportSession.State.INTERRUPTED && !interrupted.busy(),
                "incomplete publication still recovers as interrupted");
        require(notAttempted(interrupted) == 4, "process-death conversion preserves known not-attempted count");
    }
    static void liveUnavailablePublication() throws Exception {
        Context context = new Context();
        simulateProcessDeath();
        current = new OnboardingImportSession("engine-stopped");
        currentIo = new ImportIo();
        current.staged(2, 5);
        require(current.record(current.claimNext(), true, false), "known success before global failure");
        require(current.record(current.claimNext(), false, true), "known duplicate before global failure");
        require(current.record(current.claimNext(), false, false), "known per-file failure before global failure");
        int unavailable = current.claimNext();
        boolean accepted = (Boolean) OnboardingImportSession.class.getDeclaredMethod("record",
                int.class, boolean.class, boolean.class, boolean.class).invoke(current, unavailable, false, false, true);
        require(accepted, "actual matching global-unavailable receipt accepted");
        OnboardingImportSession.Snapshot settled = current.snapshot();
        counts(settled, 1, 1, 3);
        require(notAttempted(settled) == 2, "current unvalidated file and one remaining file were never attempted");
        require(current.claimNext() == -1, "no more candidates admitted after global unavailability");
        require(persist(context, settled), "journal settled receipt before terminal cleanup");
        require(current.finish(), "global-unavailable receipt releases matching active ticket");
        OnboardingImportSession.Snapshot finalizing = latest(context);
        require(finalizing.state == OnboardingImportSession.State.FINALIZING && finalizing.busy(),
                "terminal result remains gated until cleanup and durable journal publication");
        counts(finalizing, 1, 1, 3);
        require(notAttempted(finalizing) == 2, "publication barrier retains known unattempted count");
        require(persist(context, current.snapshot()), "durably publish terminal engine receipt");
        terminalPublished = true;
        OnboardingImportSession.Snapshot terminal = latest(context);
        counts(terminal, 1, 1, 3);
        require(terminal.state.name().equals("ENGINE_UNAVAILABLE") && !terminal.busy(), "typed terminal result now retryable");
        require(notAttempted(terminal) == 2, "terminal unattempted count exact");
        simulateProcessDeath();
        OnboardingImportSession.Snapshot recoveredTerminal = latest(context);
        counts(recoveredTerminal, 1, 1, 3);
        require(recoveredTerminal.state.name().equals("ENGINE_UNAVAILABLE") && !recoveredTerminal.busy(),
                "global terminal receipt survives process death");
        require(notAttempted(recoveredTerminal) == 2, "recovery retains actual global unattempted count");
    }
    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "recovered-waiting": recoveredWaiting(); break;
            case "recovered-unavailable": recoveredUnavailable(); break;
            case "optional-not-attempted": optionalNotAttemptedCompatibility(); break;
            case "live-unavailable-publication": liveUnavailablePublication(); break;
            case "legacy-states": legacyStates(); break;
            case "live-waiting-late": liveWaitingAndLateSettlement(); break;
            default: throw new AssertionError(args[0]);
        }
    }
}
class Context {
    static final int MODE_PRIVATE = 0;
    private final Map<String, SharedPreferences> sections = new HashMap<>();
    SharedPreferences getSharedPreferences(String name, int mode) {
        return sections.computeIfAbsent(name, ignored -> new SharedPreferences());
    }
}
class SharedPreferences {
    final Map<String, Object> values = new HashMap<>();
    String getString(String key, String fallback) { return (String) values.getOrDefault(key, fallback); }
    int getInt(String key, int fallback) { return (Integer) values.getOrDefault(key, fallback); }
    Editor edit() { return new Editor(this); }
    static class Editor {
        final SharedPreferences owner;
        final Map<String, Object> pending = new HashMap<>();
        Editor(SharedPreferences owner) { this.owner = owner; }
        Editor putString(String key, String value) { pending.put(key, value); return this; }
        Editor putInt(String key, int value) { pending.put(key, value); return this; }
        boolean commit() { owner.values.putAll(pending); return true; }
    }
}
class PluginSinkGate {
    static boolean refuseFromPlugin(String method, boolean ignored) { return false; }
}
class FileLog { static void e(Object... ignored) {} }
class ImportIo { int cancels; void cancel() { cancels++; } }
