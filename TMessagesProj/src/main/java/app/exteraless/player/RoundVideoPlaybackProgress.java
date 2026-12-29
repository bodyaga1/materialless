package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import app.exteraless.appearance.MaterialMotion;

/** Expressive round-video ring. Does not own playback, seeking, or recording. */
public final class RoundVideoPlaybackProgress {
    private static final float TAU = (float) (Math.PI * 2);
    private static final float WAVE_AMPLITUDE_DP = 1.6f;
    private static final float WAVE_LENGTH_DP = 17f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wave = new Path();
    private final RectF arc = new RectF();
    private final Rect visibleRect = new Rect();
    private int account = -1;
    private long dialogId;
    private int messageId;
    private float waveAmount;
    private float phase;
    private float lastProgress = Float.NaN;
    private long lastFrame;
    private long lastAdvance;

    public void bind(int account, long dialogId, int messageId) {
        if (this.account != account || this.dialogId != dialogId || this.messageId != messageId) {
            this.account = account;
            this.dialogId = dialogId;
            this.messageId = messageId;
            resetMotion();
        }
    }

    public void resetMotion() {
        waveAmount = 0f;
        phase = 0f;
        lastFrame = lastAdvance = 0;
        lastProgress = Float.NaN;
    }

    /** Motion is driven by actual advancing progress, not the player merely being selected. */
    private boolean updateWave(long now, boolean animate, boolean playing, float progress) {
        if (!animate) {
            resetMotion();
            return false;
        }
        if (Float.isNaN(lastProgress) || progress != lastProgress) {
            lastAdvance = now;
            lastProgress = progress;
        }
        boolean advancing = playing && progress > 0f && progress < 1f && now - lastAdvance <= 320;
        float dt = lastFrame == 0 ? 0f : Math.min(48f, Math.max(0, now - lastFrame));
        lastFrame = now;
        waveAmount = Math.max(0f, Math.min(1f, waveAmount + (advancing ? dt : -dt) / 180f));
        if (advancing) phase = (phase - dt * TAU / 950f) % TAU;
        else if (waveAmount == 0f) lastFrame = 0;
        return advancing || waveAmount > 0f;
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
                     float opacity, float pause, float waveLimit, int accent, View host,
                     boolean playing, boolean mediaVisible) {
        progress = clamp(progress);
        opacity = clamp(opacity);
        oldAlpha = clamp(oldAlpha);
        float radius = Math.min(bounds.width(), bounds.height()) / 2f;
        if (radius <= 0f || opacity <= 0f) {
            resetMotion();
            return;
        }

        // Check the actual cell's clipped area. Recycled/offscreen cells never schedule a frame.
        boolean animate = mediaVisible && waveLimit > 0f
                && host.isAttachedToWindow() && host.isShown()
                && host.getWindowVisibility() == View.VISIBLE && host.getLocalVisibleRect(visibleRect)
                && bounds.left < visibleRect.right && bounds.right > visibleRect.left
                && bounds.top < visibleRect.bottom && bounds.bottom > visibleRect.top
                && MaterialMotion.enabled();
        if (updateWave(SystemClock.uptimeMillis(), animate, playing, progress)) {
            host.postInvalidateOnAnimation();
        }

        int active = activeColor(accent);
        int muted = ColorUtils.blendARGB(active, 0xff111318, .66f);
        float stroke = dpf2(3f) + dpf2(1.5f) * clamp(pause);
        float amplitude = Math.min(dpf2(WAVE_AMPLITUDE_DP), Math.max(0f, waveLimit))
                * waveAmount * waveAmount * (3f - 2f * waveAmount);
        if (oldAlpha < 1f) drawRing(canvas, bounds, radius, progress, opacity * (1f - oldAlpha),
                stroke, amplitude, active, muted);
        if (oldAlpha > 0f) drawRing(canvas, bounds, radius, clamp(oldProgress), opacity * oldAlpha,
                stroke, 0f, active, muted);
    }

    /** Compact chat-header voice/round mini-player ring. Uses the same motion and angular
     * geometry as the media ring, but no dark contrast rim over this already-themed surface. */
    public void drawCompact(Canvas canvas, RectF bounds, float progress, float opacity,
                            int color, View host, boolean playing) {
        progress = clamp(progress);
        opacity = clamp(opacity);
        float radius = Math.min(bounds.width(), bounds.height()) / 2f;
        if (radius <= 0f || opacity <= 0f) {
            resetMotion();
            return;
        }
        boolean animate = host.isAttachedToWindow() && host.isShown()
                && host.getWindowVisibility() == View.VISIBLE && host.getLocalVisibleRect(visibleRect)
                && bounds.left < visibleRect.right && bounds.right > visibleRect.left
                && bounds.top < visibleRect.bottom && bounds.bottom > visibleRect.top
                && MaterialMotion.enabled();
        if (updateWave(SystemClock.uptimeMillis(), animate, playing, progress)) {
            host.postInvalidateOnAnimation();
        }
        float cx = bounds.centerX(), cy = bounds.centerY();
        arc.set(cx - radius, cy - radius, cx + radius, cy + radius);
        float stroke = dpf2(2.2f);
        float amplitude = dpf2(1.2f) * waveAmount * waveAmount * (3f - 2f * waveAmount);
        float wavelength = dpf2(12f);
        if (progress <= 0f || progress >= 1f) {
            // At true completion the whole elapsed wave decays into a circle during
            // the outgoing row animation, not an abrupt switch to a flat ring.
            configure(color, opacity * (progress >= 1f ? 1f : .23f), stroke);
            if (progress >= 1f && amplitude > 0f) {
                buildWave(cx, cy, radius, -90f, 270f, TAU * radius, amplitude, wavelength);
                canvas.drawPath(wave, paint);
            } else {
                canvas.drawCircle(cx, cy, radius, paint);
            }
            return;
        }
        float gap = splitGap(radius, progress);
        float middle = -90f + 360f * progress;
        drawSegment(canvas, cx, cy, radius, middle + gap / 2f, 270f - gap / 2f,
                stroke, 0f, color, opacity * .23f, false, false, wavelength);
        drawSegment(canvas, cx, cy, radius, -90f + gap / 2f, middle - gap / 2f,
                stroke, amplitude, color, opacity, true, false, wavelength);
    }

