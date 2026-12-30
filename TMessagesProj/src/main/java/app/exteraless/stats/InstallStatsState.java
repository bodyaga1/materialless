package app.exteraless.stats;

/** Local, installation-scoped state. All transitions are guarded by the caller's lock. */
final class InstallStatsState {
    static final long DAY = 24 * 60 * 60 * 1000L;
    static final long RETRY = 30 * 60 * 1000L;
    final int consent;
    static final int PROMPT_VERSION = 2;
    final int promptVersion;
    final String id;
    final long success, attempt;

    InstallStatsState(int consent, int promptVersion, String id, long success, long attempt) {
        this.consent = consent;
        this.promptVersion = promptVersion;
        this.id = id;
        this.success = success;
        this.attempt = attempt;
    }

    static InstallStatsState fresh() {
        return new InstallStatsState(-1, 0, null, 0, 0);
    }

    boolean pending() {
        return consent == 0 && id != null;
    }

    boolean needsConsentPrompt() {
        return promptVersion < PROMPT_VERSION && !pending();
    }

    private InstallStatsState recordChoice() {
        return promptVersion >= PROMPT_VERSION ? this :
                new InstallStatsState(consent, PROMPT_VERSION, id, success, attempt);
    }

    InstallStatsState grant(String newId) {
        if (pending()) return this;
        return consent == 1 ? recordChoice() : new InstallStatsState(1, PROMPT_VERSION, newId, 0, 0);
    }

    InstallStatsState decline() {
        return revoked().recordChoice();
    }

    // Recover a previous durable revocation barrier without inventing a new choice.
    InstallStatsState revoked() {
        return consent == 0 ? this : new InstallStatsState(0, promptVersion, id, 0, 0);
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
        return new InstallStatsState(consent, promptVersion, id, success, now);
    }

    InstallStatsState complete(boolean deletion, String requestId, long now) {
        if (id == null || !id.equals(requestId)) return this;
        if (deletion && pending()) return new InstallStatsState(0, promptVersion, null, 0, 0);
        if (!deletion && consent == 1) return new InstallStatsState(1, promptVersion, id, now, attempt);
        return this;
    }
}
