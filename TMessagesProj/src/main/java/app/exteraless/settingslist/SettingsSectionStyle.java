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
        if (!eligible(typeAt.applyAsInt(position), rowTypes)) return -1;
        int group = -1;
        for (int i = 0; i < position; i++) {
            if (typeAt.applyAsInt(i) == headerType) group++;
        }
        return seed(group);
    }

    private static boolean eligible(int type, int[] rowTypes) {
        for (int rowType : rowTypes) {
            if (type == rowType) return true;
        }
        return false;
    }

    /** Single layout pass only. A reverse traversal restarts the prefix instead of retaining a row index. */
    public static final class LayoutCursor {
        private Object adapter;
        private int count = -1;
        private int headerType;
        private int[] rowTypes;
        private int prefixEnd;
        private int group = -1;

        public void reset() {
            adapter = null;
            count = -1;
            rowTypes = null;
            prefixEnd = 0;
            group = -1;
        }

        public int seedForRow(Object adapter, int position, int count, IntUnaryOperator typeAt, int headerType, int[] rowTypes) {
            if (this.adapter != adapter || this.count != count || this.headerType != headerType || this.rowTypes != rowTypes) {
                reset();
                this.adapter = adapter;
                this.count = count;
                this.headerType = headerType;
                this.rowTypes = rowTypes;
            }
            if (position < 0 || position >= count || !eligible(typeAt.applyAsInt(position), rowTypes)) return -1;
            if (position < prefixEnd) {
                prefixEnd = 0;
                group = -1;
            }
            while (prefixEnd < position) {
                if (typeAt.applyAsInt(prefixEnd++) == headerType) group++;
            }
            return seed(group);
        }
    }
}
