package app.exteraless.settingslist;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.ContextThemeWrapper;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import com.google.android.material.loadingindicator.LoadingIndicator;
import com.google.android.material.loadingindicator.LoadingIndicatorDrawable;

import app.exteraless.appearance.MaterialMotion;

/** The native Material loading morph behind a stationary hero icon, without its circular plate. */
public final class MorphingBadgeView extends FrameLayout {
    private final LoadingIndicator indicator;
    private final LoadingIndicatorDrawable drawable;
    private final Paint staticPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path staticPath = new Path();
    private final Rect visibleRect = new Rect();
    private final ViewTreeObserver.OnScrollChangedListener scrollListener = this::syncMorph;
    private ViewTreeObserver observer;
    private boolean animating;
    private int size, color;

    public MorphingBadgeView(Context context) {
        super(context);
        setWillNotDraw(false);
        // Same Material 1.14 shape sequence as ExpressiveLaunchView.
        indicator = new LoadingIndicator(new ContextThemeWrapper(context,
                com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar));
        indicator.setContainerColor(Color.TRANSPARENT);
        drawable = indicator.getDrawable();
        drawable.setVisible(false, false, false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setColor(int color) {
        int opaque = color | 0xff000000;
        if (this.color == opaque) return;
        this.color = opaque;
        staticPaint.setColor(opaque);
        indicator.setIndicatorColor(opaque);
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        size = Math.max(0, Math.round(Math.min(w, h) * .96f));
        if (size == 0) return;
        indicator.setIndicatorSize(size);
        indicator.setContainerWidth(size);
        indicator.setContainerHeight(size);
        int left = (w - size) / 2, top = (h - size) / 2;
        drawable.setBounds(left, top, left + size, top + size);
        ProfileAvatarShape.write(staticPath, 48, left, top, size, size, 0f, 0f);
        syncMorph();
    }

    private void syncMorph() {
        if (drawable == null) return;
        boolean next = size > 0 && isAttachedToWindow() && isShown()
                && getWindowVisibility() == VISIBLE && hasWindowFocus()
                && getLocalVisibleRect(visibleRect) && MaterialMotion.enabled();
        if (animating == next) return;
        animating = next;
        drawable.setVisible(next, false, next);
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        drawable.setCallback(this);
        observer = getViewTreeObserver();
        observer.addOnScrollChangedListener(scrollListener);
        syncMorph();
    }

    @Override protected void onDetachedFromWindow() {
        if (observer != null && observer.isAlive()) observer.removeOnScrollChangedListener(scrollListener);
        observer = null;
        animating = false;
        drawable.setVisible(false, false, false);
        drawable.setCallback(null);
        super.onDetachedFromWindow();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        syncMorph();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        syncMorph();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        syncMorph();
    }

    @Override protected boolean verifyDrawable(Drawable who) {
        return who == drawable || super.verifyDrawable(who);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        syncMorph();
        if (animating) drawable.draw(canvas);
        else if (size > 0) canvas.drawPath(staticPath, staticPaint);
    }
}