    /** Same contour and motion for recording, using its native duration and alpha. */
    public void drawRecording(Canvas canvas, RectF bounds, float progress, float opacity,
                              int accent, View host, boolean recording) {
        if (!recording) resetMotion();
        draw(canvas, bounds, progress, 0f, 0f, opacity, 0f, dpf2(WAVE_AMPLITUDE_DP),
                accent, host, recording, true);
    }

    private static float splitGap(float radius, float progress) {
        float shortest = TAU * radius * Math.min(progress, 1f - progress);
        return (float) Math.toDegrees(Math.min(dpf2(2f), shortest * .45f) / radius);
    }

    private void drawRing(Canvas canvas, RectF bounds, float radius, float progress, float opacity,
                          float stroke, float amplitude, int active, int muted) {
        if (opacity <= 0f) return;
        float cx = bounds.centerX(), cy = bounds.centerY();
        arc.set(cx - radius, cy - radius, cx + radius, cy + radius);
        if (progress <= 0f || progress >= 1f) {
            if (progress >= 1f) {
                configure(Color.BLACK, opacity * .38f, stroke + dpf2(.7f));
                canvas.drawCircle(cx, cy, radius, paint);
            }
            configure(progress >= 1f ? active : muted, opacity * (progress >= 1f ? 1f : .88f), stroke);
            canvas.drawCircle(cx, cy, radius, paint);
            return;
        }
        float gap = splitGap(radius, progress);
        float middle = -90f + 360f * progress;
        drawSegment(canvas, cx, cy, radius, middle + gap / 2f, 270f - gap / 2f, stroke,
                0f, muted, opacity * .88f, false, false, dpf2(WAVE_LENGTH_DP));
        drawSegment(canvas, cx, cy, radius, -90f + gap / 2f, middle - gap / 2f, stroke,
                amplitude, active, opacity, true, true, dpf2(WAVE_LENGTH_DP));
    }

    private void configure(int color, float alpha, float stroke) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        paint.setAlpha(Math.round(255f * clamp(alpha)));
    }

    private void drawSegment(Canvas canvas, float cx, float cy, float radius, float from, float to,
                             float stroke, float amplitude, int color, float opacity, boolean highlight,
                             boolean contrastRim, float wavelength) {
        float length = (float) Math.toRadians(to - from) * radius;
        if (length <= 0f || opacity <= 0f) return;
        // The round cap must fit within the segment, including at the seam.
        stroke = Math.min(stroke, length);
        float capAngle = (float) Math.toDegrees(stroke / 2f / radius);
        float start = from + capAngle, end = to - capAngle;
        float innerLength = (float) Math.toRadians(end - start) * radius;
        if (innerLength <= .01f) {
            float angle = (float) Math.toRadians((from + to) / 2f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            paint.setAlpha(Math.round(255f * clamp(opacity)));
            canvas.drawCircle(cx + radius * (float) Math.cos(angle), cy + radius * (float) Math.sin(angle), stroke / 2f, paint);
            return;
        }
        boolean useWave = highlight && amplitude > 0f && innerLength >= dpf2(8f);
        if (useWave) buildWave(cx, cy, radius, start, end, innerLength, amplitude, wavelength);
        if (contrastRim) {
            // A slim contrast rim keeps the active color readable over bright and dark frames.
            configure(Color.BLACK, opacity * .38f, stroke + dpf2(.7f));
            if (useWave) canvas.drawPath(wave, paint);
            else canvas.drawArc(arc, start, end - start, false, paint);
        }
        configure(color, opacity, stroke);
        if (useWave) canvas.drawPath(wave, paint);
        else canvas.drawArc(arc, start, end - start, false, paint);
    }

    private void buildWave(float cx, float cy, float radius, float start, float end,
                           float length, float amplitude, float wavelength) {
        wave.rewind();
        float step = Math.max(1f, dpf2(.8f));
        // The elapsed wave travels all the way to its caps. Only radius changes.
        int cycles = Math.max(1, Math.round(TAU * radius / wavelength));
        float startAngle = (float) Math.toRadians(start);
        for (float distance = 0f; ; distance += step) {
            boolean last = distance >= length;
            float angle = last ? (float) Math.toRadians(end) : startAngle + distance / radius;
            float r = radius + amplitude * (float) Math.sin(phase + (angle + TAU / 4f) * cycles);
            point(cx, cy, r, angle, distance == 0f);
            if (last) break;
        }
    }

    private void point(float cx, float cy, float radius, float angle, boolean first) {
        float x = cx + radius * (float) Math.cos(angle), y = cy + radius * (float) Math.sin(angle);
        if (first) wave.moveTo(x, y);
        else wave.lineTo(x, y);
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
