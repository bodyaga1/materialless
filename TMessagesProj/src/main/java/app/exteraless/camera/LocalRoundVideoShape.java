package app.exteraless.camera;

import android.graphics.Canvas;
import android.graphics.Path;

import org.telegram.messenger.MessagesController;
import org.telegram.utils.roundvideo.RoundVideoShapes;

/** Local display preference only. Layer 237 still sends ordinary round video messages. */
public final class LocalRoundVideoShape {
    private static final String KEY = "materiallessLocalRoundVideoShape";
    private static int selected = -1;

    private LocalRoundVideoShape() {}

    public static int normalize(int shape) {
        return shape >= RoundVideoShapes.CIRCLE && shape < RoundVideoShapes.COUNT ? shape : RoundVideoShapes.CIRCLE;
    }

    public static int selected() {
        if (selected < 0) {
            try {
                selected = normalize(MessagesController.getGlobalMainSettings().getInt(KEY, RoundVideoShapes.CIRCLE));
            } catch (ClassCastException invalidPreference) {
                selected = RoundVideoShapes.CIRCLE;
            }
        }
        return selected;
    }

    public static void select(int shape) {
        selected = normalize(shape);
        MessagesController.getGlobalMainSettings().edit().putInt(KEY, selected).apply();
    }

    public static void cycle() {
        select((selected() + 1) % RoundVideoShapes.COUNT);
    }

    /** The upstream contours fit inside the original circle, avoiding uncovered pixels and extra crop. */
    public static final class Mask {
        private final Path path = new Path();
        private int shape = -1;
        private float x, y, radius;

        public void clipMorph(Canvas canvas, float[] profile, float left, float top, float width, float height) {
            if (width <= 0f || height <= 0f) return;
            shape = -1;
            RoundVideoShapes.outline(path, profile, left + width * .5f, top + height * .5f,
                    Math.min(width, height) * .5f);
            canvas.clipPath(path);
        }

        public boolean clip(Canvas canvas, int requested, float left, float top, float width, float height) {
            final int nextShape = normalize(requested);
            if (nextShape == RoundVideoShapes.CIRCLE || width <= 0f || height <= 0f) return false;
            final float cx = left + width * .5f, cy = top + height * .5f, r = Math.min(width, height) * .5f;
            if (shape != nextShape || x != cx || y != cy || radius != r) {
                shape = nextShape;
                x = cx;
                y = cy;
                radius = r;
                RoundVideoShapes.outline(path, RoundVideoShapes.profile(shape), cx, cy, r);
            }
            canvas.clipPath(path);
            return true;
        }
    }
}
