package app.exteraless.camera;

/**
 * Behaviour of the optional iOS-inspired recorder, independently implemented for Android.
 * Reference: Telegram-iOS 13.5, VideoMessageCameraScreen.swift and RecordingProgressView.swift,
 * commit 4334a025cfdfcbf10ed5d98d5f07914797e7c19f.
 */
public final class RoundRecorderStyle {
    public static final String KEY = "round_recorder_style";
    public static final int MATERIAL = 0;
    public static final int IOS = 1;
    public static final int IOS_PREVIEW_MAX_DP = 369;
    public static final int IOS_PINCH_HOLD_MS = 500;
    public static final int IOS_FLIP_INTERVAL_MS = 1000;

    private RoundRecorderStyle() {}

    public static int normalize(int value) { return value == IOS ? IOS : MATERIAL; }

    /** Short successful pinches keep the selected zoom; long gestures or cancel reset. */
    public static boolean keepZoom(long elapsedMs, boolean cancelled) {
        return !cancelled && elapsedMs >= 0 && elapsedMs <= IOS_PINCH_HOLD_MS;
    }

    /** iOS pinch scaling is relative to the zoom at gesture start, not a fresh 1x. */
    public static float relativeZoom(float initialRatio, float scale, float minRatio, float maxRatio) {
        if (!Float.isFinite(scale) || scale <= 0f || !Float.isFinite(initialRatio)) return initialRatio;
        return Math.max(minRatio, Math.min(maxRatio, initialRatio * scale));
    }

    /** Transparent corners do not own text input, trash or send gestures. */
    public static boolean insideCircle(float x, float y, float width, float height) {
        float radius = Math.min(width, height) * .5f;
        if (radius <= 0f) return false;
        float dx = x - width * .5f;
        float dy = y - height * .5f;
        return dx * dx + dy * dy <= radius * radius;
    }

    public static boolean canRestoreSegment(boolean starting, long retainedDurationMs, boolean writerAvailable) {
        return starting && retainedDurationMs > 0L && writerAvailable;
    }
}
