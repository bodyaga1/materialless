package org.telegram.ui.Components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.LinearInterpolator;

import app.exteraless.appicons.AppIcons;

import org.telegram.messenger.R;
import org.telegram.ui.LauncherIconController.LauncherIcon;

/**
 * Логотип приложения: тёмный круг, печенька и значок по центру.
 * Печенька вращается без остановки, значок остаётся на месте.
 * Рисунок зависит от выбранной иконки приложения.
 */
public class SpinningLogoView extends View {

    public static final int BACKGROUND_COLOR = 0xFF1B1A16;

    /** Слои логотипа для одной иконки приложения. */
    public static final class LogoSet {
        public final int cookie;
        public final int glyph;
        public final int about;
        public final int background;
        /** Плитка для списка настроек: печенька с вырезанным значком, одним цветом. */
        public final int tile;

        LogoSet(int cookie, int glyph, int about, int background, int tile) {
            this.cookie = cookie;
            this.glyph = glyph;
            this.about = about;
            this.background = background;
            this.tile = tile;
        }
    }

    private static final LogoSet MATERIALLESS = new LogoSet(R.drawable.ml_materialless_cookie, R.drawable.ml_materialless_glyph, R.drawable.ml_materialless_about, 0xFF1B1A16, R.drawable.ml_tile_materialless);
    private static final LogoSet MATERIALLESS_LIGHT = new LogoSet(R.drawable.ml_materialless_light_cookie, R.drawable.ml_materialless_light_glyph, R.drawable.ml_materialless_light_about, 0xFFE9D4B7, R.drawable.ml_tile_materialless_light);
    private static final LogoSet EXTERAGRAM = new LogoSet(R.drawable.ml_exteragram_cookie, R.drawable.ml_exteragram_glyph, R.drawable.ml_exteragram_about, 0xFF1C1B16, R.drawable.ml_tile_exteragram);
    private static final LogoSet EXTERALESS_OLD = new LogoSet(R.drawable.ml_exteraless_old_cookie, R.drawable.ml_exteraless_old_glyph, R.drawable.ml_exteraless_old_about, 0xFF161511, R.drawable.ml_tile_exteraless_old);
    private static final LogoSet AYUGRAM = new LogoSet(R.drawable.ml_ayugram_cookie, R.drawable.ml_ayugram_glyph, R.drawable.ml_ayugram_about, 0xFF171611, R.drawable.ml_tile_ayugram);
    private static final LogoSet NEWYEAR = new LogoSet(R.drawable.ml_newyear_cookie, R.drawable.ml_newyear_glyph, R.drawable.ml_newyear_about, 0xFF0F2B24, R.drawable.ml_tile_newyear);
    private static final LogoSet CHERRYGRAM = new LogoSet(R.drawable.ml_cherrygram_cookie, R.drawable.ml_cherrygram_glyph, R.drawable.ml_cherrygram_about, 0xFF171611, R.drawable.ml_tile_cherrygram);

    /** Набор слоёв для иконки, которая сейчас выбрана у приложения. */
    public static LogoSet currentSet() {
        try {
            LauncherIcon icon = AppIcons.current();
            switch (icon) {
                case MATERIALLESS_LIGHT:
                    return MATERIALLESS_LIGHT;
                case EXTERAGRAM:
                    return EXTERAGRAM;
                case EXTERALESS_OLD:
                    return EXTERALESS_OLD;
                case AYUGRAM:
                    return AYUGRAM;
                case CHERRYGRAM:
                    return CHERRYGRAM;
                case NEWYEAR:
                    return NEWYEAR;
                default:
                    return MATERIALLESS;
            }
        } catch (Throwable ignore) {
            return MATERIALLESS;
        }
    }

    private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable cookie;
    private final Drawable glyph;
    private final long periodMs;
    private ValueAnimator animator;
    private float angle;
    private boolean drawCircle = true;
    private float logoAlpha = 1f;

    public SpinningLogoView(Context context, long periodMs) {
        super(context);
        this.periodMs = periodMs;
        LogoSet set = currentSet();
        circlePaint.setColor(set.background);
        cookie = context.getResources().getDrawable(set.cookie).mutate();
        glyph = context.getResources().getDrawable(set.glyph).mutate();
        cookie.setFilterBitmap(true);
        glyph.setFilterBitmap(true);
    }

    /** Прозрачность печеньки и значка (для плавного исчезновения заставки). */
    public void setLogoAlpha(float alpha) {
        logoAlpha = Math.max(0f, Math.min(1f, alpha));
        final int a = Math.round(logoAlpha * 255);
        cookie.setAlpha(a);
        glyph.setAlpha(a);
        invalidate();
    }

    /** Без подложки-круга: нужно там, где фон за логотипом и так того же цвета. */
    public void setDrawCircle(boolean value) {
        drawCircle = value;
        invalidate();
    }

    public static int currentBackground() {
        return currentSet().background;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cookie.setBounds(0, 0, w, h);
        glyph.setBounds(0, 0, w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        if (drawCircle) {
            canvas.drawCircle(cx, cy, Math.min(cx, cy), circlePaint);
        }
        canvas.save();
        canvas.rotate(angle, cx, cy);
        cookie.draw(canvas);
        canvas.restore();
        glyph.draw(canvas);
    }

    private void start() {
        if (animator != null) {
            return;
        }
        animator = ValueAnimator.ofFloat(angle, angle + 360f);
        animator.setDuration(periodMs);
        animator.setInterpolator(new LinearInterpolator());
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.addUpdateListener(a -> {
            angle = ((float) a.getAnimatedValue()) % 360f;
            invalidate();
        });
        animator.start();
    }

    private void stop() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) {
            start();
        } else if (visibility != VISIBLE) {
            stop();
        }
    }
}
