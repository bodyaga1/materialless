package app.exteraless.settingslist;

/** Local avatar framing. Pan is a signed percentage of the available image overscan. */
public record AvatarPhotoCropValues(int zoomPercent, int horizontalPercent, int verticalPercent) {
    public static final String KEY = "profile_avatar_photo_crop";
    public static final int MIN_ZOOM = 100;
    public static final int MAX_ZOOM = 300;
    public static final int PAN_LIMIT = 100;
    private static final int PAN_STEPS = PAN_LIMIT * 2 + 1;
    private static final int ZOOM_STRIDE = PAN_STEPS * PAN_STEPS;
    public static final int DEFAULT_PREFERENCE = PAN_LIMIT * (PAN_STEPS + 1);
    public static final int MAX_PREFERENCE = (MAX_ZOOM - MIN_ZOOM + 1) * ZOOM_STRIDE - 1;
    public static final AvatarPhotoCropValues DEFAULT = new AvatarPhotoCropValues(MIN_ZOOM, 0, 0);

    public AvatarPhotoCropValues {
        zoomPercent = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoomPercent));
        horizontalPercent = zoomPercent == MIN_ZOOM ? 0 : clampPan(horizontalPercent);
        verticalPercent = zoomPercent == MIN_ZOOM ? 0 : clampPan(verticalPercent);
    }

    public static boolean validPreference(int value) {
        return value >= 0 && value <= MAX_PREFERENCE;
    }

    public static AvatarPhotoCropValues decode(int value) {
        if (!validPreference(value)) return DEFAULT;
        return new AvatarPhotoCropValues(MIN_ZOOM + value / ZOOM_STRIDE,
                value / PAN_STEPS % PAN_STEPS - PAN_LIMIT, value % PAN_STEPS - PAN_LIMIT);
    }

    public int encode() {
        return (zoomPercent - MIN_ZOOM) * ZOOM_STRIDE
                + (horizontalPercent + PAN_LIMIT) * PAN_STEPS + verticalPercent + PAN_LIMIT;
    }

    public float scale(float strength) {
        return 1f + ((zoomPercent - MIN_ZOOM) / 100f) * (Float.isNaN(strength)
                ? 0f : Math.max(0f, Math.min(1f, strength)));
    }

    public float shiftX(float width, float strength) {
        return shift(width, scale(strength), horizontalPercent);
    }

    public float shiftY(float height, float strength) {
        return shift(height, scale(strength), verticalPercent);
    }

    private static float shift(float size, float scale, int pan) {
        return .5f * size * (scale - 1f) * pan / PAN_LIMIT;
    }

    /** Move the photo point under the initial focus to the new focus, then clamp to the mask. */
    public AvatarPhotoCropValues gesture(int zoom, float width, float height,
                                       float fromX, float fromY, float toX, float toY) {
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
        if (zoom == MIN_ZOOM) return DEFAULT;
        float ratio = zoom / (float) zoomPercent;
        return new AvatarPhotoCropValues(zoom,
                followFocus(width, fromX, toX, shiftX(width, 1f), ratio, zoom),
                followFocus(height, fromY, toY, shiftY(height, 1f), ratio, zoom));
    }

    private static int followFocus(float size, float from, float to, float oldShift, float ratio, int zoom) {
        float center = size / 2f;
        float maxShift = center * ((zoom - MIN_ZOOM) / 100f);
        if (!(maxShift > 0) || Float.isInfinite(maxShift)) return 0;
        float shift = to - center - (from - center - oldShift) * ratio;
        return clampPan(Math.round(shift / maxShift * PAN_LIMIT));
    }

    private static int clampPan(int pan) {
        return Math.max(-PAN_LIMIT, Math.min(PAN_LIMIT, pan));
    }
}
