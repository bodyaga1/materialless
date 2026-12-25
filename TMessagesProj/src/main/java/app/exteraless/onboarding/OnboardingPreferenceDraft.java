package app.exteraless.onboarding;

/**
 * Staged appearance choices. This class has no Android dependencies and performs no
 * preference writes. In particular, turning off redesigns does not erase the user's
 * individual settings: those choices remain staged for re-enabling the master switch.
 */
public final class OnboardingPreferenceDraft {
    public static final int STYLE_CLASSIC = 0, STYLE_MATERIAL = 1, STYLE_EXPRESSIVE = 2;
    public static final int THEME_KEEP = 0, THEME_SYSTEM = 1, THEME_LIGHT = 2, THEME_DARK = 3;
    public static final int FONT_KEEP = -1;
    public static final int PRESET_CURRENT = 0, PRESET_CLASSIC = 1, PRESET_COMPACT = 2,
            PRESET_SIGNATURE = 3, PRESET_CUSTOM = -1;
    // UI-only tie-breaker when two named layouts match exactly; not a preference.
    private int preferredPreset = PRESET_CURRENT;

    public final int initialStyle, initialFont;
    public final boolean initialDock, initialCards, initialMotion, initialLarge;
    public int style, theme = THEME_KEEP, font = FONT_KEEP;
    public boolean dock, cards, motion, large;

    public OnboardingPreferenceDraft(int style, boolean dock, boolean cards, boolean motion,
                                     boolean large, int currentFont) {
        this.style = this.initialStyle = validStyle(style);
        this.dock = this.initialDock = dock;
        this.cards = this.initialCards = cards;
        this.motion = this.initialMotion = motion;
        this.large = this.initialLarge = large;
        this.initialFont = Math.max(0, currentFont);
    }

    public static int validStyle(int value) {
        return value >= STYLE_CLASSIC && value <= STYLE_EXPRESSIVE ? value : STYLE_MATERIAL;
    }

    public static int validTheme(int value) {
        return value >= THEME_KEEP && value <= THEME_DARK ? value : THEME_KEEP;
    }

    public OnboardingPreferenceDraft copy() {
        OnboardingPreferenceDraft next = new OnboardingPreferenceDraft(initialStyle, initialDock,
                initialCards, initialMotion, initialLarge, initialFont);
        next.style = style;
        next.theme = theme;
        next.font = font;
        next.dock = dock;
        next.cards = cards;
        next.motion = motion;
        next.large = large;
        next.preferredPreset = preferredPreset;
        return next;
    }

    /** Layout presets touch only the three explicitly advertised layout settings. */
    public void chooseLayoutPreset(int preset) {
        switch (preset) {
            case PRESET_CURRENT:
                style = initialStyle;
                dock = initialDock;
                cards = initialCards;
                break;
            case PRESET_CLASSIC:
                style = STYLE_CLASSIC;
                // Hidden dock and card preferences are deliberately retained.
                break;
            case PRESET_COMPACT:
                style = STYLE_MATERIAL;
                dock = false;
                cards = false;
                break;
            case PRESET_SIGNATURE:
                style = STYLE_EXPRESSIVE;
                dock = true;
                cards = true;
                break;
            default:
                return;
        }
        preferredPreset = preset;
    }

    private boolean matchesLayout(int preset) {
        switch (preset) {
            case PRESET_CURRENT: return style == initialStyle && dock == initialDock && cards == initialCards;
            case PRESET_CLASSIC: return style == STYLE_CLASSIC;
            case PRESET_COMPACT: return style == STYLE_MATERIAL && !dock && !cards;
            case PRESET_SIGNATURE: return style == STYLE_EXPRESSIVE && dock && cards;
            default: return false;
        }
    }

    public int selectedLayoutPreset() {
        if (matchesLayout(preferredPreset)) return preferredPreset;
        if (matchesLayout(PRESET_CURRENT)) return PRESET_CURRENT;
        if (matchesLayout(PRESET_CLASSIC)) return PRESET_CLASSIC;
        if (matchesLayout(PRESET_COMPACT)) return PRESET_COMPACT;
        if (matchesLayout(PRESET_SIGNATURE)) return PRESET_SIGNATURE;
        return PRESET_CUSTOM;
    }

    /** Restore selection metadata without changing any working values. */
    public void restoreLayoutPreset(int value) {
        preferredPreset = matchesLayout(value) ? value : PRESET_CUSTOM;
    }

    public boolean appearanceOptionsEnabled() {
        return style != STYLE_CLASSIC;
    }

    public boolean fontChanges() {
        return appearanceOptionsEnabled() && font != FONT_KEEP && font >= 0 && font != initialFont;
    }

    // The exact set of appearance preferences the existing Apply path will attempt.
    // Classic preserves hidden raw values: these must not appear as scheduled writes.
    public static final int CHANGE_STYLE = 1, CHANGE_THEME = 2, CHANGE_DOCK = 4,
            CHANGE_CARDS = 8, CHANGE_FONT = 16, CHANGE_MOTION = 32, CHANGE_LARGE = 64;

    public int changeMask() {
        int result = (style != initialStyle ? CHANGE_STYLE : 0)
                | (theme != THEME_KEEP ? CHANGE_THEME : 0);
        if (appearanceOptionsEnabled()) {
            if (dock != initialDock) result |= CHANGE_DOCK;
            if (cards != initialCards) result |= CHANGE_CARDS;
            if (fontChanges()) result |= CHANGE_FONT;
            if (motion != initialMotion) result |= CHANGE_MOTION;
            if (large != initialLarge) result |= CHANGE_LARGE;
        }
        return result;
    }

    public boolean hasChanges() { return changeMask() != 0; }

    /** Existing live navigation needs one restart only if effective dock use changes. */
    public boolean dockChanges() {
        return (initialStyle != STYLE_CLASSIC && initialDock) != (appearanceOptionsEnabled() && dock);
    }
}
