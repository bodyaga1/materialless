package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.core.graphics.ColorUtils;

import com.google.android.material.progressindicator.MateriallessCircularIndicator;

/** Flat expressive round-video indicator. Playback, seeking and recording own the clock. */
public final class RoundVideoPlaybackProgress {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final MateriallessCircularIndicator indicator;
    private final RectF arc = new RectF();

    public RoundVideoPlaybackProgress(Context context) {
        indicator = new MateriallessCircularIndicator(context);
    }

    public static int activeColor(int themeAccent) {
        // The ring sits on arbitrary media, not on the chat bubble. Keep the hue
        // recognizable and ensure a readable highlight alongside the dark rim.
        return ColorUtils.blendARGB(themeAccent | 0xff000000, Color.WHITE, .24f);
    }

    private static float clamp(float progress) {
        return Float.isNaN(progress) ? 0f : Math.max(0f, Math.min(1f, progress));
    }

    public void draw(Canvas canvas, RectF bounds, float progress, float oldProgress, float oldAlpha,
                     float opacity, int accent) {
        progress = clamp(progress);
        opacity = clamp(opacity);
        oldAlpha = clamp(oldAlpha);
        float radius = Math.min(bounds.width(), bounds.height()) / 2f;
        if (radius <= 0f || opacity <= 0f) return;

        int active = activeColor(accent);
        int muted = ColorUtils.blendARGB(active, 0xff111318, .66f);
        float stroke = dpf2(4f);
        if (oldAlpha < 1f) drawRing(canvas, bounds, radius, progress, opacity * (1f - oldAlpha),
                stroke, active, muted);
        if (oldAlpha > 0f) drawRing(canvas, bounds, radius, clamp(oldProgress), opacity * oldAlpha,
                stroke, active, muted);
    }

    public void drawRecording(Canvas canvas, RectF bounds, float progress, float opacity, int accent) {
        draw(canvas, bounds, progress, 0f, 0f, opacity, accent);
    }

    /** For non-circular camera masks, keep the progress below the shape rather than wrapping a phantom circle. */
    public void drawShapedRecording(Canvas canvas, RectF bounds, float progress, float opacity,
                                    int accent, boolean expressive) {
        progress = clamp(progress);
        final float radius = Math.min(bounds.width(), bounds.height()) / 2f;
        if (radius <= 0f || opacity <= 0f) return;
        final float cx = bounds.centerX(), cy = bounds.centerY();
        arc.set(cx - radius, cy - radius, cx + radius, cy + radius);
        final int active = activeColor(accent);
        final int muted = ColorUtils.blendARGB(active, 0xff111318, .66f);
        final float stroke = dpf2(expressive ? 4f : 3f);
        final float start = 128f - 76f * progress;
        if (!expressive) {
            configure(muted, opacity * .88f, stroke);
            canvas.drawArc(arc, 52f, 76f, false, paint);
            if (progress > 0f) {
                configure(active, opacity, stroke);
                canvas.drawArc(arc, start, 76f * progress, false, paint);
            }
            return;
        }
        float gap = splitGap(radius, progress, 76f);
        if (progress < 1f) drawSegment(canvas, 52f, start - gap / 2f, stroke,
                muted, opacity * .88f, false);
        if (progress > 0f) drawSegment(canvas, start + gap / 2f, 128f, stroke,
                active, opacity, false);
    }

    private static float splitGap(float radius, float progress, float sweep) {
        float shortest = (float) Math.toRadians(sweep) * radius * Math.min(progress, 1f - progress);
        return (float) Math.toDegrees(Math.min(dpf2(4f), shortest * .45f) / radius);
    }

    private void drawRing(Canvas canvas, RectF bounds, float radius, float progress, float opacity,
                          float stroke, int active, int muted) {
        if (opacity <= 0f) return;
        float cx = bounds.centerX(), cy = bounds.centerY();
        arc.set(cx - radius, cy - radius, cx + radius, cy + radius);
        if (progress <= 0f || progress >= 1f) {
            drawSegment(canvas, -90f, 270f, stroke, progress >= 1f ? active : muted,
                    opacity * (progress >= 1f ? 1f : .88f), progress >= 1f);
            return;
        }
        float gap = splitGap(radius, progress, 360f);
        float middle = -90f + 360f * progress;
        drawSegment(canvas, middle + gap / 2f, 270f - gap / 2f, stroke,
                muted, opacity * .88f, false);
        drawSegment(canvas, -90f + gap / 2f, middle - gap / 2f, stroke,
                active, opacity, true);
    }

    private void configure(int color, float alpha, float stroke) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        paint.setAlpha(Math.round(255f * clamp(alpha)));
    }

    private void drawSegment(Canvas canvas, float from, float to,
                             float stroke, int color, float opacity, boolean highlight) {
        if (to <= from || opacity <= 0f) return;
        // Let the official Material delegate clip its own rounded ends. A slim
        // contrast rim keeps the active color readable over bright media.
        if (highlight) {
            configure(Color.BLACK, opacity * .38f, stroke + dpf2(.7f));
            indicator.drawArc(canvas, arc, from, to - from, paint);
        }
        configure(color, opacity, stroke);
        indicator.drawArc(canvas, arc, from, to - from, paint);
    }

    public void drawThumb(Canvas canvas, float x, float y, float radius, float opacity, int accent) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        paint.setAlpha(Math.round(100f * clamp(opacity)));
        canvas.drawCircle(x, y, radius + dpf2(.7f), paint);
        paint.setColor(activeColor(accent));
        paint.setAlpha(Math.round(255f * clamp(opacity)));
        canvas.drawCircle(x, y, radius, paint);
    }
}
