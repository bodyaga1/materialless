package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Region;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Build;

import app.exteraless.features.BuiltInFeatures;

/** Draws in avatar coordinates, with the avatar contour already applied as a clip. UI thread only. */
public final class AvatarFrameStyle {
    private static final Paint STROKE = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path GAP = new Path();

    /** Recent nearby lights in avatar coordinates, not a persisted frame color.
     * Their radial falloff illuminates only the actual contour facing each bubble. */
    public static final class Lighting {
        private static final int MAX_LIGHTS = 8;
        private final float[] xs = new float[MAX_LIGHTS], ys = new float[MAX_LIGHTS],
                radii = new float[MAX_LIGHTS], reaches = new float[MAX_LIGHTS], alphas = new float[MAX_LIGHTS];
        private final int[] colors = new int[MAX_LIGHTS], shaderColors = new int[MAX_LIGHTS], shaderEdges = new int[MAX_LIGHTS];
        private final RadialGradient[] shaders = new RadialGradient[MAX_LIGHTS];
        private final Matrix matrix = new Matrix();
        private int count, previousCount;
        private boolean changed;

        public void beginUpdate() {
            previousCount = count;
            count = 0;
            changed = false;
        }

        public boolean finishUpdate() {
            return changed || count != previousCount;
        }

        public boolean clear() {
            boolean hadLights = count > 0;
            count = 0;
            return hadLights;
        }

        public boolean hasLights() { return count > 0; }

        /** x/y relative to avatar dimensions; radius/reach relative to avatar width. */
        public void add(float x, float y, float radius, float reach, int color, float alpha) {
            if (count >= MAX_LIGHTS || !(radius > 0) || !(reach > radius) || !(alpha > 0)) return;
            alpha = Math.min(1f, alpha);
            if (count >= previousCount || xs[count] != x || ys[count] != y || radii[count] != radius
                    || reaches[count] != reach || colors[count] != color || alphas[count] != alpha) changed = true;
            xs[count] = x; ys[count] = y; radii[count] = radius; reaches[count] = reach;
            colors[count] = color; alphas[count] = alpha;
            count++;
        }

        private void prepare(int width, int height) {
            for (int i = 0; i < count; i++) {
                final int color = colors[i] | 0xff000000;
                // Stop ratio changes slowly with an expanding/pressing bubble.
                // Cache to 1/100 of a radius (subpixel at these dimensions).
                final int edgeKey = Math.min(99, Math.max(1, Math.round(100 * radii[i] / reaches[i])));
                if (shaders[i] == null || color != shaderColors[i] || edgeKey != shaderEdges[i]) {
                    float edge = edgeKey / 100f;
                    shaders[i] = new RadialGradient(0, 0, 1f,
                            new int[] {color, color, (color & 0x00ffffff) | 0x80000000, color & 0x00ffffff},
                            new float[] {0, edge, (1f + edge) * .5f, 1f}, Shader.TileMode.CLAMP);
                    shaderColors[i] = color;
                    shaderEdges[i] = edgeKey;
                }
                matrix.setScale(reaches[i] * width, reaches[i] * width);
                matrix.postTranslate(xs[i] * width, ys[i] * height);
                shaders[i].setLocalMatrix(matrix);
            }
        }

        private void draw(Canvas canvas, Path contour, float visibility) {
            for (int i = 0; i < count; i++) {
                STROKE.setShader(shaders[i]);
                STROKE.setAlpha(Math.round(255 * Math.min(1f, visibility) * alphas[i]));
                canvas.drawPath(contour, STROKE);
            }
            STROKE.setShader(null);
        }
    }

    private static void paintContour(Canvas canvas, Path contour, int width, int height, float visibility,
                                     int color, Lighting lighting) {
        STROKE.setColor(color);
        STROKE.setAlpha(Math.round(255 * Math.min(1f, visibility)));
        canvas.drawPath(contour, STROKE);
        if (lighting != null) lighting.draw(canvas, contour, visibility);
    }

    private AvatarFrameStyle() {}

