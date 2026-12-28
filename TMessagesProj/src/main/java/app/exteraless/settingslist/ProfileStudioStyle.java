package app.exteraless.settingslist;

/** Portable, validated appearance only. No account IDs, profile data or photos in presets. */
public final class ProfileStudioStyle {
    public static final int DEFAULT = 0;
    public static final int COVER_DEFAULT = 0, COVER_SOLID = 1, COVER_AURORA = 2, COVER_ORBIT = 3;
    public static final int ACCENT_COUNT = 7;
    public static final int[] PRESETS = {
            DEFAULT, pack(COVER_SOLID, 0, 0, true),
            pack(COVER_AURORA, 4, 2, false), pack(COVER_ORBIT, 2, 1, false),
            pack(COVER_AURORA, 5, 3, true)
    };
    private static final int[] ACCENTS = {0, 0xffb49bf0, 0xff75b3e8, 0xff69c6ac, 0xffdd8cb1, 0xffe6ae6e, 0xffa4c567};
    private ProfileStudioStyle() {}

    public static int pack(int cover, int accent, int position, boolean list) {
        if (cover < 0 || cover > COVER_ORBIT || accent < 0 || accent >= ACCENT_COUNT || position < 0 || position > 3) {
            throw new IllegalArgumentException("Invalid profile studio style");
        }
        return cover | accent << 2 | position << 5 | (list ? 128 : 0);
    }
    public static boolean valid(int value) {
        return value >= 0 && value <= 255 && ((value >> 2) & 7) < ACCENT_COUNT;
    }
    public static int resolve(int value) { return valid(value) ? value : DEFAULT; }
    public static int cover(int value) { return resolve(value) & 3; }
    public static int accent(int value) { return (resolve(value) >> 2) & 7; }
    /** 0 inherits the shared app position; 1, 2, 3 select physical left, center, right. */
    public static int position(int value) { return (resolve(value) >> 5) & 3; }
    public static boolean list(int value) { return (resolve(value) & 128) != 0; }
    public static int accentSeed(int value) { return ACCENTS[accent(value)]; }
    public static int withCover(int value, int cover) { return pack(cover, accent(value), position(value), list(value)); }
    public static int withAccent(int value, int accent) { return pack(cover(value), accent, position(value), list(value)); }
    public static int withPosition(int value, int position) { return pack(cover(value), accent(value), position, list(value)); }
    public static int withList(int value, boolean list) { return pack(cover(value), accent(value), position(value), list); }
    public static int effectivePosition(int value, int inherited) {
        int position = position(value);
        return position == 0 ? inherited : position - 1;
    }
    public static String exportCode(int value) {
        if (!valid(value)) throw new IllegalArgumentException("Invalid style");
        return "MLP1-" + Integer.toHexString(value | 256).substring(1).toUpperCase(java.util.Locale.ROOT);
    }
    /** -1 is invalid, with no silent fallback that would overwrite a person's draft. */
    public static int importCode(String code) {
        if (code == null || !code.trim().matches("(?i)MLP1-[0-9a-f]{2}")) return -1;
        int value = Integer.parseInt(code.trim().substring(5), 16);
        return valid(value) ? value : -1;
    }
    public static String preferenceKey(long owner, long peer) {
        if (owner <= 0 || peer == 0) throw new IllegalArgumentException("Missing profile identity");
        return "materialless_profile_studio_v1_" + owner + "_" + peer;
    }
}
