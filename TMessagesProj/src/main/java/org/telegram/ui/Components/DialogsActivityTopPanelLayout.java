package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.UnconfirmedAuthHintCell;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

import me.vkryl.android.animator.ListAnimator;

public class DialogsActivityTopPanelLayout extends AnimatedLinearLayout implements Theme.Colorable {
    public DialogsActivityTopPanelLayout(@NonNull Context context) {
        super(context);

        setOrientation(LinearLayout.VERTICAL);
        updateColors();
    }

    BlurredBackgroundDrawable backgroundDrawable;

    public void setBlurredBackground(BlurredBackgroundDrawable background) {
        backgroundDrawable = background;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        checkBoundsAndClipping();
    }

    @Override
    protected void onItemsChanged() {
        super.onItemsChanged();
        checkBoundsAndClipping();
        invalidate();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        return super.dispatchTouchEvent(ev)
            || ev.getAction() == MotionEvent.ACTION_DOWN && backgroundDrawable != null && backgroundDrawable.getBounds().contains((int) ev.getX(), (int) ev.getY());
    }

    private final Path clipPath = new Path();
    private final RectF clipRectF = new RectF();

    private void checkBoundsAndClipping() {
        final float bgHeight = getMetadata().getTotalHeight();
        final float bgAlpha = getMetadata().getTotalVisibility();

        clipRectF.set(getPaddingLeft(), getPaddingTop(), getMeasuredWidth() - getPaddingRight(), getPaddingTop() + bgHeight);

        final float r = Math.min(dp(defaultRadiusDp), Math.min(clipRectF.width(), clipRectF.height()) / 2f);
        clipPath.rewind();
        clipPath.addRoundRect(clipRectF, r, r, Path.Direction.CW);

        if (backgroundDrawable != null) {
            backgroundDrawable.setAlpha((int) (bgAlpha * 255));
            backgroundDrawable.setBounds(dp(4), dp(14), getMeasuredWidth() - dp(4), getPaddingTop() + getPaddingBottom() + (int) bgHeight - dp(14));
            backgroundDrawable.setRadius(Math.min(dp(defaultRadiusDp), bgHeight / 2));
        }
    }

    private int defaultRadiusDp = 24;

    public void setDefaultRadiusDp(int defaultRadius) {
        this.defaultRadiusDp = defaultRadius;
    }

    /** also called on every theme update (Theme.Colorable) */
    @Override
    public void updateColors() {
        if (backgroundDrawable != null) {
            backgroundDrawable.updateColors();
        }
        invalidate();
    }

    private FragmentContextView callFragmentContextView;

    public void setCallFragmentContextView(FragmentContextView fragmentContextView) {
        callFragmentContextView = fragmentContextView;
        callFragmentContextView.getCapsuleBlobDrawable().setCallback(this);
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return super.verifyDrawable(who) || callFragmentContextView != null && callFragmentContextView.getCapsuleBlobDrawable() == who;
    }

