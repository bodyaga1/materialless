package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

import java.util.HashMap;
import java.util.function.IntSupplier;

import me.vkryl.android.animator.ListAnimator;

public class ChatActivityTopPanelLayout extends AnimatedLinearLayout {
    public ChatActivityTopPanelLayout(@NonNull Context context) {
        super(context);

        setOrientation(LinearLayout.VERTICAL);
        updateColors();
    }

    BlurredBackgroundDrawable backgroundDrawable;
    private final HashMap<View, IntSupplier> independentBackgrounds = new HashMap<>();
    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Theme.ResourcesProvider localAppearanceProvider;

    public void setLocalAppearanceProvider(Theme.ResourcesProvider provider) {
        localAppearanceProvider = provider;
        checkBoundsAndClipping();
        invalidate();
    }

    private float localRadius(float inherited) {
        return app.exteraless.appearance.ChatHeaderUiHelper.localCornerRadius(localAppearanceProvider, inherited);
    }

    private boolean materialChatSpacing;
    public void setMaterialChatSpacing(boolean value) {
        if (materialChatSpacing != value) {
            materialChatSpacing = value;
            requestLayout();
        }
    }

    @Override protected int getItemSpacing() {
        return materialChatSpacing ? app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelPillGap() : 0;
    }

    private boolean hasIndependentPlate(View view) {
        return independentBackgrounds.containsKey(view)
                || materialChatSpacing && view instanceof TranslateButton && ((TranslateButton) view).drawsGlassPlate()
                || callFragmentContextView != null && (callFragmentContextView == view || callFragmentContextView.getParent() == view)
                    && (callFragmentContextView.hasMaterialMusicBar() || materialChatSpacing && callFragmentContextView.hasMaterialVoiceBar());
    }
    /** Общая подложка шапки включена: своя «таблетка» панели не рисуется. */
    public boolean hideBackground;

    public void setBlurredBackground(BlurredBackgroundDrawable background) {
        backgroundDrawable = background;
    }

    public void setIndependentBackground(View panel, IntSupplier color) {
        independentBackgrounds.put(panel, color);
        invalidate();
    }