    private static int blendColor(int base, int tint, float amount) {
        if (!(amount > 0f)) return base;
        amount = Math.min(1f, amount);
        int color = base & 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int from = (base >>> shift) & 255;
            int to = (tint >>> shift) & 255;
            color |= Math.round(from + (to - from) * amount) << shift;
        }
        return color;
    }

    public static int current() {
        try {
            return AvatarFrameValues.resolve(BuiltInFeatures.integer(AvatarFrameValues.KEY, AvatarFrameValues.DEFAULT));
        } catch (ClassCastException ignored) {
            return AvatarFrameValues.DEFAULT;
        }
    }

    public static boolean apply(int value) {
        if (!AvatarFrameValues.validPreference(value) || current() == value) return false;
        BuiltInFeatures.setInt(AvatarFrameValues.KEY, value);
        return true;
    }

    public static void draw(Canvas canvas, Path contour, int width, int height, float visibility, int themeAccent) {
        draw(canvas, contour, width, height, visibility, themeAccent, current());
    }

    public static void draw(Canvas canvas, Path contour, int width, int height, float visibility, int themeAccent, int frame) {
        draw(canvas, contour, width, height, visibility, themeAccent, frame, 0, 0f);
    }

    /** Temporary color overlay for the ETG orbit; never changes the studio preference. */
    public static void draw(Canvas canvas, Path contour, int width, int height, float visibility, int themeAccent, int frame, int tintColor, float tintAmount) {
        draw(canvas, contour, width, height, visibility, themeAccent, frame,
                blendColor(AvatarFrameValues.color(frame, themeAccent), tintColor, tintAmount), null, 1f);
    }

    public static void draw(Canvas canvas, Path contour, int width, int height, float visibility,
                            int themeAccent, int frame, Lighting lighting) {
        draw(canvas, contour, width, height, visibility, themeAccent, frame, AvatarFrameValues.color(frame, themeAccent), lighting, 1f);
    }

    /** Settings measures the portrait at its display size (unlike ProfileActivity's
     * 100dp avatar, enlarged by its parent transform). Use the same normalized stroke
     * so choosing a shape/frame in Studio produces the exact same outline in both. */
    public static void drawMeasuredProfile(Canvas canvas, Path contour, int width, int height,
                                           float visibility, int themeAccent, int frame) {
        final float scale = Math.min(width, height) / (float) dp(100);
        draw(canvas, contour, width, height, visibility, themeAccent, frame,
                AvatarFrameValues.color(frame, themeAccent), null, scale);
    }

    private static void draw(Canvas canvas, Path contour, int width, int height, float visibility,
                             int themeAccent, int frame, int color, Lighting lighting, float strokeScale) {
        if (width <= 0 || height <= 0 || !(visibility > 0f)) return;
        int mode = AvatarFrameValues.mode(frame);
        if (mode == AvatarFrameValues.NONE) return;

        STROKE.setShader(null);
        if (lighting != null) lighting.prepare(width, height);
        STROKE.setStyle(Paint.Style.STROKE);
        STROKE.setStrokeJoin(Paint.Join.MITER);
        float strokeWidth = dp(AvatarFrameValues.halfDp(frame)) * strokeScale;
        if (mode == AvatarFrameValues.DOUBLE) {
            // The broad stroke's inward edge follows every animated contour. Cut a band out of
            // it, rather than shrinking the path: scaling makes the gap uneven at sharp peaks.
            STROKE.setStrokeJoin(Paint.Join.ROUND);
            STROKE.setStrokeWidth(strokeWidth * .66f);
            GAP.rewind();
            if (STROKE.getFillPath(contour, GAP)) {
                int save = canvas.save();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    canvas.clipOutPath(GAP);
                } else {
                    canvas.clipPath(GAP, Region.Op.DIFFERENCE);
                }
                STROKE.setStrokeWidth(strokeWidth);
                paintContour(canvas, contour, width, height, visibility, color, lighting);
                canvas.restoreToCount(save);
                STROKE.setStrokeWidth(strokeWidth * .33f);
                paintContour(canvas, contour, width, height, visibility, color, lighting);
                return;
            }
        }
        // Match the former Materialless white 5dp stroke exactly when not customized.
        STROKE.setStrokeWidth(strokeWidth);
        paintContour(canvas, contour, width, height, visibility, color, lighting);
    }
}
