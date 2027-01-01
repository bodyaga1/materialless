package app.exteraless.settingslist;

/** Scroll-driven collapse/settling shared by the profile and account settings card. */
public final class ProfileHeaderCollapse {
    private ProfileHeaderCollapse() {}

    public static float identity(float visible, float full, float actions) {
        float t = Math.max(0f, Math.min(1f, (visible - actions) / Math.max(1f, full - actions)));
        return t * t * (3f - 2f * t);
    }

    /** Scroll, rather than a second independent animator, owns the title handoff. */
    public static float settingsTitleAlpha(float collapse) {
        return collapse < .5f ? 1f - smooth(collapse / .35f) : smooth((collapse - .82f) / .18f);
    }

    public static float movingTitleAlpha(float collapse) {
        return 1f - smooth((collapse - .82f) / .18f);
    }

    private static float smooth(float value) {
        float t = Math.max(0f, Math.min(1f, value));
        return t * t * (3f - 2f * t);
    }

    /** The profile's native full / actions-only / hidden thresholds and upward fling bias. */
    public static float target(float visible, float full, float actions, float velocityY) {
        if (visible <= 0f) return 0f;
        boolean hasActions = actions > 0;
        if (hasActions && (visible < full * .6f || velocityY < -1000f) && visible > actions * .6f) {
            return actions;
        }
        if (hasActions && visible < full * .6f || !hasActions && velocityY < -1000f) {
            return 0f;
        }
        return full;
    }
}
