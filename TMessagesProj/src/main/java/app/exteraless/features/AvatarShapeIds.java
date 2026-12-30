package app.exteraless.features;

/** Stable persisted avatar IDs. Retired shapes are never reassigned. */
public final class AvatarShapeIds {
    public static final int SLOTS = 54, DEFAULT = 2, SELECTABLE_COUNT = 40;

    // Composer also uses these stable contour IDs, but has its own preference.
    // 0 is the existing default appearance, not an override.
    private static final int[] COMPOSER = {0, 1, 2, 3, 5, 6, 7, 10, 12, 13, 14, 25, 26, 30, 38, 39};

    public static boolean composerAvailable(int id) {
        for (int shape : COMPOSER) if (shape == id) return true;
        return false;
    }

    public static int[] composerSelectable() {
        return COMPOSER.clone();
    }

    private AvatarShapeIds() {}

    public static boolean available(int id) {
        if (id < 0 || id >= SLOTS) return false;
        return switch (id) {
            case 4, 8, 11, 15, 16, 17, 18, 19, 20, 21, 22, 23, 27, 29 -> false;
            default -> true;
        };
    }

    public static int resolve(int id) {
        return available(id) ? id : DEFAULT;
    }

    public static int[] selectable() {
        int[] ids = new int[SELECTABLE_COUNT];
        int index = 0;
        for (int id = 0; id < SLOTS; id++) if (available(id)) ids[index++] = id;
        return ids;
    }
}
