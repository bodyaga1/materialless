package app.exteraless.settingslist;

import app.exteraless.features.AvatarShapeIds;

/** A reversible local edit. Foreign profiles can inherit the shared avatar appearance. */
public record ProfileStudioDraft(int style, int shape, int frame, AvatarPhotoCropValues crop, boolean palette) {
    public static final int INHERIT = -1;

    public ProfileStudioDraft(int style, int shape, int frame, AvatarPhotoCropValues crop) {
        this(style, shape, frame, crop, false);
    }

    public boolean valid(boolean self) {
        return ProfileStudioStyle.valid(style) && crop != null
                && (AvatarShapeIds.available(shape) || !self && shape == INHERIT)
                && (AvatarFrameValues.validPreference(frame) || !self && frame == INHERIT);
    }

    public int effectiveShape(int inherited) {
        return AvatarShapeIds.resolve(shape == INHERIT ? inherited : shape);
    }

    public int effectiveFrame(int inherited) {
        return AvatarFrameValues.resolve(frame == INHERIT ? inherited : frame);
    }

    /** A portable preset contains only rendering values, never identities or photo pixels. */
    public String exportCode() {
        if (!valid(false)) throw new IllegalStateException("Invalid profile studio draft");
        return String.format(java.util.Locale.ROOT, "%s-%02X-%08X-%06X",
                ProfileStudioStyle.exportCode(style), shape & 0xff, frame, crop.encode());
    }

    /** Legacy MLP1/MLP2 codes leave unspecified ornament preferences unchanged. */
    public static ProfileStudioDraft importCode(String code, ProfileStudioDraft previous, boolean self) {
        if (code == null || previous == null) return null;
        String trimmed = code.trim();
        int styleOnly = ProfileStudioStyle.importCode(trimmed);
        if (styleOnly >= 0) {
            if (trimmed.regionMatches(true, 0, "MLP1-", 0, 5)) {
                styleOnly = ProfileStudioStyle.withProfileCustomization(styleOnly,
                        ProfileStudioStyle.showWithProfileCustomization(previous.style()));
            }
            return previous.withStyle(styleOnly);
        }
        boolean legacy = trimmed.regionMatches(true, 0, "MLP2-", 0, 5);
        if (!trimmed.matches("(?i)(MLP2-[0-9a-f]{2}|MLP3-[0-9a-f]{3}|MLP4-[0-9a-f]{4}|MLP5-[0-9a-f]{6})-[0-9a-f]{2}-[0-9a-f]{8}-[0-9a-f]{6}")) return null;
        String[] fields = trimmed.split("-");
        // MLP2's style field used the MLP1 encoding; all later versions share
        // the standalone validator so unknown or ambiguous layer bits are rejected.
        int style = ProfileStudioStyle.importCode((legacy ? "MLP1" : fields[0]) + "-" + fields[1]);
        if (style < 0) return null;
        if (legacy) {
            style = ProfileStudioStyle.withProfileCustomization(style,
                    ProfileStudioStyle.showWithProfileCustomization(previous.style()));
        }
        int shape = Integer.parseInt(fields[2], 16);
        if (shape == 255) shape = INHERIT;
        int frame = (int) Long.parseLong(fields[3], 16);
        int encoded = Integer.parseInt(fields[4], 16);
        if (!AvatarPhotoCropValues.validPreference(encoded)) return null;
        ProfileStudioDraft imported = new ProfileStudioDraft(style, shape, frame, AvatarPhotoCropValues.decode(encoded), previous.palette());
        if (!imported.valid(false)) return null;
        // An inherited avatar in a shared preset must not unexpectedly reset the owner's global settings.
        if (self) {
            if (shape == INHERIT) imported = imported.withShape(previous.shape());
            if (frame == INHERIT) imported = imported.withFrame(previous.frame());
        } else {
            // Cropping is an own-avatar-only setting; importing a code cannot change a different person's photo.
            imported = imported.withCrop(AvatarPhotoCropValues.DEFAULT);
        }
        return imported.valid(self) ? imported : null;
    }

    public ProfileStudioDraft withStyle(int value) { return new ProfileStudioDraft(value, shape, frame, crop, palette); }
    public ProfileStudioDraft withShape(int value) { return new ProfileStudioDraft(style, value, frame, crop, palette); }
    public ProfileStudioDraft withFrame(int value) { return new ProfileStudioDraft(style, shape, value, crop, palette); }
    // Local extraction preference stays independent of portable MLP appearance codes.
    public ProfileStudioDraft withPalette(boolean value) { return new ProfileStudioDraft(style, shape, frame, crop, value); }
    public ProfileStudioDraft withCrop(AvatarPhotoCropValues value) { return new ProfileStudioDraft(style, shape, frame, value, palette); }
}
