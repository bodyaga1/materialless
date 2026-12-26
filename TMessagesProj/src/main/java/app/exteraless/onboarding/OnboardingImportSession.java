package app.exteraless.onboarding;

/**
 * Process-local, view-independent migration state. Only one candidate can be
 * handed to the engine at once; a stop request never invalidates its source.
 * Counts are known outcomes, not a promise about an interrupted install.
 */
final class OnboardingImportSession {
    enum State {
        COPYING, INSTALLING, STOPPING, WAITING_INSTALLER, FINALIZING, DONE, CANCELED, INTERRUPTED, ENGINE_UNAVAILABLE;

        boolean busy() {
            return this == COPYING || this == INSTALLING || this == STOPPING || this == WAITING_INSTALLER || this == FINALIZING;
        }
    }

    static final class Snapshot {
        final String id;
        final State state;
        final int imported, skipped, failed, notAttempted;

        Snapshot(String id, State state, int imported, int skipped, int failed) {
            this(id, state, imported, skipped, failed, 0);
        }

        Snapshot(String id, State state, int imported, int skipped, int failed, int notAttempted) {
            this.id = id;
            this.state = state;
            this.imported = imported;
            this.skipped = skipped;
            this.failed = failed;
            this.notAttempted = notAttempted;
        }

        boolean busy() { return state.busy(); }

        Snapshot afterProcessDeath() {
            return busy() ? new Snapshot(id, State.INTERRUPTED, imported, skipped, failed, notAttempted) : this;
        }
    }

    private final String id;
    private State state = State.COPYING;
    private int imported, skipped, failed, notAttempted;
    private boolean staged, engineUnavailable;
    private int total, next, active = -1;

    OnboardingImportSession(String id) { this.id = id; }

    synchronized Snapshot snapshot() {
        return new Snapshot(id, state, imported, skipped, failed, notAttempted);
    }

    synchronized boolean mayCopy() { return state == State.COPYING; }

    synchronized boolean stop() {
        if (!state.busy() || state == State.STOPPING || state == State.WAITING_INSTALLER || state == State.FINALIZING) return false;
        state = State.STOPPING;
        return true;
    }

    synchronized void staged(int invalid, int candidates) {
        if (staged || !state.busy()) return;
        staged = true;
        failed += invalid;
        total = candidates;
        if (state == State.COPYING) state = State.INSTALLING;
    }

    synchronized int claimNext() {
        if (state != State.INSTALLING || active != -1 || next >= total) return -1;
        active = next++;
        return active;
    }

    /** Stop admitting files without claiming a result for the currently owned source. */
    synchronized boolean waitForInstaller(int ticket) {
        if (ticket < 0 || ticket != active || (state != State.INSTALLING && state != State.STOPPING)) return false;
        state = State.WAITING_INSTALLER;
        return true;
    }

    synchronized boolean record(int ticket, boolean ok, boolean duplicate) {
        return record(ticket, ok, duplicate, false);
    }

    /** Engine startup failure means the admitted file was not actually checked.
     * Stop further admissions without misclassifying it or any remaining files. */
    synchronized boolean record(int ticket, boolean ok, boolean duplicate, boolean engineUnavailable) {
        if (ticket < 0 || ticket != active || !state.busy()) return false;
        active = -1;
        if (ok) imported++;
        else if (duplicate) skipped++;
        else if (engineUnavailable) {
            this.engineUnavailable = true;
            // next already includes the admitted but unvalidated candidate.
            notAttempted = total - next + 1;
            // The actual receipt released the last source. Only journal/cleanup remain.
            state = State.FINALIZING;
        } else failed++;
        return true;
    }

    synchronized boolean finish() {
        if (!staged || active != -1 || !state.busy()) return false;
        if (state == State.INSTALLING && next < total) return false;
        state = engineUnavailable ? State.ENGINE_UNAVAILABLE
                : state == State.STOPPING || state == State.WAITING_INSTALLER ? State.CANCELED : State.DONE;
        return true;
    }
}
