package app.exteraless.settingslist;

import android.graphics.Path;

import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.features.AvatarShapeIds;

/** Shared contours for the profile portrait, story ring, settings header and picker. */
public final class ProfileAvatarShape {
    private static final int SAMPLES = 128;
    private static final double TURN = 2 * Math.PI;
    private static final float[] X = new float[SAMPLES], Y = new float[SAMPLES], SQUARE = new float[SAMPLES];
    private static final float[][] CONTOURS = new float[AvatarShapeIds.SLOTS][SAMPLES];

    // These indices are saved preferences. Append new shapes rather than reordering them.
    static {
        for (int i = 0; i < SAMPLES; i++) {
            double a = TURN * i / SAMPLES;
            float dx = X[i] = (float) Math.cos(a), dy = Y[i] = (float) Math.sin(a);
            SQUARE[i] = 1f / Math.max(Math.abs(dx), Math.abs(dy));
            CONTOURS[0][i] = 1f; // circle
            CONTOURS[1][i] = roundedSquare(dx, dy);
            CONTOURS[2][i] = (float) Math.pow(Math.pow(dx, 4) + Math.pow(dy, 4), -.25); // squircle
            CONTOURS[3][i] = polygon(a, 4, 1, -.5 * Math.PI);
            CONTOURS[5][i] = polygon(a, 5, 1, -.5 * Math.PI);
            CONTOURS[6][i] = polygon(a, 6, 1, 0);
            CONTOURS[7][i] = Math.min(SQUARE[i], 1.48f / (Math.abs(dx) + Math.abs(dy))); // cut corners
            CONTOURS[10][i] = petal(a, 4, .14, Math.PI);
            CONTOURS[12][i] = petal(a, 6, .18, Math.PI);
            CONTOURS[13][i] = petal(a, 10, .095, 0);
            CONTOURS[14][i] = polygon(a, 10, .63, -.5 * Math.PI);
            CONTOURS[24][i] = petal(a, 3, .19, Math.PI / 2);
            CONTOURS[25][i] = petal(a, 5, .19, Math.PI / 2);
            CONTOURS[26][i] = petal(a, 8, .18, 0);
            CONTOURS[28][i] = polygon(a, 12, .62, 0);
        }
        soften(CONTOURS[3]);
        soften(CONTOURS[5]);
        soften(CONTOURS[6]);
        soften(CONTOURS[7]);
        soften(CONTOURS[14]);
        curve(CONTOURS[9], 0, -.48,
                -.48, -1.02, -.99, -.79, -.99, -.31,
                -.99, .15, -.56, .57, -.09, .90,
                -.026, .945, .026, .945, .09, .90,
                .56, .57, .99, .15, .99, -.31,
                .99, -.79, .48, -1.02, 0, -.48);
        soften(CONTOURS[28]);
        MaterialAvatarContours.copyTo(CONTOURS, SQUARE);
    }

    private ProfileAvatarShape() {}

    public static void write(Path path, int shape, float x, float y, float width, float height, float expand, float collapse) {
        write(path, CONTOURS[AvatarShapeIds.resolve(shape)], x, y, width, height, expand, collapse);
    }

