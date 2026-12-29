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
    // An eight-bit set is used for combinations not representable by the old formats.
    // The old primary/secondary bits must be zero in this format.
    private static final int LAYERS_SHIFT = 14;
    private static final int LAYERS_MASK = 0xff << LAYERS_SHIFT;
    private static final int COVER_FIELDS = 3 | LIVE_COVER | SECONDARY_MASK | LAYERS_MASK;
    private static final int APPEARANCE_MASK = ORIGINAL_MASK | LIVE_COVER | SECONDARY_MASK | LAYERS_MASK;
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
        int layers = (value & LAYERS_MASK) >>> LAYERS_SHIFT;
        return value >= 0 && (value & ~STYLE_MASK) == 0
                && ((value >> 2) & 7) < ACCENT_COUNT
                && (layers != 0
                    ? Integer.bitCount(layers) >= 2 && (value & (3 | LIVE_COVER | SECONDARY_MASK)) == 0
                    : secondary == 0 || (value & LIVE_COVER) != 0 && secondary <= 4
                        && secondary - 1 != (value & 3));
    }
    public static int resolve(int value) { return valid(value) ? value : DEFAULT; }
    /** Primary legacy cover, or the first selected cover in a multi-layer style. */
    public static int cover(int value) {
        int resolved = resolve(value);
        int layers = (resolved & LAYERS_MASK) >>> LAYERS_SHIFT;
        if (layers != 0) return Integer.numberOfTrailingZeros(layers);
        return (resolved & 3) + ((resolved & LIVE_COVER) == 0 ? 0 : 4);
    }
    public static boolean isLive(int cover) { return cover >= COVER_LIVE_AURORA && cover < COVER_COUNT; }
    /** The second live decoration in the original two-live format. */
    public static int secondCover(int value) {
        int secondary = (resolve(value) & SECONDARY_MASK) >> SECONDARY_SHIFT;
        return secondary == 0 ? COVER_DEFAULT : COVER_LIVE_AURORA + secondary - 1;
    }
    public static int coverMask(int value) {
        int resolved = resolve(value);
        int layers = (resolved & LAYERS_MASK) >>> LAYERS_SHIFT;
        if (layers != 0) return layers;
        int mask = 1 << cover(resolved), secondary = secondCover(resolved);
        return secondary == COVER_DEFAULT ? mask : mask | (1 << secondary);
    }
    public static boolean hasCover(int value, int cover) {
        return cover >= 0 && cover < COVER_COUNT && (coverMask(value) & (1 << cover)) != 0;
    }
    public static boolean hasLiveCover(int value) { return (coverMask(value) & 0xf0) != 0; }
    public static boolean hasOrnaments(int value) {
        return (coverMask(value) & ((1 << COVER_DEFAULT) | (1 << COVER_ORBIT))) != 0;
    }
    /** Keep one background selected; removing the final decoration returns to Material. */
    public static int toggleCover(int value, int cover) {
        value = resolve(value);
        if (cover < 0 || cover >= COVER_COUNT) return value;
        int mask = coverMask(value) ^ (1 << cover);
        if (mask == 0) return withCover(value, COVER_DEFAULT);
        if (Integer.bitCount(mask) == 1) return withCover(value, Integer.numberOfTrailingZeros(mask));
        if (Integer.bitCount(mask) == 2 && (mask & 0xf) == 0) {
            // Preserve the old ordered pair representation where possible, so old
            // MLP4 exports are still accepted by previous compatible releases.
            int first = cover(value);
            if ((mask & (1 << first)) == 0) first = Integer.numberOfTrailingZeros(mask);
            int second = Integer.numberOfTrailingZeros(mask & ~(1 << first));
            return withCover(value, first) | ((second - COVER_LIVE_AURORA + 1) << SECONDARY_SHIFT);
        }
        return (value & ~COVER_FIELDS) | (mask << LAYERS_SHIFT);
    }
    public static int toggleLiveCover(int value, int cover) {
        return isLive(cover) ? toggleCover(value, cover) : resolve(value);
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
        return (pack(COVER_DEFAULT, accent, position(value), list(value), showWithProfileCustomization(value)) & ~COVER_FIELDS) | (resolve(value) & COVER_FIELDS);
    }
    public static int withPosition(int value, int position) {
        return (pack(COVER_DEFAULT, accent(value), position, list(value), showWithProfileCustomization(value)) & ~COVER_FIELDS) | (resolve(value) & COVER_FIELDS);
    }
    public static int withList(int value, boolean list) {
        return (pack(COVER_DEFAULT, accent(value), position(value), list, showWithProfileCustomization(value)) & ~COVER_FIELDS) | (resolve(value) & COVER_FIELDS);
    }
    public static int effectivePosition(int value, int inherited) {
        int position = position(value);
        return position == 0 ? inherited : position - 1;
    }
    public static String exportCode(int value) {
        if (!valid(value)) throw new IllegalArgumentException("Invalid style");
        return String.format(java.util.Locale.ROOT, (value & LAYERS_MASK) != 0 ? "MLP5-%06X" : secondCover(value) == COVER_DEFAULT ? "MLP3-%03X" : "MLP4-%04X", value);
    }
    /** -1 is invalid, with no silent fallback that would overwrite a person's draft. */
    public static int importCode(String code) {
        if (code == null) return -1;
        String trimmed = code.trim();
        if (!trimmed.matches("(?i)(MLP1-[0-9a-f]{2}|MLP3-[0-9a-f]{3}|MLP4-[0-9a-f]{4}|MLP5-[0-9a-f]{6})")) return -1;
        int value = Integer.parseInt(trimmed.substring(5), 16);
        boolean dual = trimmed.regionMatches(true, 0, "MLP4-", 0, 5);
        boolean layered = trimmed.regionMatches(true, 0, "MLP5-", 0, 5);
        return valid(value) && dual == (secondCover(value) != COVER_DEFAULT)
                && layered == ((value & LAYERS_MASK) != 0) ? value : -1;
    }
    public static String preferenceKey(long owner, long peer) {
        if (owner <= 0 || peer == 0) throw new IllegalArgumentException("Missing profile identity");
        return "materialless_profile_studio_v1_" + owner + "_" + peer;
    }
}
