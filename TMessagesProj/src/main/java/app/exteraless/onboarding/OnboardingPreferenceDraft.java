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

    public final int initialStyle, initialFont, initialAvatarShape, initialComposerShape, initialAvatarPosition;
    // -1 means keep the installed value, including restoration of a pre-picker draft.
    public int avatarShape, composerShape, avatarPosition;
    public final MotionChoices animations = new MotionChoices();
    public int initialPlayerStyle = -1, playerStyle = -1;
    public String initialMessageActions, messageActions;
    public final boolean initialDock, initialCards, initialMotion, initialLarge;
    public int style, theme = THEME_KEEP, font = FONT_KEEP;
    public boolean dock, cards, motion, large;

    public OnboardingPreferenceDraft(int style, boolean dock, boolean cards, boolean motion,
                                     boolean large, int currentFont) {
        this(style, dock, cards, motion, large, currentFont, -1, -1, -1);
    }

    public OnboardingPreferenceDraft(int style, boolean dock, boolean cards, boolean motion,
                                     boolean large, int currentFont, int avatarShape, int composerShape, int avatarPosition) {
        this.style = this.initialStyle = validStyle(style);
        this.dock = this.initialDock = dock;
        this.cards = this.initialCards = cards;
        this.motion = this.initialMotion = motion;
        this.large = this.initialLarge = large;
        this.initialFont = Math.max(0, currentFont);
        this.avatarShape = this.initialAvatarShape = avatarShape;
        this.composerShape = this.initialComposerShape = composerShape;
        this.avatarPosition = this.initialAvatarPosition = avatarPosition;
    }

    public static int validStyle(int value) {
        return value >= STYLE_CLASSIC && value <= STYLE_EXPRESSIVE ? value : STYLE_MATERIAL;
    }

    public static int validTheme(int value) {
        return value >= THEME_KEEP && value <= THEME_DARK ? value : THEME_KEEP;
    }

    public OnboardingPreferenceDraft copy() {
        OnboardingPreferenceDraft next = new OnboardingPreferenceDraft(initialStyle, initialDock,
                initialCards, initialMotion, initialLarge, initialFont,
                initialAvatarShape, initialComposerShape, initialAvatarPosition);
        next.style = style;
        next.theme = theme;
        next.font = font;
        next.dock = dock;
        next.cards = cards;
        next.motion = motion;
        next.large = large;
        next.avatarShape = avatarShape;
        next.composerShape = composerShape;
        next.avatarPosition = avatarPosition;
        next.animations.restore(animations.initial(), animations.values(), animations.expanded);
        next.initialPlayerStyle = initialPlayerStyle;
        next.playerStyle = playerStyle;
        next.initialMessageActions = initialMessageActions;
        next.messageActions = messageActions;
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
            CHANGE_CARDS = 8, CHANGE_FONT = 16, CHANGE_MOTION = 32, CHANGE_LARGE = 64,
            CHANGE_AVATAR_SHAPE = 128, CHANGE_COMPOSER_SHAPE = 256, CHANGE_AVATAR_POSITION = 512, CHANGE_ANIMATIONS = 1024,
            CHANGE_PLAYER = 2048, CHANGE_ACTIONS = 4096;

    public int changeMask() {
        int result = (style != initialStyle ? CHANGE_STYLE : 0)
                | (theme != THEME_KEEP ? CHANGE_THEME : 0);
        if (appearanceOptionsEnabled()) {
            if (dock != initialDock) result |= CHANGE_DOCK;
            if (cards != initialCards) result |= CHANGE_CARDS;
            if (fontChanges()) result |= CHANGE_FONT;
            if (motion != initialMotion) result |= CHANGE_MOTION;
            if (large != initialLarge) result |= CHANGE_LARGE;
            if (avatarShape >= 0 && avatarShape != initialAvatarShape) result |= CHANGE_AVATAR_SHAPE;
            if (composerShape >= 0 && composerShape != initialComposerShape) result |= CHANGE_COMPOSER_SHAPE;
            if (avatarPosition >= 0 && avatarPosition != initialAvatarPosition) result |= CHANGE_AVATAR_POSITION;
            if (animations.hasChanges()) result |= CHANGE_ANIMATIONS;
            if (playerStyle >= 0 && playerStyle <= 2 && playerStyle != initialPlayerStyle) result |= CHANGE_PLAYER;
            if (messageActions != null && !messageActions.equals(initialMessageActions)) result |= CHANGE_ACTIONS;
        }
        return result;
    }

    public boolean hasChanges() { return changeMask() != 0; }

    /** Stable indexed, validated local animation choices. Old drafts have no pending animation writes. */
    public static final class MotionChoices {
        public static final int TYPE = 0, TYPE_SPEED = 1, TYPE_BLUR = 2, TYPE_SLIDE = 3,
                TYPE_CURSOR = 4, TYPE_DELETE = 5, TYPE_PARTICLES = 6, TYPE_SEND = 7,
                MESSAGES = 8, WAVE = 9, IN_STYLE = 10, OUT_STYLE = 11, SCROLL_STYLE = 12,
                IN_SPEED = 13, OUT_SPEED = 14, SCROLL_SPEED = 15, LIST = 16, LIST_SPEED = 17,
                MOTION_PRESET = 18, ROUTE = 19, COUNT = 20;
        private static final int[] DEFAULTS = {1,300,1,1,1,1,0,1, 0,1,1,1,2,1,1,0,1,100,0,1};
        private final int[] initial = new int[COUNT], values = new int[COUNT];
        public boolean expanded;

        MotionChoices() {
            java.util.Arrays.fill(initial, -1);
            java.util.Arrays.fill(values, -1);
        }

        public static boolean valid(int key, int value) {
            if (key < 0 || key >= COUNT) return false;
            return switch (key) {
                case TYPE_SPEED -> value >= 100 && value <= 800;
                case TYPE_PARTICLES -> value >= 0 && value <= 5;
                case IN_STYLE, OUT_STYLE, SCROLL_STYLE -> value >= 0 && value <= 4;
                case IN_SPEED, OUT_SPEED, SCROLL_SPEED -> value >= 0 && value <= 2;
                case LIST_SPEED -> value >= 50 && value <= 150;
                case MOTION_PRESET -> value >= 0 && value <= 3;
                default -> value == 0 || value == 1;
            };
        }

        public void fillMissing(int[] current) {
            for (int i = 0; i < COUNT; i++) {
                if (!valid(i, initial[i])) initial[i] = current != null && current.length == COUNT && valid(i, current[i]) ? current[i] : DEFAULTS[i];
                if (!valid(i, values[i])) values[i] = initial[i];
            }
        }

        public int get(int key) { return valid(key, values[key]) ? values[key] : DEFAULTS[key]; }
        public void set(int key, int value) { if (valid(key, value)) values[key] = value; }
        public boolean changed(int key) { return valid(key, values[key]) && values[key] != initial[key]; }
        public boolean hasChanges() {
            for (int i = 0; i < COUNT; i++) if (changed(i)) return true;
            return false;
        }
        public int[] initial() { return initial.clone(); }
        public int[] values() { return values.clone(); }
        public void restore(int[] baseline, int[] staged, boolean expanded) {
            for (int i = 0; i < COUNT; i++) {
                initial[i] = baseline != null && baseline.length == COUNT && valid(i, baseline[i]) ? baseline[i] : -1;
                values[i] = staged != null && staged.length == COUNT && valid(i, staged[i]) ? staged[i] : initial[i];
            }
            this.expanded = expanded;
        }
    }

    /** Existing live navigation needs one restart only if effective dock use changes. */
    public boolean dockChanges() {
        return (initialStyle != STYLE_CLASSIC && initialDock) != (appearanceOptionsEnabled() && dock);
    }
}
