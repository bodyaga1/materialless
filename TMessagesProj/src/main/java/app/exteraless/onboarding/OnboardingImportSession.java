package app.exteraless.onboarding;

/**
 * Process-local, view-independent migration state. Only one candidate can be
 * handed to the engine at once; a stop request never invalidates its source.
 * Counts are known outcomes, not a promise about an interrupted install.
 */
final class OnboardingImportSession {
    enum State {
        COPYING, INSTALLING, STOPPING, FINALIZING, DONE, CANCELED, INTERRUPTED;

        boolean busy() {
            return this == COPYING || this == INSTALLING || this == STOPPING || this == FINALIZING;
        }
    }

    static final class Snapshot {
        final String id;
        final State state;
        final int imported, skipped, failed;

        Snapshot(String id, State state, int imported, int skipped, int failed) {
            this.id = id;
            this.state = state;
            this.imported = imported;
            this.skipped = skipped;
            this.failed = failed;
        }

        boolean busy() { return state.busy(); }

        Snapshot afterProcessDeath() {
            return busy() ? new Snapshot(id, State.INTERRUPTED, imported, skipped, failed) : this;
        }
    }

    private final String id;
    private State state = State.COPYING;
    private int imported, skipped, failed;
    private boolean staged;
    private int total, next, active = -1;

    OnboardingImportSession(String id) { this.id = id; }

    synchronized Snapshot snapshot() {
        return new Snapshot(id, state, imported, skipped, failed);
    }

    synchronized boolean mayCopy() { return state == State.COPYING; }

    synchronized boolean stop() {
        if (!state.busy() || state == State.STOPPING) return false;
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

    synchronized boolean record(int ticket, boolean ok, boolean duplicate) {
        if (ticket < 0 || ticket != active || !state.busy()) return false;
        active = -1;
        if (ok) imported++;
        else if (duplicate) skipped++;
        else failed++;
        return true;
    }

    synchronized boolean finish() {
        if (!staged || active != -1 || !state.busy()) return false;
        if (state == State.INSTALLING && next < total) return false;
        state = state == State.STOPPING ? State.CANCELED : State.DONE;
        return true;
    }
}
