package app.exteraless.appearance;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

import java.util.function.BooleanSupplier;

/** A theme-colored, compact expressive loading shape; no branding or load task of its own. */
public final class ExpressiveLaunchView extends View {
    // Never block a slow/offline chat list indefinitely. It retains its native loading UI.
    private static final long MAX_WAIT_MS = 1400;
    // Even an already cached chat list receives one legible morph before the reveal.
    private static final long MIN_VISIBLE_MS = 380;
    private static final int SAMPLES = 72;
    private static final int[] LOBES = {8, 5, 2, 4};
    private static final float[] AMPLITUDES = {.1f, .14f, .2f, .12f};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final int background, accent;
    private final BooleanSupplier safe, ready;
    private final Runnable finished;
    private final int exitMs;
    private RadialGradient glow;
    private long started = -1, exitStarted = -1;
    private boolean done, awaitingSystemSplash;

    /** The preview uses the same geometry/colors without taking over startup. */
    public ExpressiveLaunchView(Context context, Theme.ResourcesProvider provider) {
        this(context, provider, null, null, null, 0);
    }

    public ExpressiveLaunchView(Context context, Theme.ResourcesProvider provider,
                                BooleanSupplier safe, BooleanSupplier ready, Runnable finished, int exitMs) {
        super(context);
        this.safe = safe;
        this.ready = ready;
        this.finished = finished;
        this.exitMs = Math.max(100, Math.min(420, exitMs));
        final int canvas = Theme.getColor(Theme.key_windowBackgroundWhite, provider) | 0xff000000;
        final int primary = Theme.getColor(Theme.key_featuredStickers_addButton, provider) | 0xff000000;
        final int ink = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider) | 0xff000000;
        final boolean dark = ColorUtils.calculateLuminance(canvas) < .45;
        background = ColorUtils.blendARGB(canvas, primary, dark ? .07f : .035f);
        // Theme accents can be hand-picked to match the background. Keep the small indicator legible.
        accent = ColorUtils.calculateContrast(primary, background) >= 3
                ? primary : ColorUtils.blendARGB(primary, ink, .72f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(finished != null);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        glow = new RadialGradient(w / 2f, h / 2f,
                Math.min(w, h) * .63f,
                new int[]{ColorUtils.setAlphaComponent(accent, 46), ColorUtils.setAlphaComponent(accent, 15), ColorUtils.setAlphaComponent(accent, 0)},
                new float[]{0f, .42f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (done) return;
        final long now = SystemClock.uptimeMillis();
        final boolean preview = finished == null;
        final boolean motion = MaterialMotion.previewAllowed();
        if (started < 0) started = now;
        if (!preview && (!motion || !safe.getAsBoolean())) {
            complete();
            return;
        }
        // Do not fade behind Android's starting window. Some OEMs never dispatch the
        // handover callback; use the same bounded wait as the normal offline path.
        if (awaitingSystemSplash && now - started >= MAX_WAIT_MS) awaitingSystemSplash = false;
        // Hold only for a brief visible morph when data is already ready.
        if (!preview && !awaitingSystemSplash && exitStarted < 0 && now - started >= MIN_VISIBLE_MS
                && (ready.getAsBoolean() || now - started >= MAX_WAIT_MS)) {
            exitStarted = now;
        }
        final float progress = exitStarted < 0 ? 0f : Math.min(1f, (now - exitStarted) / (float) exitMs);
        if (!preview && progress >= 1f) {
            complete();
            return;
        }
        final float ease = 1f - (1f - progress) * (1f - progress) * (1f - progress);
        final float opacity = 1f - ease;
        if (!preview && isClickable() && progress > .65f) setClickable(false);
        final float cx = getWidth() / 2f, cy = getHeight() / 2f;
        final float radius = Math.min(AndroidUtilities.dp(11), Math.min(cx, cy) * .4f);
        // One compositing layer only during the exit; while loading all drawing is opaque.
        int layer = progress > 0f ? canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(opacity * 255)) : -1;
        canvas.drawColor(background);
        if (glow != null) {
            paint.setShader(glow);
            paint.setAlpha(255);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            paint.setShader(null);
        }
        paint.setColor(ColorUtils.setAlphaComponent(accent, 41));
        canvas.drawCircle(cx, cy, radius * 1.48f, paint);
        final float elapsed = motion ? (now - started) : 0f;
        final float phase = elapsed / 430f % LOBES.length;
        final int before = (int) phase, after = (before + 1) % LOBES.length;
        final float step = phase - before;
        final float blend = step * step * (3f - 2f * step);
        final float rotation = elapsed / 1450f;
        shape.rewind();
        for (int i = 0; i < SAMPLES; i++) {
            final double angle = 2 * Math.PI * i / SAMPLES;
            final double local = angle - rotation;
            final float a = radiusAt(before, local), b = radiusAt(after, local);
            final float r = radius * (.86f + a + (b - a) * blend);
            final float x = cx + r * (float) Math.cos(angle);
            final float y = cy + r * (float) Math.sin(angle);
            if (i == 0) shape.moveTo(x, y); else shape.lineTo(x, y);
        }
        shape.close();
        paint.setColor(accent);
        canvas.drawPath(shape, paint);
        if (layer >= 0) canvas.restoreToCount(layer);
        if (motion && isShown() && getWindowVisibility() == VISIBLE) postInvalidateOnAnimation();
    }

    public void awaitSystemSplash() {
        if (finished != null && !done) awaitingSystemSplash = true;
    }

    public void onSystemSplashReleased() {
        if (finished == null || done) return;
        awaitingSystemSplash = false;
        started = exitStarted = -1;
        setClickable(true);
        invalidate();
    }

    static float radiusAt(int shape, double angle) {
        return AMPLITUDES[shape] * (float) Math.cos(LOBES[shape] * angle);
    }

    private void complete() {
        done = true;
        setClickable(false);
        // Never mutate the parent hierarchy from inside its draw pass.
        if (finished != null) post(finished);
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && !done) invalidate();
    }
}
