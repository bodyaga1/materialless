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

import java.util.ArrayList;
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
    private final RectF materialRowRect = new RectF();
    private final Path materialRowClip = new Path();
    private Theme.ResourcesProvider localAppearanceProvider;

    public void setLocalAppearanceProvider(Theme.ResourcesProvider provider) {
        localAppearanceProvider = provider;
        checkBoundsAndClipping();
        invalidate();
    }

    private float localRadius(float inherited) {
        return app.exteraless.appearance.ChatHeaderUiHelper.localCornerRadius(localAppearanceProvider, inherited);
    }

    // Exactly the same visible bounds as the independently painted pinned and
    // translation pills: the row includes a 1dp inset on each side of
    // the vertical gap. Reuse these bounds for painting and touch feedback.
    private void setMaterialRowBounds(float top, float bottom) {
        final int inset = app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelPillInset();
        materialRowRect.set(getPaddingLeft(), top + inset, getWidth() - getPaddingRight(), bottom - inset);
    }

    private float materialRowRadius() {
        return localRadius(Math.max(0f, Math.min(dp(23), Math.min(materialRowRect.width(), materialRowRect.height()) / 2f)));
    }

    private View pinnedMessagePanel;
    private View joinedVoicePanel;
    private TranslateButton translationPanel;
    private boolean drawingJoinedTranslation;
    private boolean drawingJoinedVoice;
    private boolean lastPinJoined, lastVoiceJoined, drawingJoinedMusic;
    private float joinedMusicNeighborVisibility;
    private final ArrayList<ListAnimator.Entry<Holder>> joinedMusicRows = new ArrayList<>();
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

    private boolean musicStyle() {
        return materialChatSpacing && callFragmentContextView != null && callFragmentContextView.hasMaterialMusicBar();
    }

    private boolean joinedAudioStyle() {
        return speechStyle() || musicStyle();
    }

    public boolean isDrawingJoinedPin(View panel) {
        return panel == pinnedMessagePanel && (drawingJoinedVoice || isJoinedMusicRow(panel));
    }

    private boolean isJoinedMusicRow(View panel) {
        if (!drawingJoinedMusic || panel == null) return false;
        for (ListAnimator.Entry<Holder> entry : joinedMusicRows) {
            if (entry.item.view == panel) return true;
        }
        return false;
    }

    public boolean isDrawingJoinedVoice(FragmentContextView player) {
        return drawingJoinedVoice && joinedVoicePanel != null && player == callFragmentContextView;
    }

    @Override
    public void setViewVisible(View child, boolean visible, boolean animated) {
        // Respect reduced motion for this group without changing the existing
        // animation policy of call, location or unrelated chat hints.
        if (materialChatSpacing && child != null && child == pinnedMessagePanel
                || child != null && child == voicePanel() && joinedAudioStyle()
                || child != null && child == translationPanel && translationStyle()
                || child != null && musicStyle()) {
            animated &= app.exteraless.appearance.MaterialMotion.enabled();
        }
        super.setViewVisible(child, visible, animated);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        View voice = voicePanel();
        if (voice != null) {
            // Pin has priority 1, every other normal top-panel row follows at
            // 2 or later. Both redesigned audio players can occupy the slot
            // directly below the pin. The call/stock priority stays 5.
            setPriority(voice, joinedAudioStyle() && isViewVisible(pinnedMessagePanel) ? 1.5f : 5f);
        }
        if (translationPanel != null) {
            setPriority(translationPanel, translationStyle() && isViewVisible(pinnedMessagePanel) ? 1.75f : 12f);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private boolean nativeHeaderStyle;

    public void setNativeHeaderStyle(boolean value) {
        nativeHeaderStyle = value;
        if (value) backgroundDrawable = null;
        checkBoundsAndClipping();
        invalidate();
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
        if (materialChatSpacing && !nativeHeaderStyle && view != voicePanel() && !isActiveCallPanel(view)
                || musicStyle() || pinnedMessagePanel != null && (view == voicePanel() && speechStyle()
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

        final float r = nativeHeaderStyle ? 0f : localRadius(Math.min(dp(18), Math.min(clipRectF.width(), bgHeight) / 2f));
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
        prepareJoinedMusicRows();
        if (getMetadata().getTotalVisibility() == 0) {
            if (callFragmentContextView != null) callFragmentContextView.setJoinedMusicPlate(false);
            return;
        }

        if (nativeHeaderStyle) {
            panelPaint.setColor(Theme.getColor(Theme.key_chat_topPanelBackground, localAppearanceProvider));
            panelPaint.setAlpha(Math.round(Color.alpha(panelPaint.getColor()) * getMetadata().getTotalVisibility()));
            canvas.drawRect(clipRectF, panelPaint);
        } else if (backgroundDrawable != null && !hideBackground) {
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

            if (isJoinedMusicRow(view)) continue;
            IntSupplier panelColor = independentBackgrounds.get(view);
            if (!nativeHeaderStyle && panelColor != null && entry.getVisibility() > 0) {
                panelPaint.setColor(panelColor.getAsInt());
                panelPaint.setAlpha(Math.round(255 * entry.getVisibility()));
                if (materialChatSpacing) {
                    setMaterialRowBounds(top, top + view.getMeasuredHeight());
                    final float radius = materialRowRadius();
                    if (!materialRowRect.isEmpty()) canvas.drawRoundRect(materialRowRect, radius, radius, panelPaint);
                } else {
                    canvas.drawRoundRect(getPaddingLeft(), top + dp(1), getWidth() - getPaddingRight(),
                            top + view.getMeasuredHeight() - dp(1), localRadius(dp(24)), localRadius(dp(24)), panelPaint);
                }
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
        if (drawingJoinedMusic) drawJoinedMusicPlate(canvas);
        else drawJoinedVoicePlate(canvas);
        // Child display lists may survive the parent redraw. Invalidate once
        // when their own background ownership changes, not on every frame.
        boolean pinJoined = isDrawingJoinedPin(pinnedMessagePanel);
        if (lastPinJoined != pinJoined) {
            lastPinJoined = pinJoined;
            if (pinnedMessagePanel != null) pinnedMessagePanel.invalidate();
        }
        boolean voiceJoined = joinedVoicePanel != null;
        if (lastVoiceJoined != voiceJoined) {
            lastVoiceJoined = voiceJoined;
            if (callFragmentContextView != null) callFragmentContextView.invalidate();
        }
        if (translationPanel != null) translationPanel.setJoinedPlate(drawingJoinedTranslation);
        if (callFragmentContextView != null) callFragmentContextView.setJoinedMusicPlate(drawingJoinedMusic);
        try {
            super.dispatchDraw(canvas);
        } finally {
            drawingJoinedVoice = false;
            joinedVoicePanel = null;
            drawingJoinedTranslation = false;
            drawingJoinedMusic = false;
            joinedMusicRows.clear();
        }
        canvas.restore();
    }

    /** Collect the contiguous visible segment around music, even without a pin.
     * Every other top-panel row keeps its own content, clicks and semantic order. */
    private void prepareJoinedMusicRows() {
        drawingJoinedMusic = false;
        joinedMusicRows.clear();
        if (!musicStyle()) return;
        View player = voicePanel();
        for (int i = 0; i < getEntriesCount(); i++) {
            ListAnimator.Entry<Holder> entry = getEntry(i);
            if (entry.getVisibility() > 0f && entry.item.view.getMeasuredHeight() > 0) {
                joinedMusicRows.add(entry);
            }
        }
        joinedMusicRows.sort((a, b) -> Float.compare(panelTop(a), panelTop(b)));
        int music = -1;
        for (int i = 0; i < joinedMusicRows.size(); i++) {
            if (joinedMusicRows.get(i).item.view == player) {
                music = i;
                break;
            }
        }
        if (music < 0) {
            joinedMusicRows.clear();
            return;
        }
        int first = music, last = music;
        while (first > 0 && adjacentMusicRows(joinedMusicRows.get(first - 1), joinedMusicRows.get(first))) first--;
        while (last + 1 < joinedMusicRows.size() && adjacentMusicRows(joinedMusicRows.get(last), joinedMusicRows.get(last + 1))) last++;
        if (first == last) {
            joinedMusicRows.clear();
            return;
        }
        final boolean entireStack = first == 0 && last == joinedMusicRows.size() - 1;
        joinedMusicRows.subList(last + 1, joinedMusicRows.size()).clear();
        joinedMusicRows.subList(0, first).clear();
        joinedMusicNeighborVisibility = 0f;
        for (ListAnimator.Entry<Holder> row : joinedMusicRows) {
            if (row.item.view != player) joinedMusicNeighborVisibility = Math.max(joinedMusicNeighborVisibility, row.getVisibility());
        }
        // At the last frame of removal the outline is exactly the standalone
        // player's outline, including its selected corner radius and zero inset.
        final float inset = app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelPillInset() * joinedMusicNeighborVisibility;
        final float animatedBottom = getPaddingTop() + getMetadata().getTotalHeight();
        float top = entireStack ? getPaddingTop() : panelTop(joinedMusicRows.get(0));
        float bottom = panelBottom(joinedMusicRows.get(0));
        for (int i = 1; i < joinedMusicRows.size(); i++) {
            ListAnimator.Entry<Holder> row = joinedMusicRows.get(i);
            bottom = app.exteraless.appearance.JoinedVoicePanelGeometry.bottom(bottom,
                    Math.max(bottom, panelBottom(row)), row.getVisibility());
        }
        // The layout already supplies the animated total height. Do not apply
        // a second visibility ease to the whole stack while its rows move.
        if (entireStack) bottom = animatedBottom;
        joinedVoiceRect.set(getPaddingLeft(), Math.max(getPaddingTop(), top + inset),
                getMeasuredWidth() - getPaddingRight(), Math.min(animatedBottom, bottom - inset));
        drawingJoinedMusic = joinedVoiceRect.width() > 0f && joinedVoiceRect.height() > 0f;
        if (!drawingJoinedMusic) joinedMusicRows.clear();
    }

    private boolean adjacentMusicRows(ListAnimator.Entry<Holder> above, ListAnimator.Entry<Holder> below) {
        final float gap = app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelPillGap();
        return panelTop(below) <= panelBottom(above) + gap + dp(1);
    }

    private void drawJoinedMusicPlate(Canvas canvas) {
        final float joinedRadius = localRadius(dp(23));
        final float standaloneRadius = callFragmentContextView.getJoinedMusicPlateRadius();
        final float requestedRadius = standaloneRadius + (joinedRadius - standaloneRadius) * joinedMusicNeighborVisibility;
        final float radius = Math.max(0, Math.min(requestedRadius, Math.min(joinedVoiceRect.width(), joinedVoiceRect.height()) / 2f));
        final int fill = app.exteraless.appearance.ChatHeaderUiHelper.getHeaderButtonFillColor(localAppearanceProvider);
        float alpha = 0f;
        for (ListAnimator.Entry<Holder> row : joinedMusicRows) alpha = Math.max(alpha, row.getVisibility());
        panelPaint.setColor(fill);
        panelPaint.setAlpha(Math.round(Color.alpha(fill) * alpha));
        joinedVoiceClip.rewind();
        joinedVoiceClip.addRoundRect(joinedVoiceRect, radius, radius, Path.Direction.CW);
        canvas.drawRoundRect(joinedVoiceRect, radius, radius, panelPaint);
        final int save = canvas.save();
        canvas.clipPath(joinedVoiceClip);
        final View player = voicePanel();
        float totalWeight = 0f;
        for (int i = 0; i < joinedMusicRows.size(); i++) totalWeight += musicBandWeight(i);
        float accumulated = 0f;
        for (int i = 0, count = joinedMusicRows.size(); i < count; i++) {
            ListAnimator.Entry<Holder> row = joinedMusicRows.get(i);
            View view = row.item.view;
            float top = joinedVoiceRect.top + joinedVoiceRect.height() * accumulated / totalWeight;
            accumulated += musicBandWeight(i);
            float bottom = i == count - 1 ? joinedVoiceRect.bottom
                    : joinedVoiceRect.top + joinedVoiceRect.height() * accumulated / totalWeight;
            if (bottom <= top) continue;
            int color = fill;
            if (view == player) {
                color = callFragmentContextView.getJoinedMusicPlateColor();
            } else if (view == pinnedMessagePanel && view.isPressed()) {
                color = androidx.core.graphics.ColorUtils.blendARGB(fill,
                        Theme.getColor(Theme.key_chat_topPanelTitle, localAppearanceProvider), .08f);
            } else {
                IntSupplier independent = independentBackgrounds.get(view);
                if (independent != null) color = independent.getAsInt();
            }
            if (color != fill) {
                panelPaint.setColor(color);
                panelPaint.setAlpha(Math.round(Color.alpha(color) * row.getVisibility()));
                canvas.drawRect(joinedVoiceRect.left, top, joinedVoiceRect.right, bottom, panelPaint);
            }
            if (i > 0) drawJoinedDividerAt(canvas, joinedMusicRows.get(i - 1), row, top);
        }
        canvas.restoreToCount(save);
        drawingJoinedTranslation = isJoinedMusicRow(translationPanel);
    }

    /** Apportion transitional seams to the actual visible height of each row.
     * A disappearing neighbor must not leave a dark slice across the album. */
    private float musicBandWeight(int index) {
        ListAnimator.Entry<Holder> row = joinedMusicRows.get(index);
        float visibility = row.getVisibility();
        float weight = row.item.view.getMeasuredHeight() * visibility;
        final float halfGap = app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelPillGap() / 2f;
        if (index > 0) weight += halfGap * Math.min(visibility, joinedMusicRows.get(index - 1).getVisibility());
        if (index < joinedMusicRows.size() - 1) weight += halfGap * Math.min(visibility, joinedMusicRows.get(index + 1).getVisibility());
        return weight;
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
        if (lowerTop >= upperBottom - dp(1)) drawJoinedDividerAt(canvas, above, below, seam);
    }

    private void drawJoinedDividerAt(Canvas canvas, ListAnimator.Entry<Holder> above, ListAnimator.Entry<Holder> below, float seam) {
        final int dividerAlpha = Math.round(32f * Math.min(above.getVisibility(), below.getVisibility()));
        if (dividerAlpha > 0 && seam > joinedVoiceRect.top + dp(8) && seam < joinedVoiceRect.bottom - dp(8)) {
            joinedVoiceDivider.setColor(Theme.getColor(Theme.key_chat_topPanelTitle, localAppearanceProvider));
            joinedVoiceDivider.setAlpha(dividerAlpha);
            joinedVoiceDivider.setStrokeWidth(Math.max(1f, dp(1)));
            canvas.drawLine(joinedVoiceRect.left + dp(13), seam, joinedVoiceRect.right - dp(13), seam, joinedVoiceDivider);
        }
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (isJoinedMusicRow(child) || drawingJoinedVoice && (child == pinnedMessagePanel || child == joinedVoicePanel
                || drawingJoinedTranslation && child == translationPanel)) {
            int save = canvas.save();
            canvas.clipPath(joinedVoiceClip);
            boolean drawn = super.drawChild(canvas, child, drawingTime);
            canvas.restoreToCount(save);
            return drawn;
        }
        if (materialChatSpacing && !nativeHeaderStyle && !isActiveCallPanel(child)
                && (independentBackgrounds.get(child) != null || !hideBackground && !hasIndependentPlate(child))) {
            setMaterialRowBounds(child.getY(), child.getY() + child.getHeight());
            final float radius = materialRowRadius();
            materialRowClip.rewind();
            materialRowClip.addRoundRect(materialRowRect, radius, radius, Path.Direction.CW);
            final int save = canvas.save();
            canvas.clipPath(materialRowClip);
            boolean drawn = super.drawChild(canvas, child, drawingTime);
            canvas.restoreToCount(save);
            return drawn;
        }
        return super.drawChild(canvas, child, drawingTime);
    }

    private boolean isActiveCallPanel(View child) {
        if (callFragmentContextView == null || child != callFragmentContextView
                && child != callFragmentContextView.getParent()) return false;
        int style = callFragmentContextView.getCurrentStyle();
        return style == FragmentContextView.STYLE_ACTIVE_GROUP_CALL
                || style == FragmentContextView.STYLE_CONNECTING_GROUP_CALL;
    }

    private void drawSharedBackground(Canvas canvas) {
        if (materialChatSpacing) {
            // Miscellaneous rows (e.g. location, join requests, topic and
            // warning actions) have no self-drawn plate. Keep their gaps and
            // rounded edges rather than clipping a single glass rectangle.
            final int fill = app.exteraless.appearance.ChatHeaderUiHelper.getHeaderButtonFillColor(localAppearanceProvider);
            for (int i = 0, count = getEntriesCount(); i < count; i++) {
                ListAnimator.Entry<Holder> entry = getEntry(i);
                if (entry.getVisibility() <= 0f || hasIndependentPlate(entry.item.view)
                        || isJoinedMusicRow(entry.item.view) || isActiveCallPanel(entry.item.view)) continue;
                final float top = panelTop(entry);
                setMaterialRowBounds(top, panelBottom(entry));
                if (materialRowRect.isEmpty()) continue;
                final float radius = materialRowRadius();
                panelPaint.setColor(fill);
                panelPaint.setAlpha(Math.round(Color.alpha(fill) * entry.getVisibility()));
                canvas.drawRoundRect(materialRowRect, radius, radius, panelPaint);
            }
            return;
        }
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
