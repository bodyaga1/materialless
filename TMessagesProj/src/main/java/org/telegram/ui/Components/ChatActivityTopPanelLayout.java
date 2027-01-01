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
    private TranslateButton translationPanel;
    private boolean drawingJoinedTranslation;
    private boolean drawingJoinedVoice;
    private boolean lastPinJoined, lastVoiceJoined;
    private final RectF joinedVoiceRect = new RectF();
    private final Path joinedVoiceClip = new Path();
    private final Paint joinedVoiceDivider = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** The actual pin is registered separately from other self-drawn plates. */
    public void setPinnedMessagePanel(View panel) {
        pinnedMessagePanel = panel;
        requestLayout();
    }

    public void setTranslationPanel(TranslateButton panel) {
        translationPanel = panel;
        requestLayout();
    }

    private boolean translationStyle() {
        return materialChatSpacing && translationPanel != null && translationPanel.drawsGlassPlate();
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
        return drawingJoinedVoice && joinedVoicePanel != null && player == callFragmentContextView;
    }

    @Override
    public void setViewVisible(View child, boolean visible, boolean animated) {
        // Respect reduced motion for this group without changing the existing
        // animation policy of call, location or unrelated chat hints.
        if (materialChatSpacing && child != null && child == pinnedMessagePanel
                || child != null && child == voicePanel() && speechStyle()
                || child != null && child == translationPanel && translationStyle()) {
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
        if (translationPanel != null) {
            setPriority(translationPanel, translationStyle() && isViewVisible(pinnedMessagePanel) ? 1.75f : 12f);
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

    /** The real header layout supplies this, including independently centered chat headers. */
    public boolean hasMaterialChatSpacing() {
        return materialChatSpacing;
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
        if (pinnedMessagePanel != null && (view == voicePanel() && speechStyle()
                || view == translationPanel && translationStyle())) {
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

            if (materialChatSpacing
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
        // Child display lists may survive the parent redraw. Invalidate once
        // when their own background ownership changes, not on every frame.
        if (lastPinJoined != drawingJoinedVoice) {
            lastPinJoined = drawingJoinedVoice;
            if (pinnedMessagePanel != null) pinnedMessagePanel.invalidate();
        }
        boolean voiceJoined = joinedVoicePanel != null;
        if (lastVoiceJoined != voiceJoined) {
            lastVoiceJoined = voiceJoined;
            if (callFragmentContextView != null) callFragmentContextView.invalidate();
        }
        if (translationPanel != null) translationPanel.setJoinedPlate(drawingJoinedTranslation);
        try {
            super.dispatchDraw(canvas);
        } finally {
            drawingJoinedVoice = false;
            joinedVoicePanel = null;
            drawingJoinedTranslation = false;
        }
        canvas.restore();
    }

    private void drawJoinedVoicePlate(Canvas canvas) {
        drawingJoinedVoice = false;
        drawingJoinedTranslation = false;
        joinedVoicePanel = null;
        if (!materialChatSpacing || pinnedMessagePanel == null) return;
        final View voice = speechStyle() ? voicePanel() : null;
        final View translation = translationStyle() ? translationPanel : null;
        ListAnimator.Entry<Holder> pinEntry = null, voiceEntry = null, translationEntry = null;
        for (int i = 0; i < getEntriesCount(); i++) {
            ListAnimator.Entry<Holder> entry = getEntry(i);
            if (entry.getVisibility() <= 0f) continue;
            if (entry.item.view == pinnedMessagePanel) pinEntry = entry;
            else if (entry.item.view == voice) voiceEntry = entry;
            else if (entry.item.view == translation) translationEntry = entry;
        }
        if (pinEntry == null) return;
        final float pinTop = panelTop(pinEntry);
        final float pinBottom = panelBottom(pinEntry);
        final float pinAlpha = pinEntry.getVisibility();
        final float inset = app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelPillInset();
        ListAnimator.Entry<Holder> first = voiceEntry, second = translationEntry;
        // During priority/visibility animation entries can briefly change order.
        if (first == null || second != null && panelTop(second) < panelTop(first)) {
            first = translationEntry;
            second = voiceEntry;
        }
        if (!canJoin(pinEntry, first, second)) return;
        if (!canJoin(first, second, pinEntry)) second = null;
        final boolean joinVoice = voiceEntry != null && (voiceEntry == first || voiceEntry == second);
        final boolean joinTranslation = translationEntry != null && (translationEntry == first || translationEntry == second);
        final float firstAlpha = first.getVisibility();
        final float top = app.exteraless.appearance.JoinedVoicePanelGeometry.top(pinTop, panelTop(first)) + inset;
        final float firstBottom = panelBottom(first);
        float bottom = app.exteraless.appearance.JoinedVoicePanelGeometry.bottom(pinBottom, firstBottom, firstAlpha);
        float alpha = Math.max(pinAlpha, firstAlpha);
        if (second != null) {
            bottom = app.exteraless.appearance.JoinedVoicePanelGeometry.bottom(bottom, panelBottom(second), second.getVisibility());
            alpha = Math.max(alpha, second.getVisibility());
        }
        bottom -= inset;
        final float animatedBottom = getPaddingTop() + getMetadata().getTotalHeight();
        joinedVoiceRect.set(getPaddingLeft(), Math.max(getPaddingTop(), top),
                getMeasuredWidth() - getPaddingRight(), Math.min(animatedBottom, bottom));
        if (joinedVoiceRect.width() <= 0f || joinedVoiceRect.height() <= 0f) return;
        final float radius = localRadius(Math.min(dp(23), Math.min(joinedVoiceRect.width(), joinedVoiceRect.height()) / 2f));
        final int fill = app.exteraless.appearance.ChatHeaderUiHelper.getHeaderButtonFillColor(localAppearanceProvider);
        panelPaint.setColor(fill);
        panelPaint.setAlpha(Math.round(Color.alpha(fill) * alpha));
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
        drawJoinedDivider(canvas, pinEntry, first);
        if (second != null) drawJoinedDivider(canvas, first, second);
        joinedVoicePanel = joinVoice ? voice : null;
        drawingJoinedTranslation = joinTranslation;
        drawingJoinedVoice = true;
    }

    private float panelTop(ListAnimator.Entry<Holder> entry) {
        return getPaddingTop() + entry.getRectF().top;
    }

    private float panelBottom(ListAnimator.Entry<Holder> entry) {
        return panelTop(entry) + entry.item.view.getMeasuredHeight();
    }

    private boolean canJoin(ListAnimator.Entry<Holder> above, ListAnimator.Entry<Holder> below,
                            ListAnimator.Entry<Holder> otherJoined) {
        if (below == null) return false;
        final float upperTop = panelTop(above), lowerTop = panelTop(below);
        final float gap = app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelPillGap();
        if (lowerTop > panelBottom(above) + gap + dp(1) || lowerTop < upperTop - dp(1)) return false;
        // Never paint a bridge over an unrelated row when priorities settle.
        for (int i = 0; i < getEntriesCount(); i++) {
            ListAnimator.Entry<Holder> entry = getEntry(i);
            if (entry == above || entry == below || entry == otherJoined || entry.getVisibility() <= 0f) continue;
            float top = panelTop(entry);
            if (top > upperTop + dp(1) && top < lowerTop - dp(1)) return false;
        }
        return true;
    }

    private void drawJoinedDivider(Canvas canvas, ListAnimator.Entry<Holder> above, ListAnimator.Entry<Holder> below) {
        final float upperBottom = panelBottom(above), lowerTop = panelTop(below);
        final float seam = (upperBottom + lowerTop) / 2f;
        final int dividerAlpha = Math.round(32f * Math.min(above.getVisibility(), below.getVisibility()));
        if (dividerAlpha > 0 && seam > joinedVoiceRect.top + dp(8) && seam < joinedVoiceRect.bottom - dp(8)
                && lowerTop >= upperBottom - dp(1)) {
            joinedVoiceDivider.setColor(Theme.getColor(Theme.key_chat_topPanelTitle, localAppearanceProvider));
            joinedVoiceDivider.setAlpha(dividerAlpha);
            joinedVoiceDivider.setStrokeWidth(Math.max(1f, dp(1)));
            canvas.drawLine(joinedVoiceRect.left + dp(13), seam, joinedVoiceRect.right - dp(13), seam, joinedVoiceDivider);
        }
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (drawingJoinedVoice && (child == pinnedMessagePanel || child == joinedVoicePanel
                || drawingJoinedTranslation && child == translationPanel)) {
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
