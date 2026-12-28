package app.exteraless.settingslist;

/** One typed preference keeps the complete appearance atomic across apply/backup/restore. */
public final class AvatarFrameValues {
    public static final String KEY = "profile_avatar_frame";
    public static final int SINGLE = 0, DOUBLE = 1, NONE = 2;
    public static final int MIN_HALF_DP = 2, MAX_HALF_DP = 10;
    public static final int STANDARD = 0, THEME = 1;

    private static final int CUSTOM = 0x1000000;
    private static final int COLOR_MASK = 0x1ffffff;
    private static final int WIDTH_SHIFT = 25;
    private static final int MODE_SHIFT = 29;
    // The full stroke is clipped to the avatar, so 5 units appear as a 2.5dp solid line.
    public static final int DEFAULT = 5 << WIDTH_SHIFT;

    private AvatarFrameValues() {}

    public static boolean validPreference(int value) {
        return value >= 0 && validFields(value >>> MODE_SHIFT, (value >>> WIDTH_SHIFT) & 15, value & COLOR_MASK);
    }

    private static boolean validFields(int mode, int halfDp, int color) {
        return mode >= SINGLE && mode <= NONE && halfDp >= MIN_HALF_DP && halfDp <= MAX_HALF_DP
                && (color == STANDARD || color == THEME || color >= CUSTOM && color <= COLOR_MASK);
    }

    public static int resolve(int value) {
        return validPreference(value) ? value : DEFAULT;
    }

    public static int of(int mode, int halfDp, int color) {
        return validFields(mode, halfDp, color)
                ? mode << MODE_SHIFT | halfDp << WIDTH_SHIFT | color
                : DEFAULT;
    }

    public static int mode(int value) {
        return resolve(value) >>> MODE_SHIFT;
    }

    public static int halfDp(int value) {
        return (resolve(value) >>> WIDTH_SHIFT) & 15;
    }

    public static int colorSpec(int value) {
        return resolve(value) & COLOR_MASK;
    }

    public static int withMode(int value, int mode) {
        return of(mode, halfDp(value), colorSpec(value));
    }

    public static int withHalfDp(int value, int halfDp) {
        return of(mode(value), halfDp, colorSpec(value));
    }

    public static int withColorSpec(int value, int color) {
        return of(mode(value), halfDp(value), color);
    }

    public static int customColor(int argb) {
        return CUSTOM | argb & 0x00ffffff;
    }

    public static boolean isCustomColor(int colorSpec) {
        return colorSpec >= CUSTOM && colorSpec <= COLOR_MASK;
    }

    public static int color(int value, int themeAccent) {
        int spec = colorSpec(value);
        if (spec == STANDARD) return 0xffffffff;
        return 0xff000000 | (spec == THEME ? themeAccent : spec & 0x00ffffff);
    }
}
