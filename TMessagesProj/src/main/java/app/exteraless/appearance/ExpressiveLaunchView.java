package app.exteraless.appearance;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ContextThemeWrapper;

import androidx.core.graphics.ColorUtils;

import com.google.android.material.loadingindicator.LoadingIndicator;
import com.google.android.material.loadingindicator.LoadingIndicatorDrawable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

import java.util.function.BooleanSupplier;

/** The reference's Material 3 LoadingIndicator with the requested soft theme glow. No media or load task of its own. */
public final class ExpressiveLaunchView extends View {
    // Never block a slow/offline chat list indefinitely. It retains its native loading UI.
    private static final long MAX_WAIT_MS = 1400;
    // Native Material advances every 650 ms. Two visible steps show the cookie,
    // polygon and beginning of the next morph even for an already cached chat list.
    private static final long MIN_VISIBLE_MS = 1300;
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RadialGradient glow;
    private final LoadingIndicator indicator;
    private final LoadingIndicatorDrawable indicatorDrawable;
    private final int background, accent;
    private final BooleanSupplier safe, ready;
    private final Runnable finished;
    private final int exitMs;
    private long started = -1, exitStarted = -1;
    private boolean done, awaitingSystemSplash;
    private boolean indicatorVisible, indicatorAnimating;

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
        background = ColorUtils.blendARGB(canvas, primary, dark ? .07f : .13f);
        // Keep the solid, legible native shape separate from the soft theme glow.
        final int contrastAccent = ColorUtils.blendARGB(primary, ink, .72f);
        accent = ColorUtils.calculateContrast(primary, background) >= 3 ? primary
                : ColorUtils.calculateContrast(contrastAccent, background) >= 3 ? contrastAccent : ink;
        // Material 1.14 already implements SoftBurst → Cookie9 → Pentagon → Pill →
        // Sunny → Cookie4 → Oval with spring morphs and continuous rotation.
        indicator = new LoadingIndicator(new ContextThemeWrapper(context,
                com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar));
        indicator.setIndicatorColor(accent);
        indicator.setContainerColor(ColorUtils.setAlphaComponent(accent, 58));
        indicatorDrawable = indicator.getDrawable();
        indicatorDrawable.setVisible(false, false, false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(finished != null);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        // Reference: a circular plate around 13.4% of portrait width, and a
        // morph about two thirds of its diameter. Native Material draws both.
        final int containerSize = Math.max(1, Math.min(AndroidUtilities.dp(60),
                Math.round(Math.min(w * .134f, h * .27f))));
        final int indicatorSize = Math.max(1, Math.round(containerSize * .68f));
        indicator.setIndicatorSize(indicatorSize);
        indicator.setContainerWidth(containerSize);
        indicator.setContainerHeight(containerSize);
        final int left = (w - containerSize) / 2, top = (h - containerSize) / 2;
        indicatorDrawable.setBounds(left, top, left + containerSize, top + containerSize);
        glow = new RadialGradient(w / 2f, h / 2f, Math.min(w, h) * .63f,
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
        // A single temporary compositing layer during the reveal; the library
        // draws the exact native Material shape and animation in the center.
        int layer = progress > 0f ? canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(opacity * 255)) : -1;
        canvas.drawColor(background);
        if (glow != null) {
            glowPaint.setShader(glow);
            canvas.drawRect(0, 0, getWidth(), getHeight(), glowPaint);
            glowPaint.setShader(null);
        }
        updateIndicator(motion && !awaitingSystemSplash);
        indicatorDrawable.draw(canvas);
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
        stopIndicator();
        setClickable(true);
        invalidate();
    }

    private void updateIndicator(boolean animate) {
        if (!indicatorVisible || indicatorAnimating != animate) {
            indicatorVisible = true;
            indicatorAnimating = animate;
            indicatorDrawable.setVisible(true, false, animate);
        }
    }

    private void stopIndicator() {
        if (indicatorVisible) {
            indicatorVisible = indicatorAnimating = false;
            indicatorDrawable.setVisible(false, false, false);
        }
    }

    @Override protected boolean verifyDrawable(Drawable who) {
        return who == indicatorDrawable || super.verifyDrawable(who);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        indicatorDrawable.setCallback(this);
    }

    @Override protected void onDetachedFromWindow() {
        stopIndicator();
        indicatorDrawable.setCallback(null);
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (indicatorDrawable == null) return;
        if (visibility != VISIBLE) stopIndicator();
        else if (!done) invalidate();
    }

    private void complete() {
        done = true;
        stopIndicator();
        setClickable(false);
        // Never mutate the parent hierarchy from inside its draw pass.
        if (finished != null) post(finished);
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (indicatorDrawable == null) return;
        if (visibility != VISIBLE) stopIndicator();
        else if (!done) invalidate();
    }
}
