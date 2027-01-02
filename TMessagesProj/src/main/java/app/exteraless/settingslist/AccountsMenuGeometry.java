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

    /** Reserve both the full side button and clearance before sizing the menu. */
    record Side(float center, int menuLimit) {}

    static Side side(float center, float width, int outer, int sourceEdge, int gap, boolean left) {
        final float half = width / 2f;
        final float next = left ? Math.min(center, outer + half) : Math.max(center, outer - half);
        final int limit = left ? Math.min(sourceEdge, (int) Math.ceil(next + half + gap))
                : Math.max(sourceEdge, (int) Math.floor(next - half - gap));
        return new Side(next, limit);
    }

    /** The moving edge must reach a label before it is drawn. A row already
     * clipped by the scroll viewport may fade in over the final few pixels. */
    static float rowReveal(float edge, float contentEnd, float targetEnd, float fade) {
        float start = Math.min(contentEnd, targetEnd - fade);
        return lerp(0f, 1f, (edge - start) / fade);
    }

    private AccountsMenuGeometry() {}
}
