package app.exteraless.stats;

/** Local, installation-scoped state. All transitions are guarded by the caller's lock. */
final class InstallStatsState {
    static final long DAY = 24 * 60 * 60 * 1000L;
    static final long RETRY = 30 * 60 * 1000L;
    final int consent;
    final boolean prompted;
    final String id;
    final long success, attempt;

    InstallStatsState(int consent, boolean prompted, String id, long success, long attempt) {
        this.consent = consent;
        this.prompted = prompted;
        this.id = id;
        this.success = success;
        this.attempt = attempt;
    }

    static InstallStatsState fresh() {
        return new InstallStatsState(-1, false, null, 0, 0);
    }

    boolean pending() {
        return consent == 0 && id != null;
    }

    InstallStatsState prompt() {
        return new InstallStatsState(consent, true, id, success, attempt);
    }

    InstallStatsState grant(String newId) {
        if (pending()) return this;
        return consent == 1 ? this : new InstallStatsState(1, true, newId, 0, 0);
    }

    InstallStatsState decline() {
        return consent == 0 ? this : new InstallStatsState(0, true, id, 0, 0);
    }

    boolean eligible(long now, boolean foreground) {
        if (!foreground || id == null) return false;
        if (consent != 1 && !pending()) return false;
        return elapsed(attempt, now, RETRY)
                && (pending() || elapsed(success, now, DAY));
    }

    private static boolean elapsed(long from, long now, long interval) {
        return from == 0 || (now >= from && now - from >= interval);
    }

    InstallStatsState attempted(long now) {
        return new InstallStatsState(consent, prompted, id, success, now);
    }

    InstallStatsState complete(boolean deletion, String requestId, long now) {
        if (id == null || !id.equals(requestId)) return this;
        if (deletion && pending()) return new InstallStatsState(0, true, null, 0, 0);
        if (!deletion && consent == 1) return new InstallStatsState(1, true, id, now, attempt);
        return this;
    }
}
