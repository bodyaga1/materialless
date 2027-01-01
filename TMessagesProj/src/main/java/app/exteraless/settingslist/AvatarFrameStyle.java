package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Region;
import android.os.Build;

import app.exteraless.features.BuiltInFeatures;

/** Draws in avatar coordinates, with the avatar contour already applied as a clip. UI thread only. */
public final class AvatarFrameStyle {
    private static final Paint STROKE = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path GAP = new Path();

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
        if (width <= 0 || height <= 0 || !(visibility > 0f)) return;
        int mode = AvatarFrameValues.mode(frame);
        if (mode == AvatarFrameValues.NONE) return;

        STROKE.setColor(blendColor(AvatarFrameValues.color(frame, themeAccent), tintColor, tintAmount));
        STROKE.setAlpha(Math.round(255 * Math.min(1f, visibility)));
        STROKE.setStyle(Paint.Style.STROKE);
        STROKE.setStrokeJoin(Paint.Join.MITER);
        float strokeWidth = dp(AvatarFrameValues.halfDp(frame));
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
                canvas.drawPath(contour, STROKE);
                canvas.restoreToCount(save);
                STROKE.setStrokeWidth(strokeWidth * .33f);
                canvas.drawPath(contour, STROKE);
                return;
            }
        }
        // Match the former Materialless white 5dp stroke exactly when not customized.
        STROKE.setStrokeWidth(strokeWidth);
        canvas.drawPath(contour, STROKE);
    }
}