    /** This panel draws its own plate, including when the preview uses shared glass. */
    public void setSelfDrawnBackground(View panel) {
        independentBackgrounds.put(panel, null);
        invalidate();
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
    public void setPadding(int left, int top, int right, int bottom) {
        super.setPadding(left, top, right, bottom);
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

        // с общей подложкой шапки обрезка по верху отодвинута вверх: подложка и кнопка закрепа выезжают из-под кнопок шапки
        final float topOverflow = hideBackground ? dp(60) : 0;
        clipRectF.set(getPaddingLeft(), getPaddingTop() - topOverflow, getMeasuredWidth() - getPaddingRight(), getPaddingTop() + bgHeight);

        final float r = localRadius(Math.min(dp(18), Math.min(clipRectF.width(), bgHeight) / 2f));
        clipPath.rewind();
        clipPath.addRoundRect(clipRectF, r, r, Path.Direction.CW);

        if (backgroundDrawable != null) {
            backgroundDrawable.setAlpha((int) (bgAlpha * 255));
            backgroundDrawable.setBounds(getPaddingLeft() - dp(7), 0, getMeasuredWidth() - getPaddingRight() + dp(7), getPaddingTop() + getPaddingBottom() + (int) bgHeight);
            backgroundDrawable.setRadius(localRadius(Math.min(dp(18), bgHeight / 2)));
        }
    }

    public void updateColors() {
        checkBoundsAndClipping();
        if (backgroundDrawable != null) {
            backgroundDrawable.updateColors();
        }

        final int color = Theme.getColor(Theme.key_windowBackgroundWhite);
        final int alpha = Color.alpha(color);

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

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (getMetadata().getTotalVisibility() == 0) return;

        if (backgroundDrawable != null && !hideBackground) {
            drawSharedBackground(canvas);
        }

        boolean callDrawn = false;
        if (callFragmentContextView != null) {
            final int style = callFragmentContextView.getCurrentStyle();
            if (style == FragmentContextView.STYLE_ACTIVE_GROUP_CALL || style == FragmentContextView.STYLE_CONNECTING_GROUP_CALL) {
                for (int a = 0, N = getEntriesCount(); a < N; a++) {
                    final ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(a);
                    final float top = getPaddingTop() + entry.getRectF().top;
                    final View view = entry.item.view;
                    final float alpha = entry.getVisibility();
                    if (alpha <= 0) {
                        continue;
                    }

                    if (callFragmentContextView == view || callFragmentContextView.getParent() == view) {
                        final CapsuleBlobDrawable capsuleBlobDrawable = callFragmentContextView.getCapsuleBlobDrawable();

                        final int p = capsuleBlobDrawable.getRequiredInset();
                        final int h = dp(36) + p * 2;
                        capsuleBlobDrawable.setBounds(getPaddingLeft() - p, -p, getMeasuredWidth() - getPaddingRight() + p, -p + h);
                        capsuleBlobDrawable.setAlpha((int) (255 * alpha));
                        canvas.save();
                        canvas.translate(0, top);
                        capsuleBlobDrawable.draw(canvas);
                        canvas.restore();

                        callDrawn = true;
                    }
                }
            }
        }

        canvas.save();
        canvas.clipPath(clipPath);
        for (int a = 0, N = getEntriesCount(); a < N; a++) {
            final ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(a);
            final float top = getPaddingTop() + entry.getRectF().top;
            final View view = entry.item.view;

            IntSupplier panelColor = independentBackgrounds.get(view);
            if (panelColor != null && entry.getVisibility() > 0) {
                panelPaint.setColor(panelColor.getAsInt());
                panelPaint.setAlpha(Math.round(255 * entry.getVisibility()));
                canvas.drawRoundRect(getPaddingLeft(), top + dp(1), getWidth() - getPaddingRight(),
                        top + view.getMeasuredHeight() - dp(1), localRadius(dp(24)), localRadius(dp(24)), panelPaint);
                continue;
            }

            final float position = entry.getPosition();
            final float alpha = entry.getVisibility() * Math.min(1, position);

            if (alpha <= 0) {
                continue;
            }

            if (app.exteraless.appearance.ChatHeaderUiHelper.isSeparateButtonsStyle()
                    || callDrawn && callFragmentContextView != null && (callFragmentContextView == view || callFragmentContextView.getParent() == view)) {
                continue;
            }

            final int wasAlpha = Theme.dividerPaint.getAlpha();
            Theme.dividerPaint.setAlpha((int) (wasAlpha * alpha));
            final float offsetL = getPaddingLeft() + dp(16) * (1f - alpha);
            final float offsetR = getPaddingRight() + dp(16) * (1f - alpha);
            canvas.drawLine(offsetL, top, getWidth() - offsetR, top, Theme.dividerPaint);
            Theme.dividerPaint.setAlpha(wasAlpha);
        }

        super.dispatchDraw(canvas);
        canvas.restore();
    }

    private void drawSharedBackground(Canvas canvas) {
        canvas.save();
        boolean hasSharedPanel = false;
        float totalHeight = getMetadata().getTotalHeight();
        for (int i = 0, count = getEntriesCount(); i < count; i++) {
            ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(i);
            if (entry.getVisibility() <= 0) continue;
            if (!hasIndependentPlate(entry.item.view)) {
                hasSharedPanel = true;
                continue;
            }
            RectF row = entry.getRectF();
            float top = row.top <= 0 ? 0 : getPaddingTop() + row.top;
            float bottom = getPaddingTop() + row.bottom + (row.bottom >= totalHeight - .5f ? getPaddingBottom() : 0);
            canvas.clipRect(0, top, getWidth(), bottom, Region.Op.DIFFERENCE);
        }
        if (hasSharedPanel) backgroundDrawable.draw(canvas);
        canvas.restore();
    }
}
