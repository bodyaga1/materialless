package app.exteraless.settingslist;

/** Shared dimensions for connected Material settings cards, in dp/sp rather than pixels. */
public final class SettingsCardLayout {
    public static final int CONNECTED_GAP = 2;
    public static final int INNER_RADIUS = 6;
    public static final int SIDE_INSET = 14;

    private SettingsCardLayout() {}

    public static boolean primaryCategory(String key) {
        if (key == null) return false;
        return switch (key) {
            case "interface", "messages", "privacy", "plugins", "updates", "profileStudio",
                    "appearance", "animationStudio", "chats", "media" -> true;
            default -> false;
        };
    }

    /** Respect the selected section radius, including the explicit square-corner setting. */
    public static int radius(int configuredRadius, boolean outer) {
        int radius = Math.max(0, configuredRadius);
        return outer ? radius : Math.min(radius, INNER_RADIUS);
    }

    public static int minimumHeight(boolean large, boolean emphasized, boolean hasDescription) {
        if (emphasized) return large ? 92 : 80;
        if (hasDescription) return large ? 84 : 64;
        return large ? 76 : 56;
    }

    public static int iconSize(boolean large, boolean emphasized, boolean narrow) {
        if (narrow) return 34;
        if (emphasized) return large ? 48 : 44;
        return large ? 42 : 38;
    }

    /** Use the existing pressed-shape engine only with purposeful, stable silhouettes. */
    public static int iconShape(boolean emphasized) {
        return emphasized ? 0 : 1;
    }

    public static int titleSize(boolean large, boolean emphasized) {
        return emphasized ? large ? 18 : 17 : large ? 17 : 16;
    }
}