    private boolean needsSharedBackground() {
        for (int i = 0; i < getEntriesCount(); i++) {
            final ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(i);
            final View view = entry.item.view;
            if (entry.getVisibility() > 0 && !(view instanceof UnconfirmedAuthHintCell)
                    && !isIndependentPlayer(view)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (getMetadata().getTotalVisibility() == 0) return;

        if (backgroundDrawable != null && needsSharedBackground()) {
            canvas.save();
            // The mini-player remains a separate card when other header rows are visible.
            if (callFragmentContextView != null
                    && (callFragmentContextView.hasMaterialMusicBar() || callFragmentContextView.hasMaterialVoiceBar())) {
                final float totalHeight = getMetadata().getTotalHeight();
                for (int i = 0; i < getEntriesCount(); i++) {
                    final ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(i);
                    if (entry.getVisibility() <= 0 || !isCallView(entry.item.view)) continue;
                    RectF row = entry.getRectF();
                    float top = row.top <= 0 ? 0 : getPaddingTop() + row.top;
                    float bottom = getPaddingTop() + row.bottom + (row.bottom >= totalHeight - .5f ? getPaddingBottom() : 0);
                    if (callFragmentContextView.hasDialogSpeechBar()) {
                        // Leave visible air on both sides of the standalone voice pill.
                        top = Math.max(0, top - dp(3));
                        bottom = Math.min(getHeight(), bottom + dp(3));
                    }
                    canvas.clipRect(0, top, getWidth(), bottom, Region.Op.DIFFERENCE);
                }
            }
            backgroundDrawable.draw(canvas);
            canvas.restore();
        }

        View callDrawnView = null;
        if (callFragmentContextView != null) {
            final int style = callFragmentContextView.getCurrentStyle();
            if (style == FragmentContextView.STYLE_ACTIVE_GROUP_CALL || style == FragmentContextView.STYLE_CONNECTING_GROUP_CALL) {
                for (int a = 0, N = getEntriesCount(); a < N; a++) {
                    final ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(a);
                    final float top = getPaddingTop() + entry.getRectF().top;
                    final View view = entry.item.view;
                    final float alpha = entry.getVisibility();
                    if (alpha <= 0 || !isCallView(view)) {
                        continue;
                    }

                    final CapsuleBlobDrawable capsuleBlobDrawable = callFragmentContextView.getCapsuleBlobDrawable();
                    final int p = capsuleBlobDrawable.getRequiredInset();
                    final int h = dp(36) + p * 2;
                    capsuleBlobDrawable.setBounds(getPaddingLeft() - p, -p, getMeasuredWidth() - getPaddingRight() + p, -p + h);
                    capsuleBlobDrawable.setAlpha((int) (255 * alpha));
                    canvas.save();
                    canvas.translate(0, top);
                    capsuleBlobDrawable.draw(canvas);
                    canvas.restore();

                    callDrawnView = view;
                }
            }
        }

        canvas.save();
        canvas.clipPath(clipPath);
        boolean previousIndependent = false;
        for (int a = 0, N = getEntriesCount(); a < N; a++) {
            final ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(a);
            final float top = getPaddingTop() + entry.getRectF().top;
            final View view = entry.item.view;

            final float position = entry.getPosition();
            final float alpha = entry.getVisibility() * Math.min(1, position);

            if (alpha <= 0) {
                continue;
            }

            boolean independent = isIndependentPlayer(view);
            boolean skipDivider = independent || previousIndependent || callDrawnView == view;
            previousIndependent = independent;
            if (skipDivider) {
                continue;
            }

            final int wasAlpha = Theme.dividerPaint.getAlpha();
            Theme.dividerPaint.setAlpha((int) (wasAlpha * alpha));
            final float offsetL = getPaddingLeft() + dp(16) * (1f - alpha);
            final float offsetR = getPaddingRight() + dp(16) * (1f - alpha);
            canvas.drawLine(offsetL, top, getWidth() - offsetR, top, Theme.dividerPaint);
            Theme.dividerPaint.setAlpha(wasAlpha);
        }

        exceptCall = callDrawnView != null;
        onlyCall = false;
        super.dispatchDraw(canvas);
        canvas.restore();

        if (callDrawnView != null) {
            onlyCall = true;
            exceptCall = false;
            super.dispatchDraw(canvas);
        }
    }



    private boolean exceptCall;
    private boolean onlyCall;

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        final boolean isCallView = isCallView(child);
        if (isCallView && exceptCall || !isCallView && onlyCall) {
            return false;
        }
        return super.drawChild(canvas, child, drawingTime);
    }

    private boolean isIndependentPlayer(View view) {
        return isCallView(view) && (callFragmentContextView.hasMaterialVoiceBar()
                || callFragmentContextView.hasMaterialMusicBar());
    }

    private boolean isCallView(View view) {
        return callFragmentContextView != null && (callFragmentContextView == view || callFragmentContextView.getParent() == view);
    }
}
