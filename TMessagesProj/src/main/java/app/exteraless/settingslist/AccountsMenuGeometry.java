package app.exteraless.settingslist;

/** Window-space layout for the morph: the header always contains the original anchor. */
final class AccountsMenuGeometry {
    static final class Layout {
        final int left, top, width, height, headerOffset, rowsHeight;
        final boolean down;
        Layout(int left, int top, int width, int height, int headerOffset, int rowsHeight, boolean down) {
            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
            this.headerOffset = headerOffset;
            this.rowsHeight = rowsHeight;
            this.down = down;
        }
    }

    static Layout fit(int x, int y, int w, int h, int left, int top, int right, int bottom,
                      int minWidth, int desiredRowsHeight, int minRowHeight) {
        if (w <= 0 || h <= 0 || x < left || x + w > right || y < top || y + h > bottom) return null;
        final int width = Math.min(right - left, Math.max(w, minWidth));
        final int px = Math.max(left, Math.min(x + (w - width) / 2, right - width));
        final int below = bottom - y - h, above = y - top;
        final boolean down = below >= desiredRowsHeight || below >= above;
        final int rows = Math.min(desiredRowsHeight, down ? below : above);
        // Keep the entire button as the header, plus at least one complete selectable row.
        if (rows < minRowHeight) return null;
        return new Layout(px, down ? y : y - rows, width, h + rows,
                down ? 0 : rows, rows, down);
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * Math.max(0, Math.min(1, t));
    }

    /** Fit each neighboring control into the remaining physical space.
     * Its center moves outward, and on narrow screens it shrinks rather than overlapping. */
    record Side(float center, float scale) {}

    static Side side(float center, float width, float low, float high, boolean left) {
        float space = Math.max(0f, high - low);
        float fitted = Math.min(width, space);
        float next = left ? Math.min(center, high - fitted / 2f)
                : Math.max(center, low + fitted / 2f);
        next = space <= 0f ? (left ? low : high)
                : Math.max(low + fitted / 2f, Math.min(high - fitted / 2f, next));
        return new Side(next, width <= 0f ? 0f : fitted / width);
    }

    private AccountsMenuGeometry() {}
}