    private static void write(Path path, float[] radius, float x, float y, float width, float height, float expand, float collapse) {
        path.rewind();
        if (width <= 0 || height <= 0) return;
        expand = Math.max(0, Math.min(1, expand));
        collapse = Math.max(0, Math.min(1, collapse));
        if (expand == 1f) {
            path.addRect(x, y, x + width, y + height, Path.Direction.CW);
            return;
        }
        for (int i = 0; i < SAMPLES; i++) {
            float r = radius[i] + (1f - radius[i]) * collapse;
            r += (SQUARE[i] - r) * expand;
            float px = x + width * .5f * (1f + X[i] * r);
            float py = y + height * .5f * (1f + Y[i] * r);
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
    }

    /** Retarget from the currently drawn contour, so fast changes never jump back to a preset. */
    public static final class Morph {
        private final Runnable invalidate;
        private final AnimatedFloat animation;
        private final float[] from, current;
        private int target, revision;
        private float fraction = 1f;

        public Morph(int shape, Runnable invalidate) {
            this.invalidate = invalidate;
            target = AvatarShapeIds.resolve(shape);
            from = CONTOURS[target].clone();
            current = CONTOURS[target].clone();
            animation = new AnimatedFloat(1f, invalidate, 0, MaterialMotion.EMPHASIS, CubicBezierInterpolator.EASE_OUT_QUINT);
        }

        public boolean select(int shape) {
            shape = AvatarShapeIds.resolve(shape);
            if (target == shape) return false;
            update();
            System.arraycopy(current, 0, from, 0, SAMPLES);
            target = shape;
            animation.force(0);
            fraction = 0;
            update();
            invalidate.run();
            return true;
        }

        /** Call before drawing; the revision also lets segmented rings cache PathMeasure. */
        public int update() {
            if (fraction == 1f) return revision;
            float progress = animation.set(1f, !MaterialMotion.enabled());
            if (progress != fraction) {
                fraction = progress;
                for (int i = 0; i < SAMPLES; i++) {
                    current[i] = from[i] + (CONTOURS[target][i] - from[i]) * progress;
                }
                revision++;
            }
            return revision;
        }

        public void write(Path path, float x, float y, float width, float height, float expand, float collapse) {
            ProfileAvatarShape.write(path, current, x, y, width, height, expand, collapse);
        }
    }

    private static float roundedSquare(float x, float y) {
        x = Math.abs(x);
        y = Math.abs(y);
        float straight = 1f / Math.max(x, y);
        float radius = .12f, center = 1f - radius;
        if (straight * Math.min(x, y) <= center) return straight;
        float projection = center * (x + y);
        return projection + (float) Math.sqrt(Math.max(0, projection * projection - 2 * center * center + radius * radius));
    }

    private static float petal(double angle, int petals, double depth, double phase) {
        return (float) (1 - depth + depth * Math.cos(petals * angle + phase));
    }

    /** Intersect the ray with its segment of a regular polygon, or an alternating-radius star. */
    private static float polygon(double angle, int sides, double inner, double phase) {
        double step = TURN / sides;
        double offset = (angle - phase + TURN) % TURN;
        int i = Math.min(sides - 1, (int) (offset / step));
        double a = offset - i * step;
        double r0 = i % 2 == 0 ? 1 : inner;
        double r1 = (i + 1) % 2 == 0 ? 1 : inner;
        return (float) (r0 * r1 * Math.sin(step) / (r0 * Math.sin(a) + r1 * Math.sin(step - a)));
    }

    private static void soften(float[] contour) {
        float[] source = contour.clone();
        for (int i = 0; i < SAMPLES; i++) {
            contour[i] = Math.min(SQUARE[i], (source[(i + SAMPLES - 2) % SAMPLES] + 2 * source[(i + SAMPLES - 1) % SAMPLES]
                    + 3 * source[i] + 2 * source[(i + 1) % SAMPLES] + source[(i + 2) % SAMPLES]) / 9f);
        }
    }

    private static void segment(float[] radii, double x, double y, double nextX, double nextY) {
        double ex = nextX - x, ey = nextY - y;
        for (int ray = 0; ray < SAMPLES; ray++) {
            double cross = X[ray] * ey - Y[ray] * ex;
            if (Math.abs(cross) < 1e-8) continue;
            double u = (Y[ray] * x - X[ray] * y) / cross;
            if (u >= -1e-6 && u <= 1 + 1e-6) {
                float r = (float) ((x * ey - y * ex) / cross);
                radii[ray] = Math.max(radii[ray], r);
            }
        }
    }

    /** Once per preset: sample its cubic contour, then find the edge along each common ray. */
    private static void curve(float[] radii, double startX, double startY, double... cubic) {
        double x = startX, y = startY;
        for (int segment = 0; segment < cubic.length; segment += 6) {
            double lastX = x, lastY = y;
            for (int i = 1; i <= 32; i++) {
                double t = i / 32.0, s = 1 - t;
                double nextX = s*s*s*x + 3*s*s*t*cubic[segment] + 3*s*t*t*cubic[segment + 2] + t*t*t*cubic[segment + 4];
                double nextY = s*s*s*y + 3*s*s*t*cubic[segment + 1] + 3*s*t*t*cubic[segment + 3] + t*t*t*cubic[segment + 5];
                segment(radii, lastX, lastY, nextX, nextY);
                lastX = nextX;
                lastY = nextY;
            }
            x = cubic[segment + 4];
            y = cubic[segment + 5];
        }
    }
}
