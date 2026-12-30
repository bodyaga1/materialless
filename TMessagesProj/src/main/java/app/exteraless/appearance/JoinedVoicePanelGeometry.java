package app.exteraless.appearance;

/** The same animated entry visibility used for top-panel height determines
 * how much of the shared surface is visible, in either direction. */
public final class JoinedVoicePanelGeometry {
    private JoinedVoicePanelGeometry() { }

    private static float unit(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    public static float top(float pinTop, float voiceTop) {
        // The top edge stays anchored as the existing first row expands
        // down or the next row moves upward when the pin is removed.
        return Math.min(pinTop, voiceTop);
    }

    public static float bottom(float pinBottom, float voiceBottom, float voiceVisibility) {
        return pinBottom + (voiceBottom - pinBottom) * unit(voiceVisibility);
    }
}
