package app.exteraless.camera;

import app.exteraless.features.BuiltInFeatures;
import java.util.ArrayList;
import java.util.List;

/** Preferences are snapshotted for the entire recording, including paused previews. */
public final class LongRoundConfig {
    public static final String ENABLED = "long_round_enabled";
    public static final String MINUTES = "long_round_minutes";
    public static final String SECONDS = "long_round_seconds";
    public static final String RING = "long_round_ring";
    public static final String PROGRESS = "long_round_progress";
    public static final int SAFETY_MINUTES = 30;
    public static final int[] MINUTE_CHOICES = {1, 3, 5, 10, 15, 30, 0};
    public static final int[] SECOND_CHOICES = {10, 15, 30, 45, 59};

    private LongRoundConfig() {}
    public static boolean enabled() { return readBool(ENABLED, false); }
    public static boolean ring() { return readBool(RING, true); }
    public static boolean progress() { return readBool(PROGRESS, true); }
    public static int minutes() { return choice(MINUTES, MINUTE_CHOICES, 5); }
    public static int seconds() { return choice(SECONDS, SECOND_CHOICES, 59); }
    private static boolean readBool(String key, boolean def) {
        try { return BuiltInFeatures.bool(key, def); } catch (ClassCastException e) { return def; }
    }
    private static int choice(String key, int[] choices, int def) {
        try {
            int value = BuiltInFeatures.integer(key, def);
            for (int candidate : choices) if (value == candidate) return value;
        } catch (ClassCastException ignored) {}
        return def;
    }
    public static final class Session {
        public final boolean enabled, ring, progress;
        public final long limitMs, partMs;
        private Session(boolean enabled, long limitMs, long partMs, boolean ring, boolean progress) {
            this.enabled = enabled;
            this.limitMs = limitMs;
            this.partMs = partMs;
            this.ring = ring;
            this.progress = progress;
        }
        public boolean needsSplit(long durationMs, long startMs, long endMs) {
            return enabled && (endMs < 0 ? durationMs : endMs) - Math.max(0, startMs) > partMs;
        }
        public float ringFraction(long durationMs) {
            long t = Math.max(0, Math.min(durationMs, limitMs));
            if (!enabled || !ring) return Math.min(1f, t / (float) limitMs);
            return t == limitMs && t % partMs == 0 ? 1f : (t % partMs) / (float) partMs;
        }
        public int partNumber(long durationMs) {
            return 1 + (int)(Math.min(Math.max(0, durationMs), limitMs - 1) / partMs);
        }
    }
    public static Session standard() { return new Session(false, 60_000L, 59_000L, false, false); }
    public static Session snapshot(boolean allowed) {
        if (!allowed || !enabled()) return standard();
        int minutes = minutes();
        return new Session(true, 60_000L * (minutes == 0 ? SAFETY_MINUTES : minutes),
                1000L * seconds(), ring(), progress());
    }

    /** Partition a selected range without gaps or overlap; avoid an unplayably short final piece. */
    public static List<long[]> ranges(long start, long end, long partMs) {
        if (start < 0 || end <= start || end - start > SAFETY_MINUTES * 60_000L + 1000L
                || partMs < 10_000 || partMs > 59_000) throw new IllegalArgumentException("Invalid round video range");
        ArrayList<long[]> ranges = new ArrayList<>();
        long pos = start;
        while (pos < end) {
            long next = Math.min(end, pos + partMs);
            long remainder = end - next;
            if (remainder > 0 && remainder < 1000) next -= 1000 - remainder;
            ranges.add(new long[]{pos, next});
            pos = next;
        }
        return ranges;
    }
}
