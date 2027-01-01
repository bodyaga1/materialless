package app.exteraless.appearance;

/** Continuous, bounded button-to-menu outline and fade phases shared by both header hosts. */
public final class LiquidMenuGeometry {
    private LiquidMenuGeometry() {}
    public static final int OPEN_MS = 700, CLOSE_MS = 200;
    // The menu surface gets two frames to appear before the rows start.
    public static final int ROW_LEAD_MS = 35, ROW_STEP_MS = 22, ROW_DURATION_MS = 320;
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
        private float fromWidth, fromHeight, fromRows, fromProgress, fromSurface, rowStart;
        private boolean reopening;

        public void beginOpen() {
            opening = true;
            reopening = false;
            fromWidth = fromHeight = width = height = rowTime = rowStart = 0f;
        }

        /** A tap on the same host during its close resumes the current drawn state. */
        public void reopen() {
            fromRows = contentAlpha();
            fromSurface = surfaceAlpha();
            fromProgress = progress();
            fromWidth = width;
            fromHeight = height;
            rowStart = rowTime;
            opening = true;
            reopening = true;
        }

        public void beginClose() {
            fromRows = contentAlpha();
            fromSurface = surfaceAlpha();
            fromProgress = progress();
            opening = false;
            fromWidth = width;
            fromHeight = height;
        }

        public void sample(float timeMs) {
            if (opening) {
                rowTime = rowStart + Math.max(0, timeMs);
                width = timeMs >= OPEN_MS ? 1f : lerp(fromWidth, 1f, spring(timeMs / 1000f, .78, .30));
                height = timeMs >= OPEN_MS ? 1f : lerp(fromHeight, 1f, spring((timeMs - 20f) / 1000f, .80, .34));
            } else {
                width = fromWidth * (1f - smooth(timeMs / 170f));
                height = fromHeight * (1f - smooth(timeMs / CLOSE_MS));
            }
        }

        public float progress() { return clamp((width + height) * .5f); }
        public float contentAlpha() {
            final float p = progress();
            if (opening) return reopening ? reopenAlpha(fromRows) : smooth((p - .08f) / .57f);
            return fromRows * closeFade(.25f, .70f);
        }
        private float closeFade(float threshold, float range) {
            float start = smooth((fromProgress - threshold) / range);
            return start > .0001f ? clamp(smooth((progress() - threshold) / range) / start)
                    : fromProgress > 0f ? clamp(progress() / fromProgress) : 0f;
        }
        /** One continuous menu-surface alpha, not two translucent colors composited
         * across the whole outline. Empty backing reaches opacity before the rows. */
        public float surfaceAlpha() {
            if (opening) return reopening ? reopenAlpha(fromSurface) : smooth(progress() / .28f);
            return fromSurface * closeFade(0f, .22f);
        }

        private float reopenAlpha(float start) {
            return lerp(start, 1f, smooth((progress() - fromProgress) / Math.max(.001f, 1f - fromProgress)));
        }

        /** Restore the old button under the growing menu, outside the menu clip. */
        public float anchorAlpha() { return 1f - surfaceAlpha(); }

        public float contentScale() { return Math.max(.3f, width); }

        public boolean acceptsRows() {
            return opening && contentScale() >= .98f && contentAlpha() >= .15f
                    && rowProgress(0) >= .15f;
        }

        public float rowProgress(int index) {
            final float u = clamp((rowTime - ROW_LEAD_MS - ROW_STEP_MS * index) / ROW_DURATION_MS);
            return easeOutQuintBezier(u);
        }
    }

    /** Exact cubic control points used by upstream CubicBezierInterpolator.EASE_OUT_QUINT,
     * not the similar but faster polynomial 1-(1-t)^5. */
    private static float easeOutQuintBezier(float x) {
        if (x <= 0f || x >= 1f) return x;
        float low=0f, high=1f;
        for (int i=0; i<12; i++) {
            float t=(low+high)*.5f, inv=1f-t;
            float bx=3f*inv*inv*t*.23f + 3f*inv*t*t*.32f + t*t*t;
            if (bx < x) low=t; else high=t;
        }
        float inv=1f-(low+high)*.5f;
        return 1f-inv*inv*inv;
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

    /** Upstream GlassMenuHelper expands the final menu from its anchored corner,
     * not by lerping all four edges of the circular button into the menu. The
     * independent width and height also determine the radius on every frame.
     * The old header button is restored separately below this shape.
     */
    public static void outline(Motion motion, float sl, float st, float sr, float sb,
                               float el, float et, float er, float eb,
                               float menuRadius, float[] out) {
        float x = Math.max(0f, motion.width), y = Math.max(0f, motion.height);
        final boolean left = sl + sr <= el + er;
        final boolean above = st + sb > et + eb;
        final float ax = left ? el : er;
        final float ay = above ? eb : et;
        out[0] = lerp(ax, el, x);
        out[1] = lerp(ay, et, y);
        out[2] = lerp(ax, er, x);
        out[3] = lerp(ay, eb, y);
        float radius = Math.max(0f, Math.min(menuRadius, Math.min(out[2] - out[0], out[3] - out[1]) * .5f));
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
