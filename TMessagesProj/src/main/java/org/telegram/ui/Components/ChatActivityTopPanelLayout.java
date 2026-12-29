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

    private View pinnedMessagePanel;
    private View joinedVoicePanel;
    private boolean drawingJoinedVoice;
    private final RectF joinedVoiceRect = new RectF();
    private final Path joinedVoiceClip = new Path();
    private final Paint joinedVoiceDivider = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** The actual pin is registered separately from other self-drawn plates. */
    public void setPinnedMessagePanel(View panel) {
        pinnedMessagePanel = panel;
        requestLayout();
    }

    private View voicePanel() {
        return callFragmentContextView != null && callFragmentContextView.getParent() instanceof View
                ? (View) callFragmentContextView.getParent() : null;
    }

    private boolean speechStyle() {
        return materialChatSpacing && callFragmentContextView != null && callFragmentContextView.hasChatSpeechBar();
    }

    public boolean isDrawingJoinedPin(View panel) {
        return drawingJoinedVoice && panel == pinnedMessagePanel;
    }

    public boolean isDrawingJoinedVoice(FragmentContextView player) {
        return drawingJoinedVoice && player == callFragmentContextView;
    }

    @Override
    public void setViewVisible(View child, boolean visible, boolean animated) {
        // Respect reduced motion for this group without changing the existing
        // animation policy of call, location or unrelated chat hints.
        if (materialChatSpacing && child != null && child == pinnedMessagePanel
                || child != null && child == voicePanel() && speechStyle()) {
            animated &= app.exteraless.appearance.MaterialMotion.enabled();
        }
        super.setViewVisible(child, visible, animated);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        View voice = voicePanel();
        if (voice != null) {
            // Pin has priority 1, every other normal top-panel row follows at
            // 2 or later. Voice notes alone can occupy the slot directly below
            // the pin. The ordinary player/call priority stays 5.
            setPriority(voice, speechStyle() && isViewVisible(pinnedMessagePanel) ? 1.5f : 5f);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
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
        if (view == pinnedMessagePanel) return materialChatSpacing;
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
    protected void setChildVisibilityFactor(View view, float factor) {
        if (view == voicePanel() && speechStyle() && pinnedMessagePanel != null) {
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setAlpha(factor);
        } else {
            super.setChildVisibilityFactor(view, factor);
        }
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

        // A single painted surface grows out of the pinned row. Individual
        // children still handle their own touch, gesture, and media actions.
        drawJoinedVoicePlate(canvas);
        try {
            super.dispatchDraw(canvas);
        } finally {
            drawingJoinedVoice = false;
            joinedVoicePanel = null;
        }
        canvas.restore();
    }

    private void drawJoinedVoicePlate(Canvas canvas) {
        drawingJoinedVoice = false;
        joinedVoicePanel = null;
        if (!speechStyle() || pinnedMessagePanel == null) return;
        View voice = voicePanel();
        if (voice == null) return;
        ListAnimator.Entry<Holder> pinEntry = null, voiceEntry = null;
        for (int i = 0; i < getEntriesCount(); i++) {
            ListAnimator.Entry<Holder> entry = getEntry(i);
            if (entry.getVisibility() <= 0f) continue;
            if (entry.item.view == pinnedMessagePanel) pinEntry = entry;
            else if (entry.item.view == voice) voiceEntry = entry;
        }
        if (pinEntry == null || voiceEntry == null) return;
        final float pinTop = getPaddingTop() + pinEntry.getRectF().top;
        final float pinBottom = pinTop + pinnedMessagePanel.getMeasuredHeight();
        final float voiceTop = getPaddingTop() + voiceEntry.getRectF().top;
        final float voiceBottom = voiceTop + voice.getMeasuredHeight();
        final float inset = app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelPillInset();
        // Another panel may be entering or leaving while priorities settle.
        // Never paint a bridge over it. Join only when the two actual rows
        // touch (within their normal animated gap).
        final float gap = app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelPillGap();
        if (voiceTop > pinBottom + gap + dp(1) || voiceTop < pinTop - dp(1)) return;
        for (int i = 0; i < getEntriesCount(); i++) {
            ListAnimator.Entry<Holder> entry = getEntry(i);
            if (entry == pinEntry || entry == voiceEntry || entry.getVisibility() <= 0f) continue;
            float top = getPaddingTop() + entry.getRectF().top;
            if (top > pinTop + dp(1) && top < voiceTop - dp(1)) return;
        }

        final float pinAlpha = pinEntry.getVisibility(), voiceAlpha = voiceEntry.getVisibility();
        final float top = app.exteraless.appearance.JoinedVoicePanelGeometry.top(pinTop, voiceTop) + inset;
        final float bottom = app.exteraless.appearance.JoinedVoicePanelGeometry.bottom(pinBottom, voiceBottom, voiceAlpha) - inset;
        final float animatedBottom = getPaddingTop() + getMetadata().getTotalHeight();
        joinedVoiceRect.set(getPaddingLeft(), Math.max(getPaddingTop(), top),
                getMeasuredWidth() - getPaddingRight(), Math.min(animatedBottom, bottom));
        if (joinedVoiceRect.width() <= 0f || joinedVoiceRect.height() <= 0f) return;
        final float radius = localRadius(Math.min(dp(23), Math.min(joinedVoiceRect.width(), joinedVoiceRect.height()) / 2f));
        final int fill = app.exteraless.appearance.ChatHeaderUiHelper.getHeaderButtonFillColor(localAppearanceProvider);
        panelPaint.setColor(fill);
        panelPaint.setAlpha(Math.round(Color.alpha(fill) * Math.max(pinAlpha, voiceAlpha)));
        joinedVoiceClip.rewind();
        joinedVoiceClip.addRoundRect(joinedVoiceRect, radius, radius, Path.Direction.CW);
        canvas.drawRoundRect(joinedVoiceRect, radius, radius, panelPaint);
        if (pinnedMessagePanel.isPressed()) {
            int save = canvas.save();
            canvas.clipPath(joinedVoiceClip);
            panelPaint.setColor(androidx.core.graphics.ColorUtils.blendARGB(fill,
                    Theme.getColor(Theme.key_chat_topPanelTitle, localAppearanceProvider), .08f));
            panelPaint.setAlpha(Math.round(Color.alpha(fill) * pinAlpha));
            canvas.drawRect(joinedVoiceRect.left, pinTop, joinedVoiceRect.right, pinBottom, panelPaint);
            canvas.restoreToCount(save);
        }
        final float seam = (pinBottom + voiceTop) / 2f;
        final int dividerAlpha = Math.round(32f * Math.min(pinAlpha, voiceAlpha));
        if (dividerAlpha > 0 && seam > joinedVoiceRect.top + dp(8) && seam < joinedVoiceRect.bottom - dp(8)
                && voiceTop >= pinBottom - dp(1)) {
            joinedVoiceDivider.setColor(Theme.getColor(Theme.key_chat_topPanelTitle, localAppearanceProvider));
            joinedVoiceDivider.setAlpha(dividerAlpha);
            joinedVoiceDivider.setStrokeWidth(Math.max(1f, dp(1)));
            canvas.drawLine(joinedVoiceRect.left + dp(13), seam, joinedVoiceRect.right - dp(13), seam, joinedVoiceDivider);
        }
        joinedVoicePanel = voice;
        drawingJoinedVoice = true;
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (drawingJoinedVoice && (child == pinnedMessagePanel || child == joinedVoicePanel)) {
            int save = canvas.save();
            canvas.clipPath(joinedVoiceClip);
            boolean drawn = super.drawChild(canvas, child, drawingTime);
            canvas.restoreToCount(save);
            return drawn;
        }
        return super.drawChild(canvas, child, drawingTime);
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
