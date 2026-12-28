package app.exteraless.features;

/** Stable persisted avatar IDs. Retired shapes are never reassigned. */
public final class AvatarShapeIds {
    public static final int SLOTS = 54, DEFAULT = 2, SELECTABLE_COUNT = 40;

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
