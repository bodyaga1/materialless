package app.exteraless.appearance;

/** A bounded smooth-union contour for the transient, anchored menu surface. */
public final class LiquidMenuGeometry {
    private LiquidMenuGeometry() {}
    public static final int POINTS = 128;
    private static final float[] COS = new float[POINTS], SIN = new float[POINTS];
    static {
        for (int i = 0; i < POINTS; i++) {
            double angle = 2 * Math.PI * i / POINTS;
            COS[i] = (float) Math.cos(angle);
            SIN[i] = (float) Math.sin(angle);
        }
    }

    public static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    // Grow first; the unscaled rows only fade in once the destination has been reached.
    public static float shape(float p) { return Math.min(1f, Math.max(0f, p / .78f)); }
    public static float rows(float p) { return smooth((p - .78f) / .22f); }
    public static float surface(float p) { return 1f - smooth((p - .77f) / .23f); }
    public static float icon(float p) { return 1f - smooth(p / .33f); }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static float length(float x, float y) { return (float) Math.sqrt(x * x + y * y); }
    private static float roundedDistance(float x, float y, float cx, float cy, float hw, float hh, float radius) {
        float dx = Math.abs(x - cx) - hw + radius, dy = Math.abs(y - cy) - hh + radius;
        return length(Math.max(dx, 0), Math.max(dy, 0)) + Math.min(Math.max(dx, dy), 0) - radius;
    }
    private static float field(float x, float y, float ax, float ay, float circle, float cx, float cy,
                               float hw, float hh, float radius, float neck) {
        float a = length(x - ax, y - ay) - circle;
        float b = roundedDistance(x, y, cx, cy, hw, hh, radius);
        // Polynomial smooth minimum: the two overlapping forms share one soft neck.
        float near = Math.max(0, neck - Math.abs(a - b));
        return Math.min(a, b) - (neck > 0 ? near * near / (4 * neck) : 0);
    }

    /** The anchor is inside the destination, so rays have one exit. No allocations per frame. */
    public static boolean contour(float p, float ax, float ay, float buttonRadius, float left, float top,
                                  float right, float bottom, float menuRadius, float[] out) {
        if (buttonRadius <= 0 || right <= left || bottom <= top || ax < left || ax > right || ay < top || ay > bottom) return false;
        p = Math.max(0, Math.min(1, p));
        float grow = smooth(p);
        float cx = lerp(ax, (left + right) * .5f, grow), cy = lerp(ay, (top + bottom) * .5f, grow);
        float hw = lerp(buttonRadius * .25f, (right - left) * .5f, grow);
        float hh = lerp(buttonRadius * .25f, (bottom - top) * .5f, grow);
        float radius = Math.min(Math.min(hw, hh), lerp(buttonRadius, menuRadius, grow));
        float circle = buttonRadius * (1f - smooth((p - .12f) / .78f));
        float neck = buttonRadius * .72f * (float) Math.sin(Math.PI * p);
        // Keep the ray origin inside the expanding rounded rectangle even near a corner.
        float ox = lerp(ax, cx, grow), oy = lerp(ay, cy, grow);
        if (field(ox, oy, ax, ay, circle, cx, cy, hw, hh, radius, neck) > 0) return false;
        float max = length(Math.max(Math.abs(ox - left), Math.abs(ox - right)),
                           Math.max(Math.abs(oy - top), Math.abs(oy - bottom))) + buttonRadius * 2;
        for (int i = 0; i < POINTS; i++) {
            float lo = 0, hi = max;
            for (int j = 0; j < 12; j++) {
                float m = (lo + hi) * .5f;
                if (field(ox + COS[i] * m, oy + SIN[i] * m, ax, ay, circle, cx, cy, hw, hh, radius, neck) <= 0) lo = m;
                else hi = m;
            }
            out[2 * i] = ox + COS[i] * lo;
            out[2 * i + 1] = oy + SIN[i] * lo;
        }
        return true;
    }
}
