package app.exteraless.appearance;

/** Continuous, bounded button-to-menu outline and fade phases shared by both header hosts. */
public final class LiquidMenuGeometry {
    private LiquidMenuGeometry() {}
    public static final int OPEN_MS = 320, CLOSE_MS = 250;
    public static final int OUTLINE_VALUES = 8;

    public static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    // Let the content arrive with the surface, rather than a blank blob followed by a flash.
    public static float rows(float p) { return smooth((p - .12f) / .70f); }
    public static float surface(float p) { return 1f - smooth((p - .48f) / .52f); }
    public static float icon(float p) { return 1f - smooth(p / .26f); }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static float weight(float near, float far) {
        return near + far > 0 ? near / (near + far) : .5f;
    }

    /**
     * A soft front stretches a little faster horizontally than vertically, without the
     * ray-cast smooth union's neck/pinching or double easing. Both paths use the same
     * reversible geometry, including clipped, RTL, and upward-opening menus. The four
     * corners swell only in the direction of their actual movement. No per-frame objects.
     * out: left, top, right, bottom, then TL/TR/BR/BL corner radii.
     */
    public static void outline(float p, float sl, float st, float sr, float sb,
                               float el, float et, float er, float eb,
                               float menuRadius, float[] out) {
        float phase = smooth(p);
        float flex = phase * (1f - phase);
        float x = phase + .6f * flex, y = phase - .4f * flex;
        out[0] = lerp(sl, el, x);
        out[1] = lerp(st, et, y);
        out[2] = lerp(sr, er, x);
        out[3] = lerp(sb, eb, y);
        float startRadius = Math.min(sr - sl, sb - st) * .5f;
        float limit = Math.max(0, Math.min(out[2] - out[0], out[3] - out[1]) * .5f);
        float radius = lerp(startRadius, menuRadius, phase);
        float swelling = 1.1f * flex * Math.min(startRadius, menuRadius);
        float left = weight(Math.abs(el - sl), Math.abs(er - sr));
        float top = weight(Math.abs(et - st), Math.abs(eb - sb));
        out[4] = Math.min(limit, radius + swelling * (left + top) * .5f);
        out[5] = Math.min(limit, radius + swelling * (1f - left + top) * .5f);
        out[6] = Math.min(limit, radius + swelling * (2f - left - top) * .5f);
        out[7] = Math.min(limit, radius + swelling * (1f + left - top) * .5f);
    }

    /** Hit test the same rounded outline; the final-sized invisible rows must not receive taps. */
    public static boolean contains(float[] bounds, float px, float py) {
        if (px < bounds[0] || py < bounds[1] || px >= bounds[2] || py >= bounds[3]) return false;
        boolean left = px < (bounds[0] + bounds[2]) * .5f;
        boolean top = py < (bounds[1] + bounds[3]) * .5f;
        float radius = bounds[top ? left ? 4 : 5 : left ? 7 : 6];
        float dx = radius - (left ? px - bounds[0] : bounds[2] - px);
        float dy = radius - (top ? py - bounds[1] : bounds[3] - py);
        return dx <= 0 || dy <= 0 || dx * dx + dy * dy <= radius * radius;
    }

}
