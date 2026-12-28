package app.exteraless.settingslist;

import java.util.function.IntUnaryOperator;

/** Theme seed per subsection, in the same order as the materialless home categories. */
public final class SettingsSectionStyle {
    private static final int[] SEEDS = {0, 5, 10, 3, 2, 1, 4, 6, 7, 8, 9, 11};

    private SettingsSectionStyle() {}

    public static int seed(int group) {
        return group < 0 ? -1 : SEEDS[group % SEEDS.length];
    }

    /** Only normal preference rows under a header participate; previews, help and actions outside a section do not. */
    public static int seedForRow(int position, int count, IntUnaryOperator typeAt, int headerType, int[] rowTypes) {
        if (position < 0 || position >= count) return -1;
        int type = typeAt.applyAsInt(position);
        boolean eligible = false;
        for (int rowType : rowTypes) {
            if (type == rowType) {
                eligible = true;
                break;
            }
        }
        if (!eligible) return -1;
        int group = -1;
        for (int i = 0; i < position; i++) {
            if (typeAt.applyAsInt(i) == headerType) group++;
        }
        return seed(group);
    }
}
