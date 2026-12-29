package app.exteraless.settingslist;

/** Portable, validated appearance only. No account IDs, profile data or photos in presets. */
public final class ProfileStudioStyle {
    public static final int DEFAULT = 0;
    public static final int COVER_DEFAULT = 0, COVER_SOLID = 1, COVER_AURORA = 2, COVER_ORBIT = 3;
    public static final int COVER_LIVE_AURORA = 4, COVER_STARS = 5, COVER_SNOW = 6, COVER_IRIDESCENT = 7;
    public static final int COVER_COUNT = 8, ACCENT_COUNT = 7;
    // Keep every v1 preference intact. A zero extension bit restores ornaments on personalized covers.
    private static final int HIDE_WITH_PROFILE_CUSTOMIZATION = 1 << 8;
    private static final int ORIGINAL_MASK = HIDE_WITH_PROFILE_CUSTOMIZATION - 1;
    // Keep legacy packed codes byte-for-byte; bit 9 remains reserved.
    private static final int LIVE_COVER = 1 << 10;
    // Secondary live cover: 0 means no overlay, 1..4 correspond to live covers 4..7.
    private static final int SECONDARY_SHIFT = 11;
    private static final int SECONDARY_MASK = 7 << SECONDARY_SHIFT;
    private static final int APPEARANCE_MASK = ORIGINAL_MASK | LIVE_COVER | SECONDARY_MASK;
    private static final int STYLE_MASK = APPEARANCE_MASK | HIDE_WITH_PROFILE_CUSTOMIZATION;
    public static final int[] PRESETS = {
            DEFAULT, pack(COVER_SOLID, 0, 0, true),
            pack(COVER_AURORA, 4, 2, false), pack(COVER_ORBIT, 2, 1, false),
            pack(COVER_AURORA, 5, 3, true)
    };
    private static final int[] ACCENTS = {0, 0xffb49bf0, 0xff75b3e8, 0xff69c6ac, 0xffdd8cb1, 0xffe6ae6e, 0xffa4c567};
    private ProfileStudioStyle() {}

    public static int pack(int cover, int accent, int position, boolean list) {
        return pack(cover, accent, position, list, true);
    }

    public static int pack(int cover, int accent, int position, boolean list, boolean showWithProfileCustomization) {
        if (cover < 0 || cover >= COVER_COUNT || accent < 0 || accent >= ACCENT_COUNT || position < 0 || position > 3) {
            throw new IllegalArgumentException("Invalid profile studio style");
        }
        return (cover & 3) | (cover >= COVER_LIVE_AURORA ? LIVE_COVER : 0) | accent << 2 | position << 5 | (list ? 128 : 0)
                | (showWithProfileCustomization ? 0 : HIDE_WITH_PROFILE_CUSTOMIZATION);
    }
    public static boolean valid(int value) {
        int secondary = (value & SECONDARY_MASK) >> SECONDARY_SHIFT;
        return value >= 0 && (value & ~STYLE_MASK) == 0
                && ((value >> 2) & 7) < ACCENT_COUNT
                && (secondary == 0 || (value & LIVE_COVER) != 0 && secondary <= 4
                        && secondary - 1 != (value & 3));
    }
    public static int resolve(int value) { return valid(value) ? value : DEFAULT; }
    public static int cover(int value) {
        int resolved = resolve(value);
        return (resolved & 3) + ((resolved & LIVE_COVER) == 0 ? 0 : 4);
    }
    public static boolean isLive(int cover) { return cover >= COVER_LIVE_AURORA && cover < COVER_COUNT; }
    /** The second live decoration, or COVER_DEFAULT when no second decoration is selected. */
    public static int secondCover(int value) {
        int secondary = (resolve(value) & SECONDARY_MASK) >> SECONDARY_SHIFT;
        return secondary == 0 ? COVER_DEFAULT : COVER_LIVE_AURORA + secondary - 1;
    }
    public static boolean hasCover(int value, int cover) {
        return cover(value) == cover || isLive(cover) && secondCover(value) == cover;
    }
    /** Toggle one live decoration; a third selection is declined until a slot is freed. */
    public static int toggleLiveCover(int value, int cover) {
        value = resolve(value);
        if (!isLive(cover)) return value;
        int primary = cover(value), secondary = secondCover(value);
        if (!isLive(primary)) return withCover(value, cover);
        if (primary == cover) return withCover(value, secondary);
        if (secondary == cover) return value & ~SECONDARY_MASK;
        if (secondary != COVER_DEFAULT) return value;
        return value | ((cover - COVER_LIVE_AURORA + 1) << SECONDARY_SHIFT);
    }
    public static int accent(int value) { return (resolve(value) >> 2) & 7; }
    /** 0 inherits the shared app position; 1, 2, 3 select physical left, center, right. */
    public static int position(int value) { return (resolve(value) >> 5) & 3; }
    public static boolean list(int value) { return (resolve(value) & 128) != 0; }
    public static int accentSeed(int value) { return ACCENTS[accent(value)]; }
    public static boolean showWithProfileCustomization(int value) {
        return (resolve(value) & HIDE_WITH_PROFILE_CUSTOMIZATION) == 0;
    }
    public static int withProfileCustomization(int value, boolean show) {
        return (resolve(value) & APPEARANCE_MASK) | (show ? 0 : HIDE_WITH_PROFILE_CUSTOMIZATION);
    }
    /** Presets change cover, palette, position and cards, not the independent ornament preference. */
    public static int presetAppearance(int value) { return resolve(value) & APPEARANCE_MASK; }
    public static int withPreset(int value, int preset) {
        return withProfileCustomization(preset, showWithProfileCustomization(value));
    }
    public static int withCover(int value, int cover) {
        return pack(cover, accent(value), position(value), list(value), showWithProfileCustomization(value));
    }
    public static int withAccent(int value, int accent) {
        return pack(cover(value), accent, position(value), list(value), showWithProfileCustomization(value)) | (resolve(value) & SECONDARY_MASK);
    }
    public static int withPosition(int value, int position) {
        return pack(cover(value), accent(value), position, list(value), showWithProfileCustomization(value)) | (resolve(value) & SECONDARY_MASK);
    }
    public static int withList(int value, boolean list) {
        return pack(cover(value), accent(value), position(value), list, showWithProfileCustomization(value)) | (resolve(value) & SECONDARY_MASK);
    }
    public static int effectivePosition(int value, int inherited) {
        int position = position(value);
        return position == 0 ? inherited : position - 1;
    }
    public static String exportCode(int value) {
        if (!valid(value)) throw new IllegalArgumentException("Invalid style");
        return String.format(java.util.Locale.ROOT, secondCover(value) == COVER_DEFAULT ? "MLP3-%03X" : "MLP4-%04X", value);
    }
    /** -1 is invalid, with no silent fallback that would overwrite a person's draft. */
    public static int importCode(String code) {
        if (code == null) return -1;
        String trimmed = code.trim();
        if (!trimmed.matches("(?i)(MLP1-[0-9a-f]{2}|MLP3-[0-9a-f]{3}|MLP4-[0-9a-f]{4})")) return -1;
        int value = Integer.parseInt(trimmed.substring(5), 16);
        boolean dual = trimmed.regionMatches(true, 0, "MLP4-", 0, 5);
        return valid(value) && dual == (secondCover(value) != COVER_DEFAULT) ? value : -1;
    }
    public static String preferenceKey(long owner, long peer) {
        if (owner <= 0 || peer == 0) throw new IllegalArgumentException("Missing profile identity");
        return "materialless_profile_studio_v1_" + owner + "_" + peer;
    }
}
