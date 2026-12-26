package app.exteraless.settingslist;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.widget.FrameLayout;

import app.exteraless.appearance.MaterialMotion;
import org.telegram.ui.Components.CubicBezierInterpolator;

/** A stable-size icon surface whose outline morphs without replacing its view or background. */
public final class MorphingBadgeView extends FrameLayout {
    public static final int IDLE = 0, CHECKING = 1, AVAILABLE = 2;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] from = new float[96], radii = new float[96], target = new float[96];
    private ValueAnimator animator;
    private int status = -1;
    private boolean ambient;

    public MorphingBadgeView(Context context) {
        super(context);
        setWillNotDraw(false);
        setStatus(IDLE, false);
    }

    public void setColor(int color) {
        paint.setColor(color | 0xff000000);
        invalidate();
    }

    public void setAmbient(boolean value) { ambient = value; }

    public void setStatus(int next, boolean animate) {
        if (status == next) return;
        status = next;
        if (animator != null) animator.cancel();
        System.arraycopy(radii, 0, from, 0, radii.length);
        for (int i = 0; i < target.length; i++) {
            double angle = 2 * Math.PI * i / target.length;
            target[i] = radius(next, angle);
        }
        if (!animate || !isAttachedToWindow() || !MaterialMotion.enabled()) {
            System.arraycopy(target, 0, radii, 0, radii.length);
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(520);
        animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        animator.addUpdateListener(a -> interpolate((float) a.getAnimatedValue()));
        animator.start();
    }

    static float radius(int state, double angle) {
        return (float) (.84 + (state == CHECKING ? .055 : .10)
                * Math.cos((state == AVAILABLE ? 8 : state == CHECKING ? 3 : 4) * angle
                + (state == CHECKING ? Math.PI / 2 : 0)));
    }

    private void interpolate(float progress) {
        for (int i = 0; i < radii.length; i++) radii[i] = from[i] + (target[i] - from[i]) * progress;
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startAmbient();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) startAmbient();
        else if (animator != null) animator.cancel();
    }

    private void startAmbient() {
        if (!ambient || getWindowVisibility() != VISIBLE || !MaterialMotion.enabled()) return;
        if (animator != null) animator.cancel();
        for (int i = 0; i < radii.length; i++) {
            double angle = 2 * Math.PI * i / radii.length;
            from[i] = radius(IDLE, angle);
            target[i] = radius(CHECKING, angle);
        }
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(3600);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setRepeatMode(ValueAnimator.REVERSE);
        animator.addUpdateListener(a -> interpolate((float) a.getAnimatedValue()));
        animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        animator = null;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f, cy = getHeight() / 2f, size = Math.min(cx, cy);
        path.rewind();
        for (int i = 0; i < radii.length; i++) {
            double angle = 2 * Math.PI * i / radii.length - Math.PI / 2;
            float x = cx + size * radii[i] * (float) Math.cos(angle);
            float y = cy + size * radii[i] * (float) Math.sin(angle);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        canvas.drawPath(path, paint);
    }
}
