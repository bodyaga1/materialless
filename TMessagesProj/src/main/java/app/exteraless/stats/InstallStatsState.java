package app.exteraless.stats;

import java.io.File;
import java.io.IOException;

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

    boolean needsConsentPrompt(File marker) {
        return needsConsentPrompt() && !promptRecorded(marker);
    }

    /** The installation-only marker records that a choice was made, never what choice. */
    static File promptMarker(File directory) {
        return new File(directory, "active_installs.prompt_" + PROMPT_VERSION);
    }

    static boolean promptRecorded(File marker) {
        try {
            return marker.isFile();
        } catch (SecurityException ignored) {
            return false;
        }
    }

    static void rememberPromptChoice(File marker) {
        try {
            // Atomic creation of an empty file: no identifier, no account, no network.
            if (!promptRecorded(marker)) marker.createNewFile();
        } catch (IOException | SecurityException ignored) {
            // The same version is also recorded in the atomic consent state.
        }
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
        return nextDelay(now, foreground) == 0;
    }

    // Negative means no work is authorized. A finite delay always uses the
    // same timing rules as eligibility, including deletion's retry interval.
    long nextDelay(long now, boolean foreground) {
        if (!foreground || id == null || consent != 1 && !pending()) return -1;
        return Math.max(remaining(attempt, now, RETRY), pending() ? 0 : remaining(success, now, DAY));
    }

    private static long remaining(long from, long now, long interval) {
        return from == 0 ? 0 : now < from ? interval : Math.max(0, interval - (now - from));
    }

    // A user clock reset must not postpone retries until the old wall clock
    // date. Start a bounded interval without issuing an immediate extra call.
    InstallStatsState normalizeClock(long now) {
        return success <= now && attempt <= now ? this :
                new InstallStatsState(consent, promptVersion, id, Math.min(success, now), Math.min(attempt, now));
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
