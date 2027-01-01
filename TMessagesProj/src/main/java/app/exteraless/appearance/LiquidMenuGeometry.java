package app.exteraless.appearance;

/** Continuous, bounded button-to-menu outline and fade phases shared by both header hosts. */
public final class LiquidMenuGeometry {
    private LiquidMenuGeometry() {}
    public static final int OPEN_MS = 700, CLOSE_MS = 200;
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

    /**
     * Motion adapted from exteraGram's GlassMenuHelper.EnterAnimation (GPL-3.0-or-later):
     * https://github.com/exteraSquad/exteraGram/blob/main/TMessagesProj/src/main/java/com/exteragram/messenger/utils/chats/GlassMenuHelper.java
     * Keeps its independent damped springs, 20ms height lag, 22ms row cascade,
     * and asymmetric close, without replacing materialless's own menu surfaces.
     */
    public static final class Motion {
        public float width = 1f, height = 1f, rowTime = OPEN_MS;
        public boolean opening = true;
        private float fromWidth, fromHeight, fromRows, fromBackground, fromProgress;

        public void beginOpen() {
            opening = true;
            fromWidth = fromHeight = width = height = rowTime = 0f;
        }

        public void beginClose() {
            fromRows = contentAlpha();
            fromBackground = backgroundAlpha();
            fromProgress = progress();
            opening = false;
            fromWidth = width;
            fromHeight = height;
        }

        public void sample(float timeMs) {
            if (opening) {
                rowTime = Math.max(0, timeMs);
                width = timeMs >= OPEN_MS ? 1f : spring(timeMs / 1000f, .78, .30);
                height = timeMs >= OPEN_MS ? 1f : spring((timeMs - 20f) / 1000f, .80, .34);
            } else {
                width = fromWidth * (1f - smooth(timeMs / 170f));
                height = fromHeight * (1f - smooth(timeMs / CLOSE_MS));
            }
        }

        public float progress() { return clamp((width + height) * .5f); }
        public float backgroundAlpha() {
            return opening ? smooth(progress() / .65f) : fromBackground * closeFade(.10f, .85f);
        }
        public float contentAlpha() {
            final float p = progress();
            if (opening) return smooth((p - .08f) / .57f);
            return fromRows * closeFade(.25f, .70f);
        }
        private float closeFade(float threshold, float range) {
            float start = smooth((fromProgress - threshold) / range);
            return start > .0001f ? clamp(smooth((progress() - threshold) / range) / start)
                    : fromProgress > 0f ? clamp(progress() / fromProgress) : 0f;
        }
        public float contentScale() { return Math.max(.3f, width); }
        public float rowProgress(int index) {
            float u = 1f - clamp((rowTime - 22f * index) / 320f);
            return 1f - u * u * u * u * u;
        }
    }

    private static float clamp(float p) { return Math.max(0f, Math.min(1f, p)); }

    private static float spring(float seconds, double damping, double period) {
        if (seconds <= 0f) return 0f;
        double frequency = 2 * Math.PI / period;
        double damped = frequency * Math.sqrt(1 - damping * damping);
        double response = Math.cos(damped * seconds)
                + damping / Math.sqrt(1 - damping * damping) * Math.sin(damped * seconds);
        return (float) (1 - Math.exp(-damping * frequency * seconds) * response);
    }

    /** The spring expands a corner, with text uniformly scaled rather than stretched.
     *  Use the actual overflow bounds as the start so the themed button remains continuous.
     */
    public static void outline(Motion motion, float sl, float st, float sr, float sb,
                               float el, float et, float er, float eb,
                               float menuRadius, float[] out) {
        float x = Math.max(0f, motion.width), y = Math.max(0f, motion.height);
        out[0] = lerp(sl, el, x);
        out[1] = lerp(st, et, y);
        out[2] = lerp(sr, er, x);
        out[3] = lerp(sb, eb, y);
        float startRadius = Math.min(sr - sl, sb - st) * .5f;
        float limit = Math.max(0, Math.min(out[2] - out[0], out[3] - out[1]) * .5f);
        float radius = Math.max(0, Math.min(limit, lerp(startRadius, menuRadius, motion.progress())));
        for (int i = 4; i < OUTLINE_VALUES; i++) out[i] = radius;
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
