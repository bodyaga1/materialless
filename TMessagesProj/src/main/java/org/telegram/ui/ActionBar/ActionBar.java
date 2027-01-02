/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.find;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.text.Layout;
import android.text.SpannableString;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.transition.TransitionValues;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.appcompat.widget.AppCompatImageView;
import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.EllipsizeSpanAnimator;
import org.telegram.ui.Components.FireworksEffect;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SectionsScrollView;
import org.telegram.ui.Components.SnowflakesEffect;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.source.GlassSourceCrossfade;
import org.telegram.ui.MainTabsLayout;

import java.util.ArrayList;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.animator.ReplaceAnimator;
import java.util.HashSet;

import app.exteraless.appearance.AppearanceConfig;
import tw.nekomimi.nekogram.NekoConfig;
import xyz.nextalone.nagram.NaConfig;

public class ActionBar extends FrameLayout implements FactorAnimator.Target, Theme.Colorable, MenuOverlayHost {

    public static class ActionBarMenuOnItemClick {
        public void onItemClick(int id) {

        }

        public boolean canOpenMenu() {
            return true;
        }
    }

    private BlurredBackgroundDrawable glassDrawable;
    private boolean drawGlassMiddlePill = true;
    private BlurredBackgroundDrawable glassDrawableBack;
    private BlurredBackgroundDrawable glassDrawableMenu;

    // отдельные круглые подложки под каждую кнопку меню (стиль ChatHeaderUiHelper.isSeparateButtonsStyle)
    private boolean separateGlassButtons;
    // -1 outside the dedicated live-chat preview expansion. Keep native controls
    // measured and blend their occupied header space with the same route progress.
    private float bottomPreviewChromeProgress = -1f;

    public float getBottomPreviewChromeProgress() {
        return bottomPreviewChromeProgress;
    }

    private float previewChromeFactor() {
        return bottomPreviewChromeProgress < 0f ? 1f : bottomPreviewChromeProgress;
    }

    public void setBottomPreviewChromeProgress(float progress) {
        bottomPreviewChromeProgress = progress;
        final float factor = previewChromeFactor();
        if (backButtonImageView != null) backButtonImageView.setAlpha(factor);
        if (menu != null) menu.setAlpha(factor);
        requestLayout();
        invalidate();
    }

    private boolean symmetricTitlePill;
    private boolean fitTitleToWidth;
    private boolean reserveTitleMenuSlot;
    private boolean alignChatMenuToEdge;
    private final ArrayList<BlurredBackgroundDrawable> glassButtonDrawables = new ArrayList<>();
    private int glassButtonDrawIndex;
    private boolean nativeIosGlassLayout;

    /** Centered iOS geometry, without substituting Materialless's opaque surfaces. */
    public void setNativeIosGlassLayout(boolean enabled) {
        if (nativeIosGlassLayout == enabled) return;
        nativeIosGlassLayout = enabled;
        headerButtonPills.clear();
        selectionButtonPills.clear();
        requestLayout();
        invalidate();
    }
    private final app.exteraless.appearance.HeaderButtonPills headerButtonPills = new app.exteraless.appearance.HeaderButtonPills();
    private final app.exteraless.appearance.HeaderButtonPills selectionButtonPills = new app.exteraless.appearance.HeaderButtonPills();
    private final float[] separatePress = new float[16];
    private final boolean[] separateReserved = new boolean[16];
    private final View[] separateGlyphs = new View[16];
    private final float[] separateCx = new float[16];
    private final float[] separateAlpha = new float[16];
    private final int[] separateRadius = new int[16];
    private int commentSearchRestingCount;
    private int commentSearchRestingWidth;
    private int commentSearchTitleMargin = -1;
    private boolean commentSearchTransition;
    private final android.graphics.Paint separatePaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF separateRect = new android.graphics.RectF();

    /** Сплошная (непрозрачная) подложка цвета темы; bounds — как у стеклянной, с отступом p на тень. */
    private void drawSolidShape(Canvas canvas, int left, int top, int right, int bottom, int inset, float alpha) {
        if (right - inset * 2 <= left || bottom - inset * 2 <= top || alpha <= 0f) return;
        if (nativeIosGlassLayout && glassFactory != null) {
            // The caller supplies visible geometry plus any existing shadow inset.
            // Use one linked upstream drawable per island, reusing it each frame.
            final int p = dp(6);
            final int index = glassButtonDrawIndex++;
            if (index >= glassButtonDrawables.size()) {
                glassButtonDrawables.add(glassFactory.create(this)
                        .setColorProvider(glassColorProvider).setPadding(p));
            }
            final BlurredBackgroundDrawable glass = glassButtonDrawables.get(index);
            final float radius = Math.min(right - left - 2f * inset, bottom - top - 2f * inset) / 2f;
            glass.setRadius(radius);
            glass.setBounds(left + inset - p, top + inset - p, right - inset + p, bottom - inset + p);
            glass.setAlpha(Math.round(255f * Math.min(1f, alpha)));
            glass.draw(canvas);
            return;
        }
        final int color = app.exteraless.appearance.ChatHeaderUiHelper.getHeaderButtonFillColor(resourcesProvider);
        separatePaint.setColor(color);
        separatePaint.setAlpha(Math.round(android.graphics.Color.alpha(color) * Math.min(1f, alpha)));
        separateRect.set(left + inset, top + inset, right - inset, bottom - inset);
        final float r = app.exteraless.appearance.ChatHeaderUiHelper.localCornerRadius(
                resourcesProvider, separateRect.height() / 2f);
        canvas.drawRoundRect(separateRect, r, r, separatePaint);
        app.exteraless.appearance.ChatHeaderUiHelper.drawHeaderOutline(canvas, separatePaint, separateRect, r,
                app.exteraless.appearance.ChatHeaderUiHelper.getHeaderOutlineColor(resourcesProvider), alpha);
    }
    private INavigationLayout.BackButtonState backButtonState = INavigationLayout.BackButtonState.BACK;
    public UnreadImageView backButtonImageView;
    private BackupImageView avatarSearchImageView;
    private Drawable backButtonDrawable;
    private final SimpleTextView[] titleTextView = new SimpleTextView[2];
    private SimpleTextView subtitleTextView;
    private SimpleTextView additionalSubtitleTextView;
    private View actionModeTop;
    private int actionModeColor;
    private int actionBarColor;
    private boolean isMenuOffsetSuppressed;
    public ActionBarMenu menu;
    private ActionBarMenu actionMode;
    private String actionModeTag;
    private boolean ignoreLayoutRequest;
    protected boolean occupyStatusBar = true;
    protected boolean actionModeVisible;
    private boolean addToContainer = true;
    private boolean clipContent;
    private boolean interceptTouches = true;
    private boolean forceSkipTouches;
    private int extraHeight;
    private AnimatorSet actionModeAnimation;
    private View actionModeExtraView;
    private View actionModeTranslationView;
    private View actionModeShowingView;
    private View[] actionModeHidingViews;

    private boolean supportsHolidayImage;
    private SnowflakesEffect snowflakesEffect;
    private FireworksEffect fireworksEffect;
    private Paint.FontMetricsInt fontMetricsInt;
    private boolean manualStart;
    private Rect rect;

    private int titleRightMargin;

    private boolean allowOverlayTitle;
    private CharSequence lastTitle;
    private Drawable lastRightDrawable;
    private OnClickListener rightDrawableOnClickListener;
    private CharSequence lastOverlayTitle;
    private Object[] overlayTitleToSet = new Object[3];
    private Runnable lastRunnable;
    private boolean titleOverlayShown;
    private Runnable titleActionRunnable;
    private boolean castShadows = true;
    private boolean titleScrollNonFitText;
    private int shadowAlpha = 0xFF;

    public boolean menuOccupyBack;
    protected boolean isSearchFieldVisible;
    public float searchFieldVisibleAlpha;
    public int itemsBackgroundColor;
    protected int itemsActionModeBackgroundColor;
    protected int itemsColor;
    protected int itemsActionModeColor;
    private boolean isBackOverlayVisible;
    protected BaseFragment parentFragment;
    public ActionBarMenuOnItemClick actionBarMenuOnItemClick;
    private int titleColorToSet = 0;
    private boolean overlayTitleAnimation;
    private boolean titleAnimationRunning;
    private boolean fromBottom;
    private boolean centerScale;
    private CharSequence subtitle;
    private boolean drawBackButton;
    private boolean attached;
    private boolean resumed;
    private boolean attachState;
    private FrameLayout titlesContainer;
    private boolean useContainerForTitles;
    private boolean centerTitleAndGlass;
    private boolean drawSectionsBackground;

    private View.OnTouchListener interceptTouchEventListener;
    private final Theme.ResourcesProvider resourcesProvider;

    /** Draws the frosted background under the action bar and its action mode. */
    public interface BlurredBackgroundDrawer {
        void drawBlurRect(Canvas canvas, float y, Rect rect, Paint scrimPaint);
    }

    private BlurredBackgroundDrawer blurredBackgroundDrawer;
    boolean blurredBackground;
    public Paint blurScrimPaint = new Paint();
    Rect rectTmp = new Rect();

    EllipsizeSpanAnimator ellipsizeSpanAnimator = new EllipsizeSpanAnimator(this);

    public ActionBar(Context context) {
        this(context, null);
    }

    public ActionBar(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setOnClickListener(v -> {
            if (isSearchFieldVisible()) {
                return;
            }
            if (titleActionRunnable != null) {
                titleActionRunnable.run();
            }
        });
    }

    private boolean glassMode;
    private boolean glassOnlyBack;
    private boolean glassModeIsForum;
    private float glassDrawableLeftRadius;
    private float glassAvatarRadius = dp(23);
    private float glassMenuAppliedOuterRadius = -1;
    private float glassMenuAppliedInnerRadius = -1;
    private float glassAvatarGap = dp(6);

    private ChatAvatarContainer chatAvatarContainer;
    public boolean doNotDrawCenterGlass;
    /** Общая подложка шапки включена: отдельные стеклянные пилюли (назад, заголовок, меню) не рисуются. */
    public boolean hideGlassPills;
    private boolean hideIdleHeaderPills;

    public void setHideIdleHeaderPills(boolean hide) {
        hideIdleHeaderPills = hide;
        invalidate();
    }

    public void setGlassOnlyBack() {
        glassOnlyBack = true;
    }

    public boolean hasSeparateGlassButtons() {
        return separateGlassButtons;
    }

    public void setSeparateGlassButtons(boolean value) {
        if (app.exteraless.features.BuiltInFeatures.originalTelegramHeaders()) value = nativeIosGlassLayout;
        if (separateGlassButtons == value) return;
        separateGlassButtons = value;
        if (!value) {
            headerButtonPills.clear();
            selectionButtonPills.clear();
        }
        if (backButtonImageView != null) {
            // иконка стрелки уезжает вместе с кругом: круг теперь начинается с getEdgeMargin(), а не с 6dp
            backButtonImageView.setTranslationX(value
                    ? dp(2) + app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin() - dp(6)
                    : dp(2));
        }
        if (value) {
            setItemsColor(itemsColor, false);
            setItemsColor(itemsActionModeColor, true);
        }
        if (menu != null) {
            menu.setSeparateButtons(value);
            // правый круг должен стоять на том же отступе от края, что и круг «назад» слева (6dp)
            menu.setTranslationX(value ? dp(3) - app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin() : -dp(10));
        }
        if (actionMode != null) {
            actionMode.setSeparateButtons(value && !nativeIosGlassLayout);
            actionMode.setTranslationX(glassMode && (!value || nativeIosGlassLayout) ? -dp(10) : 0);
        }
        requestLayout();
        invalidate();
    }

    /** Поиск открыт, открывается или закрывается: меню в это время лежит по-другому. */
    public boolean isSearchActive() {
        return isSearchFieldVisible || searchFactor > 0f || (menu != null && menu.searchFieldVisible());
    }

    /** X центра самой правой видимой кнопки меню в координатах ActionBar, либо -1. */
    public float getLastMenuItemCenterX() {
        if (menu == null || isSearchActive()) return -1;
        float best = -1;
        for (int i = 0, n = menu.getChildCount(); i < n; i++) {
            final View item = menu.getChildAt(i);
            if (!(item instanceof ActionBarMenuItem) || item.getVisibility() != VISIBLE || item.getWidth() <= 0) continue;
            best = Math.max(best, menu.getX() + item.getX() + item.getWidth() / 2f);
        }
        return best;
    }

    /**
     * В стиле отдельных кнопок контейнер аватарки/названия сдвинут вправо вместе с плашкой, а плашка
     * по ширине поля ввода. Чтобы длинное название не вылезало за плашку, ужимаем контейнер справа.
     */
    @Override
    protected void measureChildWithMargins(View child, int parentWidthMeasureSpec, int widthUsed, int parentHeightMeasureSpec, int heightUsed) {
        if (separateGlassButtons && child instanceof ChatAvatarContainer avatar && avatar.hasSeparatedCenteredHeader()
                && child.getLayoutParams() instanceof MarginLayoutParams lp) {
            if (!isSearchActive()) {
                lp.leftMargin = (int) getTitlePlateVisibleLeft();
                // The container occupies the title plus avatar slot, not the
                // back button. A real extra action, if present, keeps its slot.
                final int menuWidth = menuHasVisibleItems() && menu != null ? Math.round(menu.getMeasuredWidth() * previewChromeFactor()) : 0;
                lp.rightMargin = app.exteraless.appearance.ChatHeaderUiHelper.getCenteredChatRightMargin(menuWidth);
                avatar.setTranslationX(0);
            }
        } else if (separateGlassButtons && child instanceof ChatAvatarContainer && chatAvatarContainer == null
                && child.getLayoutParams() instanceof MarginLayoutParams
                && menu != null && !isSearchActive()) {
            final MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
            if (avatarDefaultRightMargin < 0) {
                avatarDefaultRightMargin = lp.rightMargin;
            }
            final int width = MeasureSpec.getSize(parentWidthMeasureSpec);
            final int p = dp(6), s = dp(46);
            final int edge = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
            final int gapL = app.exteraless.appearance.ChatHeaderUiHelper.getLeftGap();
            final int gapR = app.exteraless.appearance.ChatHeaderUiHelper.getRightGap();
            final boolean hasBack = backButtonImageView != null && backButtonImageView.getVisibility() == View.VISIBLE;
            int visibleRight = width - edge - (menuHasVisibleItems() || reserveTitleMenuSlot ? s + gapL : 0);
            final int menuW = menu.getVisibility() == VISIBLE ? menu.getMeasuredWidth() : 0;
            if (menuW > 0) {
                // левый край первого круга: край меню + отступ кнопки 2dp + 1dp зазор круга внутри кнопки
                final int firstCircleLeft = Math.round(width + menu.getTranslationX() - menuW) + dp(3);
                visibleRight = Math.min(visibleRight, firstCircleLeft - gapR);
            }
            if (bottomPreviewChromeProgress >= 0f) {
                visibleRight = Math.round(lerp(width - edge, visibleRight, previewChromeFactor()));
            }
            final int shift = (hasBack ? edge + s + gapL - p : edge - p) - (hasBack ? s + p : 0);
            lp.rightMargin = Math.max(0, width - visibleRight + shift);
        } else if (separateGlassButtons && child instanceof ChatAvatarContainer && chatAvatarContainer == child
                && child.getLayoutParams() instanceof MarginLayoutParams
                && menu != null && !isSearchActive()) {
            // комментарии/темы: контейнер названия ужимаем по правому краю плашки, чтобы текст не вылезал на кнопки справа
            // и контейнер не перехватывал их нажатия
            final MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
            if (avatarDefaultRightMargin < 0) {
                avatarDefaultRightMargin = lp.rightMargin;
            }
            final int width = MeasureSpec.getSize(parentWidthMeasureSpec);
            final int p = dp(6), s = dp(46);
            final int edge = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
            final int gapL = app.exteraless.appearance.ChatHeaderUiHelper.getLeftGap();
            final int gapR = app.exteraless.appearance.ChatHeaderUiHelper.getRightGap();
            final boolean hasBack = backButtonImageView != null && backButtonImageView.getVisibility() == View.VISIBLE;
            int visibleRight = width - edge - (menuHasVisibleItems() || reserveTitleMenuSlot ? s + gapL : 0);
            final int menuW = menu.getVisibility() == VISIBLE ? menu.getMeasuredWidth() : 0;
            if (menuW > 0) {
                final int firstCircleLeft = Math.round(width + menu.getTranslationX() - menuW) + dp(3);
                visibleRight = Math.min(visibleRight, firstCircleLeft - gapR);
            }
            if (bottomPreviewChromeProgress >= 0f) {
                visibleRight = Math.round(lerp(width - edge, visibleRight, previewChromeFactor()));
            }
            final int stretchedLeft = edge - p + (hasBack ? Math.round((s + gapL) * previewChromeFactor()) : 0);
            final int containerLeft = stretchedLeft - chatAvatarContainer.getLeftPadding() + p + Math.round(glassAvatarGap);
            final int allowed = Math.max(dp(60), visibleRight - dp(12) - containerLeft);
            lp.rightMargin = Math.max(0, width - lp.leftMargin - allowed);
            if (useCommentSearchTransition()) commentSearchTitleMargin = lp.rightMargin;
        } else if (useCommentSearchTransition() && child == chatAvatarContainer
                && isSearchActive() && commentSearchTitleMargin >= 0
                && child.getLayoutParams() instanceof MarginLayoutParams) {
            ((MarginLayoutParams) child.getLayoutParams()).rightMargin = commentSearchTitleMargin;
        } else if (!separateGlassButtons && child instanceof ChatAvatarContainer && avatarDefaultRightMargin >= 0
                && child.getLayoutParams() instanceof MarginLayoutParams) {
            ((MarginLayoutParams) child.getLayoutParams()).rightMargin = avatarDefaultRightMargin;
        }
        super.measureChildWithMargins(child, parentWidthMeasureSpec, widthUsed, parentHeightMeasureSpec, heightUsed);
    }

    private int avatarDefaultRightMargin = -1;

    /** Видимый левый край плашки названия (правый край круга «назад» + зазор), в координатах ActionBar. */
    public float getTitlePlateVisibleLeft() {
        final int s = dp(46);
        final int edge = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
        final int gapL = app.exteraless.appearance.ChatHeaderUiHelper.getLeftGap();
        final boolean hasBack = backButtonImageView != null && backButtonImageView.getVisibility() == View.VISIBLE;
        return edge + (hasBack ? (s + gapL) * previewChromeFactor() : 0f);
    }

    /**
     * Есть ли справа хотя бы одна кнопка меню. Если кнопок нет (например, «N закреплённых сообщений»),
     * под круг справа ничего резервировать не нужно и плашка названия идёт до самого края.
     */
    private boolean menuHasVisibleItems() {
        if (hasForcedMenuWidth || hasForcedMenuMinWidth) {
            return true;
        }
        if (menu == null || menu.getVisibility() != VISIBLE) {
            return false;
        }
        for (int i = 0, n = menu.getChildCount(); i < n; i++) {
            final View item = menu.getChildAt(i);
            if (item instanceof ActionBarMenuItem && item.getVisibility() == VISIBLE) {
                return true;
            }
        }
        return false;
    }

    /** Сдвиг стрелки «назад» по X от позиции по умолчанию: так же стрелку рисует ActionBarLayout при переходе между экранами. */
    public float getBackButtonShiftX() {
        return backButtonImageView != null && backButtonImageView.getVisibility() == VISIBLE
                ? backButtonImageView.getTranslationX() : 0f;
    }

    /** Сдвиг стрелки «назад» по Y: центр кнопки минус центр стрелки, которую ActionBarLayout рисует при переходе (28dp от верха). */
    public float getBackButtonShiftY() {
        if (!glassMode || backButtonImageView == null || backButtonImageView.getVisibility() != VISIBLE
                || backButtonImageView.getMeasuredHeight() <= 0) {
            return 0f;
        }
        return backButtonImageView.getMeasuredHeight() / 2f - dp(28);
    }

    /** Видимый правый край плашки названия: до первого круга кнопок меню с зазором, либо до границы поля ввода. */
    public float getTitlePlateVisibleRight() {
        final int s = dp(46);
        final int edge = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
        final int gapL = app.exteraless.appearance.ChatHeaderUiHelper.getLeftGap();
        final int gapR = app.exteraless.appearance.ChatHeaderUiHelper.getRightGap();
        float right = getWidth() - edge - (menuHasVisibleItems() || reserveTitleMenuSlot ? s + gapL : 0);
        if (menu != null && menu.getVisibility() == VISIBLE) {
            for (int i = 0, n = menu.getChildCount(); i < n; i++) {
                final View item = menu.getChildAt(i);
                if (!(item instanceof ActionBarMenuItem) || item.getVisibility() != VISIBLE
                        || item.getWidth() <= 0 || item.getAlpha() <= 0f && !ActionBarPopupWindow.isReplacedAnchor(item)) continue;
                final float cx = menu.getX() + item.getX() + item.getWidth() / 2f;
                right = Math.min(right, cx - menuPillRadius(item.getWidth()) - gapR);
            }
        }
        return bottomPreviewChromeProgress >= 0f ? lerp(getWidth() - edge, right, previewChromeFactor()) : right;
    }

    public void setReserveTitleMenuSlot(boolean reserve) {
        if (reserveTitleMenuSlot == reserve) return;
        reserveTitleMenuSlot = reserve;
        requestLayout();
        invalidate();
    }

    private boolean groupChatHeaderActions;

    /** Some headers have a semantic, paired group even when other toolbar buttons are separate. */
    public void setGroupChatHeaderActions(boolean group) {
        groupChatHeaderActions = group;
        invalidate();
    }

    public void setAlignChatMenuToEdge(boolean align) {
        alignChatMenuToEdge = align;
        requestLayout();
    }

    private int menuPillRadius(int width) {
        return Math.min(dp(46), width) / 2;
    }

    /** Y центра круга кнопки меню в координатах ActionBar. */
    public float getMenuCircleCenterY() {
        return getHeight() - extraHeight - getCurrentActionBarHeight() / 2f;
    }

    public void setChatAvatarContainer(ChatAvatarContainer chatAvatarContainer) {
        this.chatAvatarContainer = chatAvatarContainer;
    }

    public void setupGlass(BlurredBackgroundDrawableViewFactory factory, BlurredBackgroundColorProvider colorProvider) {
        setupGlass(factory, colorProvider, false);
    }

    public void setupGlass(BlurredBackgroundDrawableViewFactory factory,
                           BlurredBackgroundColorProvider colorProvider,
                           boolean isForum) {
        setBackground(null);
        setClipChildren(false);
        glassMode = true;
        glassModeIsForum = isForum;
        glassButtonDrawables.clear();
        glassFactory = factory;
        glassColorProvider = colorProvider;

        glassDrawable = factory.create(this)
                .setColorProvider(colorProvider)
                .setPadding(dp(6));
        final int glassAvatarSizeDp = app.exteraless.appearance.ChatHeaderUiHelper.getChatAvatarSizeDp();
        glassAvatarGap = app.exteraless.appearance.ChatHeaderUiHelper.isMaterial3ChatHeaderStyle()
            ? dp(3.33f)
            : (dp(46) - app.exteraless.appearance.ChatHeaderUiHelper.getAvatarSizePx(glassAvatarSizeDp)) / 2f;
        glassDrawableLeftRadius = Math.min(dp(23),
            app.exteraless.appearance.ChatHeaderUiHelper.getChatAvatarRadius(glassAvatarSizeDp, isForum, false) + glassAvatarGap);
        glassAvatarRadius = glassDrawableLeftRadius;
        glassMenuAppliedOuterRadius = glassMenuAppliedInnerRadius = -1;
        glassDrawable.setRadius(glassDrawableLeftRadius, dp(23), dp(23), glassDrawableLeftRadius);


        glassDrawableBack = factory.create(this)
                .setColorProvider(colorProvider)
                .setRadius(dp(23))
                .setPadding(dp(6));

        glassDrawableMenu = factory.create(this)
                .setColorProvider(colorProvider)
                .setRadius(dp(23))
                .setPadding(dp(6));

        if (menu != null) {
            menu.setTranslationX(separateGlassButtons ? dp(3) - app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin() : -dp(10));
            menu.setGlassMode(true);
        }
        if (actionMode != null) {
            actionMode.setTranslationX(separateGlassButtons && !nativeIosGlassLayout ? 0 : -dp(10));
            actionMode.setGlassMode(true);
        }
        if (backButtonImageView != null) {
            backButtonImageView.setTranslationX(separateGlassButtons
                    ? dp(2) + app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin() - dp(6) : dp(2));
        }
    }

    private View getGlassMenuAvatarView(ChatAvatarContainer avatarContainer) {
        if (avatarContainer == null || avatarContainer.getVisibility() != VISIBLE || !avatarContainer.isAvatarCentered()) {
            return null;
        }
        final View avatarView = avatarContainer.getAvatarImageView();
        return avatarView != null && avatarView.getVisibility() == VISIBLE && avatarView.getWidth() > 0 ? avatarView : null;
    }

    private ChatAvatarContainer findGlassAvatarContainer() {
        if (chatAvatarContainer != null) {
            return chatAvatarContainer;
        }
        for (int i = 0; i < getChildCount(); i++) {
            final View child = getChildAt(i);
            if (child instanceof ChatAvatarContainer) {
                return (ChatAvatarContainer) child;
            }
        }
        return null;
    }

    public void updateGlassAvatarRadius(int avatarSizeDp, boolean isForum, boolean hasStories) {
        if (!glassMode || glassDrawable == null) {
            return;
        }
        glassModeIsForum = isForum;
        glassAvatarGap = app.exteraless.appearance.ChatHeaderUiHelper.isMaterial3ChatHeaderStyle()
            ? dp(3.33f)
            : (dp(46) - app.exteraless.appearance.ChatHeaderUiHelper.getAvatarSizePx(avatarSizeDp)) / 2f;
        final float radius = Math.min(dp(23),
            app.exteraless.appearance.ChatHeaderUiHelper.getChatAvatarRadius(avatarSizeDp, isForum, hasStories) + glassAvatarGap);
        if (radius == glassDrawableLeftRadius) {
            return;
        }
        glassDrawableLeftRadius = radius;
        glassAvatarRadius = radius;
        glassMenuAppliedOuterRadius = glassMenuAppliedInnerRadius = -1;
        glassDrawable.setRadius(glassDrawableLeftRadius, dp(23), dp(23), glassDrawableLeftRadius);
        invalidate();
    }

    /* Menus in the overlay of the screen (see ActionBarMenuItem#setSubMenuOverlayProvider) */

    private BlurredBackgroundDrawableViewFactory glassFactory;
    private BlurredBackgroundColorProvider glassColorProvider;
    private BlurredBackgroundDrawableViewFactory menuGlassFactory;
    private GlassSourceCrossfade menuGlassSource;
    private int menuRise;
    private SimpleActionBarMenuOverlay openMenuOverlay;
    private ActionBarMenuItem openMenuItem;
    private final RectF menuItemRect = new RectF();

    /**
     * The glass of the menus in the overlay: the glass of the buttons going over to frosted glass by {@code source}'s
     * progress; without a factory the menus are on the glass of the buttons.
     */
    public void setMenuGlass(BlurredBackgroundDrawableViewFactory factory, GlassSourceCrossfade source) {
        menuGlassFactory = factory;
        menuGlassSource = source;
    }

    private BlurredBackgroundColorProvider cornerMenuColors;

    public void setCornerMenu(BlurredBackgroundColorProvider colors) {
        cornerMenuColors = colors;
        setMenuRise(0);
    }

    public boolean usesCornerMenu() {
        return cornerMenuColors != null;
    }

    public void setMenuRise(int rise) {
        menuRise = rise;
    }

    @Override
    public int getMenuRise() {
        if (openMenuItem != null && openMenuItem.getParent() == actionMode) {
            return -dp(54);
        }
        return menuRise;
    }

    @Override
    public BlurredBackgroundDrawable createMenuGlass(View owner) {
        final BlurredBackgroundDrawableViewFactory factory = menuGlassFactory != null ? menuGlassFactory : glassFactory;
        if (factory == null) {
            return null;
        }
        return factory.create(owner).setColorProvider(glassColorProvider).setRadius(dp(23)).setPadding(dp(6));
    }

    @Override
    public BlurredBackgroundColorProvider getMenuGlassColorProvider() {
        return cornerMenuColors != null ? cornerMenuColors : glassColorProvider;
    }

    @Override
    public int getButtonsGlassBackgroundColor() {
        return glassColorProvider != null ? glassColorProvider.getBackgroundColor() : 0;
    }

    @Override
    public BlurredBackgroundColorProvider getButtonsGlassColorProvider() {
        return glassColorProvider;
    }

    @Override
    public boolean hasMenuGlassStroke() {
        return cornerMenuColors == null;
    }

    @Override
    public void setMenuGlassFrostedProgress(float progress) {
        if (menuGlassSource != null) {
            menuGlassSource.setProgress(progress);
        }
    }

    @Override
    public boolean getMenuItemGlassRect(ActionBarMenuItem item, RectF out) {
        final int p = dp(6);
        final int s = dp(46);
        final ChatAvatarContainer centeredAvatar = findGlassAvatarContainer();
        final View avatarView = getGlassMenuAvatarView(centeredAvatar);
        if (separateGlassButtons && centeredAvatar != null && centeredAvatar.hasSeparatedCenteredHeader()
                && avatarView != null && item.getAnchor() == avatarView) {
            final float cx = centeredAvatar.getX() + avatarView.getX() + avatarView.getWidth() / 2f;
            final float cy = centeredAvatar.getY() + avatarView.getY() + avatarView.getHeight() / 2f;
            out.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
            return false;
        }
        if (item.getParent() == menu && !usesCornerMenu() && !separateGlassButtons && glassDrawableMenu != null && !doNotDrawGlassMenu && !glassOnlyBack
                && searchFactor == 0 && getActionModeFactor() == 0 && !glassDrawableMenu.getBounds().isEmpty()) {
            out.set(glassDrawableMenu.getBounds());
            out.inset(p, p);
            if (getGlassMenuAvatarView(findGlassAvatarContainer()) == null) {
                return true;
            }
            out.left = Math.max(out.left, out.right - s);
            return false;
        }
        final View itemMenu = (View) item.getParent();
        // Compact selection actions can be narrower than 46dp, and their
        // padding includes status-bar space. Use exactly the drawn circle.
        final boolean selection = itemMenu != null && itemMenu == actionMode;
        final float half = (selection ? Math.min(s, item.getWidth()) : s) / 2f;
        final float cx = (itemMenu != null ? itemMenu.getX() : 0) + item.getX() + item.getWidth() / 2f;
        final float cy = selection ? itemMenu.getY() + itemMenu.getPaddingTop() + (itemMenu.getHeight() - itemMenu.getPaddingTop()) / 2f
                : getHeight() - extraHeight - (getCurrentActionBarHeight() + s) / 2f + half;
        if (separateGlassButtons && !nativeIosGlassLayout && app.exteraless.features.BuiltInFeatures.groupHeaderButtons()) {
            if (selection && selectionButtonPills.getBounds(cx - itemMenu.getX(), out)) {
                out.offset(itemMenu.getX(), itemMenu.getY());
                return false;
            }
            if (!selection && headerButtonPills.getBounds(cx, out)) return false;
        }
        final float halfHeight = selection && separateGlassButtons && !nativeIosGlassLayout
                && app.exteraless.features.BuiltInFeatures.groupHeaderButtons() ? s / 2f : half;
        out.set(cx - half, cy - halfHeight, cx + half, cy + halfHeight);
        return false;
    }

    @Override
    public View getMenuView() {
        return menu;
    }

    @Override
    public void setMenuOverlay(SimpleActionBarMenuOverlay overlay, ActionBarMenuItem item) {
        openMenuOverlay = overlay;
        openMenuItem = item;
        invalidate();
    }

    @Override
    public SimpleActionBarMenuOverlay getOpenMenuOverlay() {
        return openMenuOverlay;
    }

    @Override
    public Theme.ResourcesProvider getMenuResourcesProvider() {
        return resourcesProvider;
    }

    /** A menu growing out of the pill of the buttons takes over its glass and its buttons. */
    private boolean isMenuPillInOverlay() {
        return openMenuItem != null && openMenuItem.getParent() == menu && getMenuItemGlassRect(openMenuItem, menuItemRect);
    }

    public boolean isMenuOverlayOpened() {
        return openMenuOverlay != null && openMenuOverlay.isOpened();
    }

    public void closeMenuOverlay(boolean animated) {
        if (openMenuOverlay != null) {
            openMenuOverlay.close(animated);
        }
    }

    public INavigationLayout.BackButtonState getBackButtonState() {
        if (backButtonDrawable instanceof INavigationLayout.IBackButtonDrawable) {
            return ((INavigationLayout.IBackButtonDrawable) backButtonDrawable).getBackButtonState();
        }
        return backButtonState;
    }

    private void createBackButtonImage() {
        if (backButtonImageView != null) {
            return;
        }
        backButtonImageView = new UnreadImageView(getContext());
        backButtonImageView.setScaleType(ImageView.ScaleType.CENTER);
        backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsBackgroundColor));
        backButtonImageView.setPadding(dp(1), 0, 0, 0);
        addView(backButtonImageView, LayoutHelper.createFrame(54, 54, Gravity.LEFT | Gravity.TOP));

        backButtonImageView.setOnClickListener(v -> {
            if (!actionModeVisible && isSearchFieldVisible) {
                closeSearchField();
                return;
            }
            if (actionBarMenuOnItemClick != null) {
                actionBarMenuOnItemClick.onItemClick(-1);
            }
        });
        backButtonImageView.setContentDescription(LocaleController.getString(R.string.AccDescrGoBack));
    }

    public Drawable getBackButtonDrawable() {
        return backButtonDrawable;
    }

    public void setBackButtonDrawable(Drawable drawable) {
        if (backButtonImageView == null) {
            createBackButtonImage();
        }
        backButtonImageView.setVisibility(drawable == null ? GONE : VISIBLE);
        backButtonImageView.setImageDrawable(backButtonDrawable = drawable);
        if (bottomPreviewChromeProgress >= 0f) backButtonImageView.setAlpha(previewChromeFactor());
        if (drawable instanceof BackDrawable) {
            BackDrawable backDrawable = (BackDrawable) drawable;
            backDrawable.useHeaderIcon(getContext());
            backDrawable.setRotation(isActionModeShowed() ? 1 : 0, false);
            backDrawable.setRotatedColor(itemsActionModeColor);
            backDrawable.setColor(itemsColor);
        } else if (drawable instanceof MenuDrawable) {
            MenuDrawable menuDrawable = (MenuDrawable) drawable;
            menuDrawable.useHeaderIcon(getContext());
            menuDrawable.setBackColor(actionBarColor);
            menuDrawable.setIconColor(itemsColor);
        } else if (drawable instanceof BitmapDrawable || drawable instanceof VectorDrawable) {
            backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        }
        if (mAlwaysApplyColorFilterToBackButton) {
            backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        }

        checkBackButtonLayerType();
    }

    private void checkBackButtonLayerType() {
        if (backButtonImageView == null) {
            return;
        }

        // BackDrawable is expensive for render thread because it uses PathStencilCoverOp

        final Drawable drawable = backButtonImageView.getDrawable();
        final int layerToSet = (drawable instanceof BackDrawable || drawable instanceof MenuDrawable) ?
                View.LAYER_TYPE_HARDWARE :
                View.LAYER_TYPE_NONE;

        if (backButtonImageView.getLayerType() != layerToSet) {
            backButtonImageView.setLayerType(layerToSet, null);
            backButtonImageView.invalidate();
        }
    }

    public void setBackButtonContentDescription(CharSequence description) {
        if (backButtonImageView != null) {
            backButtonImageView.setContentDescription(description);
        }
    }

    public void setSupportsHolidayImage(boolean value) {
        supportsHolidayImage = value;
        for (SimpleTextView title : titleTextView) if (title != null) title.setSupportsTitleLights(value);
        if (supportsHolidayImage) {
            fontMetricsInt = new Paint.FontMetricsInt();
            rect = new Rect();
        }
        invalidate();
    }

    public BackupImageView getSearchAvatarImageView() {
        return avatarSearchImageView;
    }

    public void setSearchAvatarImageView(BackupImageView backupImageView) {
        if (avatarSearchImageView == backupImageView) {
            return;
        }
        if (avatarSearchImageView != null) {
            removeView(avatarSearchImageView);
        }
        avatarSearchImageView = backupImageView;
        if (avatarSearchImageView != null) {
            addView(avatarSearchImageView);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (supportsHolidayImage && !titleOverlayShown && !LocaleController.isRTL && ev.getAction() == MotionEvent.ACTION_DOWN) {
            Drawable drawable = Theme.getCurrentHolidayDrawable();
            if (drawable != null && drawable.getBounds().contains((int) ev.getX(), (int) ev.getY())) {
                manualStart = true;
                if (snowflakesEffect == null) {
                    fireworksEffect = null;
                    snowflakesEffect = new SnowflakesEffect(0);
                    titleTextView[0].invalidate();
                    invalidate();
                } else {
                    snowflakesEffect = null;
                    fireworksEffect = new FireworksEffect();
                    titleTextView[0].invalidate();
                    invalidate();
                }
            }
        }
        return interceptTouchEventListener != null && interceptTouchEventListener.onTouch(this, ev) || super.onInterceptTouchEvent(ev);
    }

    /** Переводит точку из координат дочернего вью в координаты этого ActionBar с учётом матриц родителей. */
    private void mapFromDescendant(View view, float[] point) {
        View v = view;
        while (v != null && v != this) {
            v.getMatrix().mapPoints(point);
            point[0] += v.getLeft() - v.getScrollX();
            point[1] += v.getTop() - v.getScrollY();
            if (!(v.getParent() instanceof View)) {
                break;
            }
            v = (View) v.getParent();
        }
    }

    protected boolean shouldClipChild(View child) {
        return clipContent && (child == titleTextView[0] || child == titleTextView[1] || child == subtitleTextView || child == menu || child == backButtonImageView || child == additionalSubtitleTextView || child == titlesContainer);
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (parentFragment != null && parentFragment.getParentLayout() != null && parentFragment.getParentLayout().isActionBarInCrossfade()) {
            return false;
        }
        if (drawBackButton && child == backButtonImageView) {
            return true;
        }
        if (child == menu && openMenuItem != null && isMenuPillInOverlay()) {
            return true;
        }

        boolean clip = shouldClipChild(child);
        if (clip) {
            canvas.save();
            canvas.clipRect(0, -getTranslationY() + (occupyStatusBar ? getStatusBarInset() : 0), getMeasuredWidth(), getMeasuredHeight());
        }
        boolean result = super.drawChild(canvas, child, drawingTime);
        if (supportsHolidayImage && !titleOverlayShown && !LocaleController.isRTL && (child == titleTextView[0] || child == titleTextView[1] || child == titlesContainer && useContainerForTitles)) {
            Drawable drawable = Theme.getCurrentHolidayDrawable();
            if (drawable != null) {
                SimpleTextView titleView = child == titlesContainer ? titleTextView[0] : (SimpleTextView) child;
                if (titleView != null && titleView.getVisibility() == View.VISIBLE && titleView.getText() != null && titleView.getText().toString().endsWith("ss")) {
                    final float[] span = titleView.getLastTwoLettersSpan();
                    if (span != null) {
                        // Точки считаются в координатах ActionBar через матрицы всех родителей,
                        // поэтому масштаб и сдвиг контейнера заголовка не смещают шапочку.
                        final float[] left = {span[0], span[2]};
                        final float[] right = {span[1], span[2]};
                        mapFromDescendant(titleView, left);
                        mapFromDescendant(titleView, right);
                        app.exteraless.appearance.NewYearHat.draw(canvas, drawable, left[0], right[0], left[1],
                                (titlesContainer != null ? titlesContainer.getAlpha() : 1f) * titleView.getAlpha());
                        if (overlayTitleAnimationInProgress) {
                            child.invalidate();
                            invalidate();
                        }
                    }
                }
            }
            if (NekoConfig.actionBarDecoration.Int() == 3) {
                if (snowflakesEffect != null) {
                    snowflakesEffect = null;
                }
                if (fireworksEffect != null) {
                    fireworksEffect = null;
                }
            } else if (NekoConfig.actionBarDecoration.Int() == 2) {
                if (fireworksEffect == null) {
                    fireworksEffect = new FireworksEffect();
                }
            } else if (NekoConfig.actionBarDecoration.Int() == 1 || Theme.canStartHolidayAnimation()) {
                if (snowflakesEffect == null) {
                    snowflakesEffect = new SnowflakesEffect(0);
                }
            } else if (!manualStart) {
                if (snowflakesEffect != null) {
                    snowflakesEffect = null;
                }
                if (fireworksEffect != null) {
                    fireworksEffect = null;
                }
            }
            if (snowflakesEffect != null) {
                snowflakesEffect.onDraw(this, canvas);
            } else if (fireworksEffect != null) {
                fireworksEffect.onDraw(this, canvas);
            }
        }
        if (clip) {
            canvas.restore();
        }
        return result;
    }

    @Override
    public void setTranslationY(float translationY) {
        super.setTranslationY(translationY);
        if (clipContent) {
            invalidate();
        }
    }

    public void setBackButtonImage(int resource) {
        if (backButtonImageView == null) {
            createBackButtonImage();
        }
        backButtonImageView.setVisibility(resource == 0 ? GONE : VISIBLE);
        backButtonImageView.setImageResource(resource);
        backButtonDrawable = backButtonImageView.getDrawable();
        backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        checkBackButtonLayerType();
    }

    private boolean mAlwaysApplyColorFilterToBackButton;

    public void alwaysApplyColorFilterToBackButton() {
        mAlwaysApplyColorFilterToBackButton = true;
    }

    private void createSubtitleTextView() {
        if (subtitleTextView != null) {
            return;
        }
        subtitleTextView = new SimpleTextView(getContext());
        subtitleTextView.setGravity(isCentered() ? Gravity.CENTER : Gravity.LEFT);
        subtitleTextView.setVisibility(GONE);
        ThemeBind.textColor(subtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
        addView(subtitleTextView, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
    }

    public void createAdditionalSubtitleTextView() {
        if (additionalSubtitleTextView != null) {
            return;
        }
        additionalSubtitleTextView = new SimpleTextView(getContext());
        additionalSubtitleTextView.setGravity(isCentered() ? Gravity.CENTER : Gravity.LEFT);
        additionalSubtitleTextView.setVisibility(GONE);
        ThemeBind.textColor(additionalSubtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
        addView(additionalSubtitleTextView, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
    }

    public SimpleTextView getAdditionalSubtitleTextView() {
        return additionalSubtitleTextView;
    }

    public void setAddToContainer(boolean value) {
        addToContainer = value;
    }

    public boolean shouldAddToContainer() {
        return addToContainer;
    }

    public void setClipContent(boolean value) {
        clipContent = value;
    }

    public void setSubtitle(CharSequence value) {
        if (value != null && subtitleTextView == null) {
            createSubtitleTextView();
        }
        if (subtitleTextView != null) {
            boolean isEmpty = TextUtils.isEmpty(value);
            subtitleTextView.setVisibility(!isEmpty && !isSearchFieldVisible ? VISIBLE : GONE);
            subtitleTextView.setAlpha(1f);
            if (!isEmpty) {
                subtitleTextView.setText(value);
            }
            subtitle = value;
        }
    }

    private void createTitleTextView(int i) {
        if (titleTextView[i] != null) {
            return;
        }
        titleTextView[i] = new SimpleTextView(getContext());
        titleTextView[i].setSupportsTitleLights(supportsHolidayImage);
        titleTextView[i].setGravity(/*isCenterTitle*/isCentered() || centerTitleAndGlass ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
        if (titleColorToSet != 0) {
            titleTextView[i].setTextColor(titleColorToSet);
        } else {
            ThemeBind.textColor(titleTextView[i], Theme.key_actionBarDefaultTitle, resourcesProvider);
        }
        titleTextView[i].setEmojiColor(titleTextView[i].getTextColor());
        titleTextView[i].setTypeface(AndroidUtilities.bold());
        titleTextView[i].setDrawablePadding(dp(4));
        titleTextView[i].setPadding(0, dp(8), 0, dp(8));
        titleTextView[i].setRightDrawableTopPadding(-dp(1));
        if (useContainerForTitles) {
            titlesContainer.addView(titleTextView[i], 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
        } else {
            addView(titleTextView[i], 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
        }
        if (AppearanceConfig.titleTextScrolls() && titleScrollNonFitText) {
            titleTextView[i].setScrollNonFitText(true);
        }
    }

    private boolean isCenterTitle;

    public void centerTitle() {
        isCenterTitle = true;
        if (titleTextView != null) {
            for (int a = 0; a < titleTextView.length; a++) {
                if (titleTextView[a] != null) {
                    titleTextView[a].setGravity(Gravity.CENTER);
                }
            }
        }
    }

    public void setSectionsBackground() {
        this.drawSectionsBackground = true;
    }

    private int centeredGlassTitleLeft() {
        return backButtonImageView != null && backButtonImageView.getVisibility() == VISIBLE
                ? app.exteraless.appearance.ChatHeaderUiHelper.getTitleInsetWithBackButton()
                : app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
    }

    private int centeredGlassTitleRight(int width) {
        int edge = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
        if (menu == null || !menuHasVisibleItems() || isSearchFieldVisible) {
            return width - (symmetricTitlePill ? centeredGlassTitleLeft()
                    : edge + (reserveTitleMenuSlot ? dp(46) + app.exteraless.appearance.ChatHeaderUiHelper.getRightGap() : 0));
        }
        // The menu uses 48dp items, 2dp margins, and the same edge inset as the back button.
        return measuredMenuPillLeft(width) - app.exteraless.appearance.ChatHeaderUiHelper.getRightGap();
    }

    private int centeredGlassTitleX(int width) {
        return separateGlassButtons
                ? (centeredGlassTitleLeft() + Math.max(centeredGlassTitleLeft(), centeredGlassTitleRight(width))) / 2
                : width / 2;
    }

    public void setSymmetricTitlePill(boolean symmetric) {
        symmetric &= !app.exteraless.features.BuiltInFeatures.originalTelegramHeaders();
        if (symmetricTitlePill == symmetric) return;
        symmetricTitlePill = symmetric;
        requestLayout();
        invalidate();
    }

    /** Opt in for long localized picker titles; never shrink below 16dp. */
    public void setFitTitleToWidth(boolean fit) {
        if (fitTitleToWidth == fit) return;
        fitTitleToWidth = fit;
        requestLayout();
    }

    private static int fittedTitleSize(int preferred, float desiredWidth, int availableWidth) {
        if (availableWidth <= 0 || desiredWidth <= availableWidth) return preferred;
        return Math.max(Math.min(preferred, 16), (int) (preferred * availableWidth / desiredWidth));
    }

    private int titleSizeForWidth(SimpleTextView title, int preferred, int availableWidth) {
        if (!fitTitleToWidth || title.getText() == null) return preferred;
        final float currentSize = title.getTextPaint().getTextSize();
        if (currentSize <= 0) return preferred;
        final float desiredWidth = title.getTextPaint().measureText(title.getText().toString()) * dp(preferred) / currentSize;
        return fittedTitleSize(preferred, desiredWidth, availableWidth - dp(2));
    }

    public void setCenterTitleAndGlass(boolean value) {
        if (centerTitleAndGlass == value) {
            return;
        }
        centerTitleAndGlass = value;
        for (SimpleTextView title : titleTextView) {
            if (title != null) {
                title.setGravity(isCentered() || value ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
            }
        }
        if (subtitleTextView != null) {
            subtitleTextView.setGravity(isCentered() || value ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
        }
        requestLayout();
        invalidate();
    }

    public void setTitleRightMargin(int value) {
        titleRightMargin = value;
    }

    public void setTitle(CharSequence value) {
        setTitle(value, null);
    }

    public void setTitle(CharSequence value, Drawable rightDrawable) {
        if (value != null && titleTextView[0] == null) {
            createTitleTextView(0);
        }
        if (titleTextView[0] != null) {
            titleTextView[0].setVisibility(value != null && !isSearchFieldVisible ? VISIBLE : INVISIBLE);
            titleTextView[0].setText(lastTitle = value);
            if (attached && lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(null);
            }
            lastRightDrawable = rightDrawable;
            final Drawable visibleRightDrawable = getVisibleTitleRightDrawable(rightDrawable);
            titleTextView[0].setRightDrawable(visibleRightDrawable);
            if (attached && visibleRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) visibleRightDrawable).setParentView(titleTextView[0]);
            }
            titleTextView[0].setRightDrawableOnClick(visibleRightDrawable != null ? rightDrawableOnClickListener : null);
        }
        fromBottom = false;
    }

    private Drawable getVisibleTitleRightDrawable(Drawable drawable) {
        return AppearanceConfig.hideActionBarStatus()
                || drawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable swap && swap.isEmpty()
                ? null : drawable;
    }

    public void setRightDrawableOnClick(OnClickListener onClickListener) {
        rightDrawableOnClickListener = onClickListener;
        // A SwapAnimatedEmojiDrawable keeps a fixed intrinsic width even when cleared.
        Drawable visible = titleOverlayShown ? null : getVisibleTitleRightDrawable(lastRightDrawable);
        if (attached && lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable swap) {
            swap.setParentView(visible != null ? titleTextView[0] : null);
        }
        for (SimpleTextView title : titleTextView) {
            if (title != null) title.setRightDrawable(visible);
        }
        if (titleTextView[0] != null) {
            titleTextView[0].setRightDrawableOnClick(visible != null ? rightDrawableOnClickListener : null);
        }
        if (titleTextView[1] != null) {
            titleTextView[1].setRightDrawableOnClick(visible != null ? rightDrawableOnClickListener : null);
        }
    }

    public void setTitleColor(int color) {
        if (titleTextView[0] == null) {
            createTitleTextView(0);
        }
        titleColorToSet = color;
        // the caller owns the title color now: drop the default key binding so a theme switch does not overwrite it
        ThemeBind.clear(titleTextView[0]);
        titleTextView[0].setTextColor(color);
        titleTextView[0].setEmojiColor(color);
        if (titleTextView[1] != null) {
            ThemeBind.clear(titleTextView[1]);
            titleTextView[1].setTextColor(color);
            titleTextView[1].setEmojiColor(color);
        }
    }

    int getTitleColorToSet() {
        return titleColorToSet;
    }

    int getSubtitleColorInternal() {
        return subtitleTextView != null ? subtitleTextView.getTextColor() : 0;
    }

    public void setSubtitleColor(int color) {
        if (subtitleTextView == null) {
            createSubtitleTextView();
        }
        ThemeBind.clear(subtitleTextView);
        subtitleTextView.setTextColor(color);
    }

    public void setTitleScrollNonFitText(boolean b) {
        if (titleTextView[0] != null) {
            titleTextView[0].setScrollNonFitText(b);
        }
        if (AppearanceConfig.titleTextScrolls()) {
            titleScrollNonFitText = b;
        }
    }

    public void setPopupItemsColor(int color, boolean icon, boolean forActionMode) {
        if (forActionMode && actionMode != null) {
            actionMode.setPopupItemsColor(color, icon);
        } else if (!forActionMode && menu != null) {
            menu.setPopupItemsColor(color, icon);
        }
    }

    public void setPopupItemsSelectorColor(int color, boolean forActionMode) {
        if (forActionMode && actionMode != null) {
            actionMode.setPopupItemsSelectorColor(color);
        } else if (!forActionMode && menu != null) {
            menu.setPopupItemsSelectorColor(color);
        }
    }

    public void setPopupBackgroundColor(int color, boolean forActionMode) {
        if (forActionMode && actionMode != null) {
            actionMode.redrawPopup(color);
        } else if (!forActionMode && menu != null) {
            menu.redrawPopup(color);
        }
    }

    public SimpleTextView getSubtitleTextView() {
        return subtitleTextView;
    }

    public SimpleTextView getTitleTextView() {
        return titleTextView[0];
    }

    public Paint.FontMetricsInt getTitleFontMetricsInt() {
        if (titleTextView[0] == null) {
            TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            paint.setTextSize(dp(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 18 : 20));
            return paint.getFontMetricsInt();
        }
        return titleTextView[0].getPaint().getFontMetricsInt();
    }

    public SimpleTextView getTitleTextView2() {
        return titleTextView[1];
    }

    public String getTitle() {
        if (titleTextView[0] == null) {
            return null;
        }
        return titleTextView[0].getText().toString();
    }

    public String getSubtitle() {
        if (subtitleTextView == null || subtitle == null) {
            return null;
        }
        return subtitle.toString();
    }

    public ActionBarMenu createMenu() {
        if (menu != null) {
            return menu;
        }
        menu = new ActionBarMenu(getContext(), this);
        addView(menu, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.RIGHT));
        return menu;
    }

    public void setActionBarMenuOnItemClick(ActionBarMenuOnItemClick listener) {
        actionBarMenuOnItemClick = listener;
    }

    public ActionBarMenuOnItemClick getActionBarMenuOnItemClick() {
        return actionBarMenuOnItemClick;
    }

    public ImageView getBackButton() {
        return backButtonImageView;
    }

    public ActionBarMenu createActionMode() {
        return createActionMode(true, null);
    }

    public boolean actionModeIsExist(String tag) {
        if (actionMode != null && ((actionModeTag == null && tag == null) || (actionModeTag != null && actionModeTag.equals(tag)))) {
            return true;
        }
        return false;
    }

    private Runnable doOnActionModeFactorChanged;

    public void setOnActionModeFactorChangeListener(Runnable listener) {
        doOnActionModeFactorChanged = listener;
    }

    public float getActionModeFactor() {
        return actionMode != null ? actionMode.getAlpha() : 0;
    }

    public ActionBarMenu createActionMode(boolean needTop, String tag) {
        if (actionModeIsExist(tag)) {
            return actionMode;
        }
        if (actionMode != null) {
            removeView(actionMode);
            actionMode = null;
        }
        actionModeTag = tag;
        actionMode = new ActionBarMenu(getContext(), this) {
            @Override
            public void setBackgroundColor(int color) {
                actionModeColor = color;
                if (!blurredBackground) {
                    super.setBackgroundColor(actionModeColor);
                }
            }

            @Override
            protected void dispatchDraw(Canvas canvas) {
                if (blurredBackground && blurredBackgroundDrawer != null && drawBlur && actionModeColor != 0) {
                    rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
                    blurScrimPaint.setColor(actionModeColor);
                    blurredBackgroundDrawer.drawBlurRect(canvas, 0, rectTmp, blurScrimPaint);
                }
                if (separateGlassButtons && !nativeIosGlassLayout && ActionBar.this.glassMode) {
                    final int size = dp(46);
                    final int center = getPaddingTop() + (getHeight() - getPaddingTop()) / 2;
                    boolean group = app.exteraless.features.BuiltInFeatures.groupHeaderButtons();
                    if (group) selectionButtonPills.reset();
                    for (int i = 0; i < getChildCount(); i++) {
                        View child = getChildAt(i);
                        if (!(child instanceof ActionBarMenuItem item) || item.getIconView() == null
                                || child.getVisibility() != VISIBLE) continue;
                        final boolean reserved = item == openMenuItem && openMenuOverlay != null && openMenuOverlay.takesAnchorSurface();
                        if (!reserved && child.getAlpha() <= 0f || reserved && !group) continue;
                        int radius = Math.min(size, child.getWidth()) / 2;
                        if (radius <= 0) continue;
                        int cx = Math.round(child.getX() + child.getWidth() / 2f);
                        if (group) selectionButtonPills.add(cx, radius, dp(23), child.getAlpha(),
                                item.getHeaderPressProgress(), item.getIconView(), reserved);
                        else drawSolidShape(canvas, cx - radius, center - radius, cx + radius, center + radius, 0, child.getAlpha());
                    }
                    if (group) selectionButtonPills.draw(canvas, center, 1f, resourcesProvider);
                    else selectionButtonPills.clear();
                } else {
                    selectionButtonPills.clear();
                }
                super.dispatchDraw(canvas);
            }

            @Override
            public void setAlpha(float alpha) {
                super.setAlpha(alpha);
                if (alpha <= 0f) selectionButtonPills.clear();
                ActionBar.this.invalidate();
                if (doOnActionModeFactorChanged != null) {
                    doOnActionModeFactorChanged.run();
                }
            }
        };
        actionMode.setTranslationX(glassMode && (!separateGlassButtons || nativeIosGlassLayout) ? -dp(10) : 0);
        actionMode.setGlassMode(glassMode);
        actionMode.setSeparateButtons(separateGlassButtons && !nativeIosGlassLayout);
        actionMode.isActionMode = true;
        actionMode.setClickable(true);
        if (!glassMode) {
            ThemeBind.backgroundColor(actionMode, Theme.key_actionBarActionModeDefault, resourcesProvider);
        }
        addView(actionMode, indexOfChild(backButtonImageView));
        actionMode.setPadding(0, occupyStatusBar ? getStatusBarInset() : 0, 0, 0);
        FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionMode.getLayoutParams();
        layoutParams.height = LayoutHelper.MATCH_PARENT;
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.bottomMargin = extraHeight;
        layoutParams.gravity = Gravity.RIGHT;
        actionMode.setLayoutParams(layoutParams);
        actionMode.setVisibility(INVISIBLE);

//        if (occupyStatusBar && needTop && actionModeTop == null && !blurredBackground) {
//            actionModeTop = new View(getContext());
//            actionModeTop.setBackgroundColor(getThemedColor(Theme.key_actionBarActionModeDefaultTop));
//            addView(actionModeTop);
//            layoutParams = (FrameLayout.LayoutParams) actionModeTop.getLayoutParams();
//            layoutParams.height = AndroidUtilities.statusBarHeight;
//            layoutParams.width = LayoutHelper.MATCH_PARENT;
//            layoutParams.gravity = Gravity.TOP | Gravity.LEFT;
//            actionModeTop.setLayoutParams(layoutParams);
//            actionModeTop.setVisibility(INVISIBLE);
//        }

        return actionMode;
    }

    public void onDrawCrossfadeContent(Canvas canvas, boolean front, boolean hideBackDrawable, float progress) {
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if ((!hideBackDrawable || ch != backButtonImageView) && ch.getVisibility() == View.VISIBLE && ch instanceof ActionBarMenu) {
                canvas.save();
                canvas.translate(ch.getX(), ch.getY());
                ch.draw(canvas);
                canvas.restore();
            }
        }

        canvas.save();
        canvas.translate(front ? getWidth() * progress * 0.5f : -getWidth() * 0.4f * (1f - progress), 0);
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if ((!hideBackDrawable || ch != backButtonImageView) && ch.getVisibility() == View.VISIBLE && ch.getAlpha() != 0 && !(ch instanceof ActionBarMenu)) {
                canvas.save();
                canvas.translate(ch.getX(), ch.getY());
                ch.draw(canvas);
                canvas.restore();
            }
        }
        canvas.restore();
    }

    public void showActionMode() {
        showActionMode(true, null, null, null, null, null, 0);
    }

    public void showActionMode(boolean animated) {
        showActionMode(animated, null, null, null, null, null, 0);
    }

    public void showActionMode(boolean animated, View extraView, View showingView, View[] hidingViews, boolean[] hideView, View translationView, int translation) {
        if (actionMode == null || actionModeVisible) {
            return;
        }
        actionModeVisible = true;
        checkMenuItemsWidth();
        if (animated) {
            ArrayList<Animator> animators = new ArrayList<>();
            animators.add(ObjectAnimator.ofFloat(actionMode, View.ALPHA, 0.0f, 1.0f));
            if (hidingViews != null) {
                for (int a = 0; a < hidingViews.length; a++) {
                    if (hidingViews[a] != null) {
                        animators.add(ObjectAnimator.ofFloat(hidingViews[a], View.ALPHA, 1.0f, 0.0f));
                    }
                }
            }
            if (showingView != null) {
                animators.add(ObjectAnimator.ofFloat(showingView, View.ALPHA, 0.0f, 1.0f));
            }
            if (translationView != null) {
                animators.add(ObjectAnimator.ofFloat(translationView, View.TRANSLATION_Y, translation));
                actionModeTranslationView = translationView;
            }
            actionModeExtraView = extraView;
            actionModeShowingView = showingView;
            actionModeHidingViews = hidingViews;
            if (actionModeExtraView != null) {
                animators.add(ObjectAnimator.ofFloat(actionModeExtraView, View.TRANSLATION_Y, 0));
            }
            if (actionModeColor == 0) {
                if (!isSearchFieldVisible) {
                    if (titleTextView[0] != null) {
                        animators.add(ObjectAnimator.ofFloat(titleTextView[0], View.ALPHA, 0));
                    }
                    if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                        animators.add(ObjectAnimator.ofFloat(subtitleTextView, View.ALPHA, 0));
                    }
                }
                if (menu != null) {
                    animators.add(ObjectAnimator.ofFloat(menu, View.ALPHA, 0));
                }
            }
            final int color = actionModeColor == 0 ? actionBarColor : actionModeColor;
            if (color == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else if (ColorUtils.calculateLuminance(color) < 0.7f) {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
            } else {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
            }
            if (actionModeAnimation != null) {
                actionModeAnimation.cancel();
            }
            actionModeAnimation = new AnimatorSet();
            actionModeAnimation.playTogether(animators);
            if (backgroundUpdateListener != null) {
                ValueAnimator alphaUpdate = ValueAnimator.ofFloat(0, 1);
                alphaUpdate.addUpdateListener(anm -> {
                    if (backgroundUpdateListener != null) {
                        backgroundUpdateListener.run();
                    }
                });
                actionModeAnimation.playTogether(alphaUpdate);
            }
            actionModeAnimation.setDuration(200);
            actionModeAnimation.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationStart(Animator animation) {
                    actionMode.setVisibility(VISIBLE);
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                        actionModeAnimation = null;
                        if (titleTextView[0] != null) {
                            titleTextView[0].setVisibility(INVISIBLE);
                        }
                        if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                            subtitleTextView.setVisibility(INVISIBLE);
                        }
                        if (menu != null) {
                            menu.setVisibility(INVISIBLE);
                        }
                        if (actionModeHidingViews != null) {
                            for (int a = 0; a < actionModeHidingViews.length; a++) {
                                if (actionModeHidingViews[a] != null) {
                                    if (hideView == null || a >= hideView.length || hideView[a]) {
                                        actionModeHidingViews[a].setVisibility(INVISIBLE);
                                    }
                                }
                            }
                        }
                    }
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                        actionModeAnimation = null;
                    }
                }
            });
            actionModeAnimation.start();
            if (backButtonImageView != null) {
                Drawable drawable = backButtonImageView.getDrawable();
                if (drawable instanceof BackDrawable) {
                    ((BackDrawable) drawable).setRotation(1, true);
                }
                backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsActionModeBackgroundColor));
            }
        } else {
            actionMode.setAlpha(1.0f);
            if (hidingViews != null) {
                for (int a = 0; a < hidingViews.length; a++) {
                    if (hidingViews[a] != null) {
                        hidingViews[a].setAlpha(0.0f);
                    }
                }
            }
            if (showingView != null) {
                showingView.setAlpha(1.0f);
            }
            if (translationView != null) {
                translationView.setTranslationY(translation);
                actionModeTranslationView = translationView;
            }
            actionModeExtraView = extraView;
            if (actionModeExtraView != null) {
                actionModeExtraView.setTranslationY(0);
            }
            actionModeShowingView = showingView;
            actionModeHidingViews = hidingViews;
            final int color = actionModeColor == 0 ? actionBarColor : actionModeColor;
            if (color == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else if (ColorUtils.calculateLuminance(color) < 0.7f) {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
            } else {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
            }
            actionMode.setVisibility(VISIBLE);
            if (titleTextView[0] != null) {
                titleTextView[0].setVisibility(INVISIBLE);
            }
            if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                subtitleTextView.setVisibility(INVISIBLE);
            }
            if (menu != null) {
                menu.setVisibility(INVISIBLE);
            }
            if (actionModeHidingViews != null) {
                for (int a = 0; a < actionModeHidingViews.length; a++) {
                    if (actionModeHidingViews[a] != null) {
                        if (hideView == null || a >= hideView.length || hideView[a]) {
                            actionModeHidingViews[a].setVisibility(INVISIBLE);
                        }
                    }
                }
            }
            if (backButtonImageView != null) {
                Drawable drawable = backButtonImageView.getDrawable();
                if (drawable instanceof BackDrawable) {
                    ((BackDrawable) drawable).setRotation(1, false);
                }
                backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsActionModeBackgroundColor));
            }
        }
    }

    public void hideActionMode() {
        if (actionMode == null || !actionModeVisible) {
            return;
        }
        actionMode.hideAllPopupMenus();
        actionModeVisible = false;
        checkMenuItemsWidth();
        ArrayList<Animator> animators = new ArrayList<>();
        animators.add(ObjectAnimator.ofFloat(actionMode, View.ALPHA, 0.0f));
        if (actionModeHidingViews != null) {
            for (int a = 0; a < actionModeHidingViews.length; a++) {
                if (actionModeHidingViews[a] != null) {
                    actionModeHidingViews[a].setVisibility(VISIBLE);
                    animators.add(ObjectAnimator.ofFloat(actionModeHidingViews[a], View.ALPHA, 1.0f));
                }
            }
        }
        if (actionModeTranslationView != null) {
            animators.add(ObjectAnimator.ofFloat(actionModeTranslationView, View.TRANSLATION_Y, 0.0f));
            actionModeTranslationView = null;
        }
        if (actionModeShowingView != null) {
            animators.add(ObjectAnimator.ofFloat(actionModeShowingView, View.ALPHA, 0.0f));
        }
        if (actionModeExtraView != null) {
            animators.add(ObjectAnimator.ofFloat(actionModeExtraView, View.TRANSLATION_Y, actionModeExtraView.getMeasuredHeight()));
        }
        if (!isSearchFieldVisible) {
            if (titleTextView[0] != null) {
                animators.add(ObjectAnimator.ofFloat(titleTextView[0], View.ALPHA, 1));
            }
            if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                animators.add(ObjectAnimator.ofFloat(subtitleTextView, View.ALPHA, 1));
            }
        }
        if (menu != null) {
            animators.add(ObjectAnimator.ofFloat(menu, View.ALPHA, 1));
        }
        if (actionBarColor == 0 || glassMode) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
        } else if (ColorUtils.calculateLuminance(actionBarColor) < 0.7f) {
            AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
        } else {
            AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
        }
        if (actionModeAnimation != null) {
            actionModeAnimation.cancel();
        }
        actionModeAnimation = new AnimatorSet();
        actionModeAnimation.playTogether(animators);
        if (backgroundUpdateListener != null) {
            ValueAnimator alphaUpdate = ValueAnimator.ofFloat(0, 1);
            alphaUpdate.addUpdateListener(anm -> {
                if (backgroundUpdateListener != null) {
                    backgroundUpdateListener.run();
                }
            });
            actionModeAnimation.playTogether(alphaUpdate);
        }
        actionModeAnimation.setDuration(200);
        actionModeAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                    actionModeAnimation = null;
                    actionMode.setVisibility(INVISIBLE);
                    if (actionModeExtraView != null) {
                        actionModeExtraView.setVisibility(INVISIBLE);
                    }
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                    actionModeAnimation = null;
                }
            }
        });
        actionModeAnimation.start();
        if (!isSearchFieldVisible) {
            if (titleTextView[0] != null) {
                titleTextView[0].setVisibility(VISIBLE);
            }
            if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                subtitleTextView.setVisibility(VISIBLE);
            }
        }
        if (menu != null) {
            menu.setVisibility(VISIBLE);
        }
        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof BackDrawable) {
                ((BackDrawable) drawable).setRotation(0, true);
            }
            backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsBackgroundColor));
        }
    }

    public void showActionModeTop() {
        if (occupyStatusBar && actionModeTop == null) {
            actionModeTop = new View(getContext());
            ThemeBind.backgroundColor(actionModeTop, Theme.key_actionBarActionModeDefaultTop, resourcesProvider);
            addView(actionModeTop);
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionModeTop.getLayoutParams();
            layoutParams.height = getStatusBarInset();
            layoutParams.width = LayoutHelper.MATCH_PARENT;
            layoutParams.gravity = Gravity.TOP | Gravity.LEFT;
            actionModeTop.setLayoutParams(layoutParams);
        }
    }

    public void setActionModeTopColor(int color) {
        if (actionModeTop != null) {
            ThemeBind.clear(actionModeTop);
            actionModeTop.setBackgroundColor(color);
        }
    }

    public void setSearchTextColor(int color, boolean placeholder) {
        if (menu != null) {
            menu.setSearchTextColor(color, placeholder);
        }
    }

    public void setSearchCursorColor(int color) {
        if (menu != null) {
            menu.setSearchCursorColor(color);
        }
    }

    public void setActionModeColor(int color) {
        if (actionMode != null) {
            ThemeBind.clear(actionMode);
            actionMode.setBackgroundColor(color);
        }
    }

    public void setActionModeOverrideColor(int color) {
        actionModeColor = color;
    }

    private boolean transparentHeaderSurface;

    public void setTransparentHeaderSurface(boolean enabled) {
        enabled &= !app.exteraless.features.BuiltInFeatures.originalTelegramHeaders();
        transparentHeaderSurface = enabled;
        if (enabled) {
            setBackground(null);
            setDrawBlurBackdrop(false);
        }
    }

    @Override
    public void setBackgroundColor(int color) {
        actionBarColor = color;
        if (!blurredBackground && !transparentHeaderSurface) {
            super.setBackgroundColor(actionBarColor);
        }
        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof MenuDrawable) {
                ((MenuDrawable) drawable).setBackColor(color);
            }
        }
    }

    public int getBackgroundColor() {
        return actionBarColor;
    }

    /** ThemeBind: the color an action mode view keeps (it is not a real background while the bar is blurred) */
    int getActionModeColorFor(View view) {
        return actionMode != null && actionMode == view ? actionModeColor : 0;
    }

    boolean isActionModeView(View view) {
        return actionMode != null && actionMode == view;
    }

    public boolean isActionModeShowed() {
        return actionMode != null && actionModeVisible;
    }

    public boolean isActionModeShowed(String tag) {
        return actionMode != null && actionModeVisible && ((actionModeTag == null && tag == null) || (actionModeTag != null && actionModeTag.equals(tag)));
    }

    Runnable backgroundUpdateListener;
    AnimatorSet searchVisibleAnimator;

    public void listenToBackgroundUpdate(Runnable invalidate) {
        backgroundUpdateListener = invalidate;
    }

    protected boolean onSearchChangedIgnoreTitles() {
        return false;
    }

    public boolean useSearchMotion() {
        return !separateGlassButtons || app.exteraless.appearance.MaterialMotion.enabled();
    }

    public void setCommentSearchTransition(boolean value) {
        commentSearchTransition = value;
    }

    public boolean useCommentSearchTransition() {
        return commentSearchTransition && separateGlassButtons;
    }

    // One transition clock: never put the fading title and the growing search
    // hint on top of each other. Both factors remain continuous on reversal.
    public static float commentTitleAlpha(float factor) {
        return Math.max(0f, Math.min(1f, 1f - 2f * factor));
    }

    public float getCommentSearchContentAlpha() {
        return Math.max(0f, Math.min(1f, 2f * searchFactor - 1f));
    }

    public float getCommentSearchClipRight() {
        final int edge = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
        final int end = getWidth() - edge;
        return titleEndInset < 0 ? end : end - titleEndInset * (1f - searchFactor);
    }

    boolean isCommentSearchClipping() {
        return useCommentSearchTransition() && searchFactor < 1f && isSearchActive();
    }

    void configureSearchAnimation(AnimatorSet animation) {
        if (separateGlassButtons) {
            animation.setInterpolator(app.exteraless.appearance.MaterialMotion.easing(useCommentSearchTransition() ? CubicBezierInterpolator.EASE_BOTH : CubicBezierInterpolator.EASE_OUT_QUINT));
            animation.setDuration(useSearchMotion() ? app.exteraless.appearance.MaterialMotion.duration(app.exteraless.appearance.MaterialMotion.EMPHASIS) : 0);
        } else {
            animation.setDuration(150);
        }
    }

    public void onSearchFieldVisibilityChanged(boolean visible) {
        isSearchFieldVisible = visible;
        checkMenuItemsWidth();
        if (searchVisibleAnimator != null) {
            searchVisibleAnimator.removeAllListeners();
            searchVisibleAnimator.cancel();
        }
        searchVisibleAnimator = new AnimatorSet();
        final ArrayList<View> viewsToHide = new ArrayList<>();

        final boolean ignoreTitles = onSearchChangedIgnoreTitles();
        if (!ignoreTitles) {
            if (titleTextView[0] != null) {
                viewsToHide.add(titleTextView[0]);
            }

            if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                viewsToHide.add(subtitleTextView);
                if (!visible) subtitleTextView.setVisibility(VISIBLE);
            }
        }

        ValueAnimator alphaUpdate = ValueAnimator.ofFloat(searchFieldVisibleAlpha, visible ? 1f : 0f);
        alphaUpdate.addUpdateListener(anm -> {
            searchFieldVisibleAlpha = (float) anm.getAnimatedValue();

            if (glassDrawable != null && glassDrawableLeftRadius != dp(23)) {
                final float r1 = dp(23);
                final float r2 = lerp(glassDrawableLeftRadius, dp(23), searchFieldVisibleAlpha);
                glassDrawable.setRadius(r2, r1, r1, r2);
                invalidate();
            }

            if (glassMode && menu != null) {
                if (separateGlassButtons) {
                    // The edge-aligned menu is positioned from its actual action bounds
                    // during layout, including while its old search field fades out.
                    // Do not restore the approximate offset on the final animator frame.
                    if (!alignChatMenuToEdge || visible) {
                        menu.setTranslationX(dp(3) - app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin());
                    }
                } else {
                    menu.setTranslationX(-lerp((float) dp(10), dp(5), searchFieldVisibleAlpha));
                }
            }
            if (backgroundUpdateListener != null) {
                backgroundUpdateListener.run();
            }
        });
        searchVisibleAnimator.playTogether(alphaUpdate);

        for (int i = 0; i < viewsToHide.size(); i++) {
            View view = viewsToHide.get(i);
            if (!visible) {
                view.setVisibility(View.VISIBLE);
            }
            searchVisibleAnimator.playTogether(ObjectAnimator.ofFloat(view, View.ALPHA, visible ? 0f : 1f));
            searchVisibleAnimator.playTogether(ObjectAnimator.ofFloat(view, View.SCALE_Y, visible ? 0.95f : 1f));
            searchVisibleAnimator.playTogether(ObjectAnimator.ofFloat(view, View.SCALE_X, visible ? 0.95f : 1f));
        }
        if (avatarSearchImageView != null) {
            avatarSearchImageView.setVisibility(View.VISIBLE);
            searchVisibleAnimator.playTogether(ObjectAnimator.ofFloat(avatarSearchImageView, View.ALPHA, visible ? 1f : 0f));
        }
        centerScale = true;
        requestLayout();
        searchVisibleAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                for (int i = 0; i < viewsToHide.size(); i++) {
                    View view = viewsToHide.get(i);
                    if (visible) {
                        view.setVisibility(View.INVISIBLE);
                        view.setAlpha(0);
                    } else {
                        view.setAlpha(1f);
                    }
                }

                if (visible && !ignoreTitles) {
                    if (titleTextView[0] != null) {
                        titleTextView[0].setVisibility(View.GONE);
                    }
                    if (titleTextView[1] != null) {
                        titleTextView[1].setVisibility(View.GONE);
                    }
                }

                if (avatarSearchImageView != null) {
                    if (!visible) {
                        avatarSearchImageView.setVisibility(View.GONE);
                    }
                }
            }
        });

        configureSearchAnimation(searchVisibleAnimator);
        searchVisibleAnimator.start();

        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof MenuDrawable) {
                MenuDrawable menuDrawable = (MenuDrawable) drawable;
                menuDrawable.setRotateToBack(true);
                menuDrawable.setRotation(visible ? 1 : 0, true);
            }
        }
    }

    public void setInterceptTouches(boolean value) {
        interceptTouches = value;
    }

    public void setInterceptTouchEventListener(View.OnTouchListener listener) {
        interceptTouchEventListener = listener;
    }

    public void setExtraHeight(int value) {
        extraHeight = value;
        if (actionMode != null) {
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionMode.getLayoutParams();
            layoutParams.bottomMargin = extraHeight;
            actionMode.setLayoutParams(layoutParams);
        }
    }

    public int getExtraHeight() {
        return extraHeight;
    }

    public int getMeasuredHeightNoExtra() {
        return getMeasuredHeight() - extraHeight;
    }

    public void closeSearchField() {
        closeSearchField(true);
    }

    public void closeSearchField(boolean closeKeyboard) {
        if (!isSearchFieldVisible || menu == null) {
            return;
        }
        menu.closeSearchField(closeKeyboard);
    }

    public void openSearchField(String text, boolean animated) {
        if (menu == null || text == null) {
            return;
        }
        menu.openSearchField(!isSearchFieldVisible, !isSearchFieldVisible, text, animated);
    }

    public void openSearchField(boolean animated) {
        if (menu == null) {
            return;
        }
        menu.openSearchField(!isSearchFieldVisible, false, "", animated);
    }

    public void setSearchFilter(FiltersView.MediaFilterData filter) {
        if (menu != null) {
            menu.setFilter(filter);
        }
    }

    public void clearSearchFilters() {
        if (menu != null) {
            menu.clearSearchFilters();
        }
    }

    public void setSearchFieldText(String text) {
        menu.setSearchFieldText(text);
    }

    public void onSearchPressed() {
        menu.onSearchPressed();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (backButtonImageView != null) {
            backButtonImageView.setEnabled(enabled);
        }
        if (menu != null) {
            menu.setEnabled(enabled);
        }
        if (actionMode != null) {
            actionMode.setEnabled(enabled);
        }
    }

    @Override
    public void requestLayout() {
        if (ignoreLayoutRequest) {
            return;
        }
        super.requestLayout();
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
    }

    private int additionalTextLeft;

    public void setAdditionalTextLeft(int x) {
        if (additionalTextLeft == x) return;
        additionalTextLeft = x;
        requestLayout();
    }

    private int centerTitleLeft() {
        final boolean back = backButtonImageView != null && backButtonImageView.getVisibility() != GONE;
        if (glassMode) {
            return dp(back ? 76 : 24) + additionalTextLeft;
        }
        return dp(back ? (AndroidUtilities.isTablet() ? 80 : 72) : (AndroidUtilities.isTablet() ? 26 : 18)) + additionalTextLeft;
    }

    private int centerTitleRightBound(int width) {
        if (menu == null || menu.getVisibility() == GONE) {
            return width - dp(16);
        }
        return width - menu.getVisibleItemsMeasuredWidthForCenterTitle();
    }

    private boolean usesDialogsTitlePill() {
        return supportsHolidayImage && "materialless".equalsIgnoreCase(String.valueOf(lastTitle));
    }

    private int measuredMenuPillLeft(int width) {
        final int edge = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
        final int gap = app.exteraless.appearance.ChatHeaderUiHelper.getRightGap();
        int left = width - edge + gap;
        if (menu == null || menu.getVisibility() != VISIBLE) return left;
        int x = Math.round(width + menu.getTranslationX()) - menu.getMeasuredWidth() + menu.getPaddingLeft();
        final int count = menu.getChildCount();
        final boolean rtl = menu.getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < count; i++) {
            View child = menu.getChildAt(rtl ? count - 1 - i : i);
            if (child.getVisibility() == GONE) continue;
            MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
            int w = child.getMeasuredWidth();
            x += lp.leftMargin;
            if (child instanceof ActionBarMenuItem item && child.getVisibility() == VISIBLE && w > 0
                    && (child.getAlpha() > 0 || ActionBarPopupWindow.isReplacedAnchor(item))) {
                // The shrinking search circle also releases its final gap. Keep the
                // edge continuous at zero width instead of jumping by a full gap.
                final int releasedGap = menu.isCollapsingTitleItem(child)
                        ? Math.round((gap - dp(3)) * (1f - child.getAlpha())) : 0;
                left = Math.min(left, x + Math.round(child.getTranslationX()) + w / 2 - menuPillRadius(w) + releasedGap);
            }
            x += w + lp.rightMargin;
        }
        return left;
    }

    private boolean useAdaptiveCenterTitle() {
        return isCentered() && menu != null && menu.getVisibleItemsCount() > 2;
    }

    private int centeredTitleAvailableWidth(int width) {
        if (separateGlassButtons && usesDialogsTitlePill() && !isSearchActive()) {
            return Math.max(0, dialogsTitleRight(width) - dialogsTitleLeft() - dp(20));
        }
        final int titleLeft = centerTitleLeft();
        final int rightBound = Math.max(titleLeft, centerTitleRightBound(width));
        if (useAdaptiveCenterTitle()) {
            return Math.max(0, rightBound - titleLeft);
        }
        final int half = width / 2;
        return Math.min(Math.max(0, width - dp(120)), Math.max(0, Math.min(half - titleLeft, rightBound - half)) * 2);
    }

    private int centeredTitleX(int width) {
        if (separateGlassButtons && usesDialogsTitlePill() && !isSearchActive()) {
            final int left = dialogsTitleLeft();
            return (left + Math.max(left, dialogsTitleRight(width))) / 2;
        }
        if (!useAdaptiveCenterTitle()) {
            return width / 2;
        }
        final int titleLeft = centerTitleLeft();
        return titleLeft + (Math.max(titleLeft, centerTitleRightBound(width)) - titleLeft) / 2;
    }

    private int dialogsTitleLeft() {
        return Math.round(getTitlePlateVisibleLeft())
                + (backButtonImageView != null && backButtonImageView.getVisibility() == VISIBLE ? 0 : additionalTextLeft);
    }

    private int dialogsTitleRight(int width) {
        // The collapsed search action occupies a normal circular menu slot.
        return measuredMenuPillLeft(width) - app.exteraless.appearance.ChatHeaderUiHelper.getRightGap();
    }


    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        int actionBarHeight = getCurrentActionBarHeight();
        int actionBarHeightSpec = MeasureSpec.makeMeasureSpec(actionBarHeight, MeasureSpec.EXACTLY);

        ignoreLayoutRequest = true;
        if (actionModeTop != null) {
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionModeTop.getLayoutParams();
            layoutParams.height = getStatusBarInset();
        }
        if (actionMode != null) {
            actionMode.setPadding(0, occupyStatusBar ? getStatusBarInset() : 0, 0, 0);
        }
        ignoreLayoutRequest = false;

        setMeasuredDimension(width, actionBarHeight + (occupyStatusBar ? getStatusBarInset() : 0) + extraHeight);

        int textLeft;
        if (backButtonImageView != null && backButtonImageView.getVisibility() != GONE) {
            backButtonImageView.measure(MeasureSpec.makeMeasureSpec(dp(54), MeasureSpec.EXACTLY), actionBarHeightSpec);
            textLeft = dp(AndroidUtilities.isTablet() ? 80 : 72);
        } else {
            textLeft = dp(AndroidUtilities.isTablet() ? 26 : 18);
        }
        textLeft += additionalTextLeft;

        if (menu != null && menu.getVisibility() != GONE) {
            int menuWidth;
            boolean searchFieldIsVisible = menu.searchFieldVisible();
            if (searchFieldIsVisible && !this.isSearchFieldVisible) {
                menuWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST);
                menu.measure(menuWidth, actionBarHeightSpec);
                int itemsWidth = menu.getItemsMeasuredWidth(true);
                menuWidth = MeasureSpec.makeMeasureSpec(width - dp(menuOccupyBack ? 0 : AndroidUtilities.isTablet() ? 74 : 66) + menu.getItemsMeasuredWidth(true), MeasureSpec.EXACTLY);
                if (!isMenuOffsetSuppressed) {
                    menu.translateXItems(-itemsWidth);
                }
            } else if (isSearchFieldVisible) {
                menuWidth = MeasureSpec.makeMeasureSpec(width - dp(menuOccupyBack ? 0 : AndroidUtilities.isTablet() ? 74 : 66), MeasureSpec.EXACTLY);
                if (!isMenuOffsetSuppressed) {
                    menu.translateXItems(0);
                }
            } else {
                menuWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST);
                if (!isMenuOffsetSuppressed) {
                    menu.translateXItems(0);
                }
            }
            menu.measure(menuWidth, actionBarHeightSpec);

        }

        for (int i = 0; i < 2; i++) {
            if (titleTextView[0] != null && titleTextView[0].getVisibility() != GONE || subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                int menuWidth = menu != null ? menu.getMeasuredWidth() : 0;
                int availableWidth;
                if (centerTitleAndGlass && separateGlassButtons) {
                    availableWidth = centeredGlassTitleRight(width) - centeredGlassTitleLeft() - dp(20) - titleRightMargin;
                } else if (centerTitleAndGlass) {
                    int sideInset = Math.max(textLeft, menuWidth + dp(16) + titleRightMargin);
                    availableWidth = width - sideInset * 2;
                } else if (isCentered()) {
                    availableWidth = centeredTitleAvailableWidth(width);
                } else {
                    availableWidth = width - menuWidth - dp(16) - textLeft - titleRightMargin;
                }
                availableWidth = Math.max(availableWidth, 0);

                if (((fromBottom && i == 0) || (!fromBottom && i == 1)) && overlayTitleAnimation && titleAnimationRunning) {
                    titleTextView[i].setTextSize(titleSizeForWidth(titleTextView[i], centerTitleAndGlass && separateGlassButtons ? 21 : glassMode ? 17 : !AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 18 : 20, availableWidth));
                } else {
                    if (titleTextView[0] != null && titleTextView[0].getVisibility() != GONE && subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                        if (titleTextView[i] != null) {
                            titleTextView[i].setTextSize(titleSizeForWidth(titleTextView[i], glassMode ? 17 : AndroidUtilities.isTablet() ? 20 : 18, availableWidth));
                        }
                        subtitleTextView.setTextSize(AndroidUtilities.isTablet() ? 16 : 14);
                        if (additionalSubtitleTextView != null) {
                            additionalSubtitleTextView.setTextSize(AndroidUtilities.isTablet() ? 16 : 14);
                        }
                    } else {
                        if (titleTextView[i] != null && titleTextView[i].getVisibility() != GONE) {
                            titleTextView[i].setTextSize(titleSizeForWidth(titleTextView[i], centerTitleAndGlass && separateGlassButtons ? 21 : glassMode ? 17 : !AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 18 : 20, availableWidth));
                        }
                        if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                            subtitleTextView.setTextSize(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 14 : 16);
                        }
                        if (additionalSubtitleTextView != null) {
                            additionalSubtitleTextView.setTextSize(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 14 : 16);
                        }
                    }
                }

                if (titleTextView[i] != null && titleTextView[i].getVisibility() != GONE) {
                    titleTextView[i].measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(24) + titleTextView[i].getPaddingTop() + titleTextView[i].getPaddingBottom(), MeasureSpec.AT_MOST));
                    if (centerScale) {
                        CharSequence text = titleTextView[i].getText();
                        titleTextView[i].setPivotX(titleTextView[i].getTextPaint().measureText(text, 0, text.length()) / 2f);
                        titleTextView[i].setPivotY((dp(24) >> 1));
                    } else {
                        titleTextView[i].setPivotX(0);
                        titleTextView[i].setPivotY(0);
                    }
                }
                if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                    subtitleTextView.measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
                }
                if (additionalSubTitleOverlayContainer != null) {
                    additionalSubTitleOverlayContainer.measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
                }
                if (additionalSubtitleTextView != null && additionalSubtitleTextView.getVisibility() != GONE) {
                    additionalSubtitleTextView.measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
                }
            }
        }

        if (avatarSearchImageView != null) {
            avatarSearchImageView.measure(
                    MeasureSpec.makeMeasureSpec(dp(42), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(42), MeasureSpec.EXACTLY)
            );
        }

        int childCount = getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE || child == titleTextView[0] || child == titleTextView[1] || child == additionalSubTitleOverlayContainer || child == subtitleTextView || child == menu || child == backButtonImageView || child == additionalSubtitleTextView || child == avatarSearchImageView) {
                continue;
            }
            measureChildWithMargins(child, widthMeasureSpec, 0, MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY), 0);
        }
    }

    public void setMenuOffsetSuppressed(boolean menuOffsetSuppressed) {
        isMenuOffsetSuppressed = menuOffsetSuppressed;
    }

    /** Right edge of the actual action pills, before their common transition offset. */
    private int getUnshiftedMenuPillRight() {
        int pillRight = Integer.MIN_VALUE;
        for (int i = 0; i < menu.getChildCount(); i++) {
            if (menu.getChildAt(i) instanceof ActionBarMenuItem item
                    && item.getVisibility() == VISIBLE && item.getWidth() > 0) {
                pillRight = Math.max(pillRight, Math.round(item.getLeft() + item.getWidth() / 2f) + menuPillRadius(item.getWidth()));
            }
        }
        return pillRight;
    }

    /** The same right boundary in both closing layouts (full search width and wrap content). */
    private int getMenuPillEdgeOffset(int menuLeft, int pillRight) {
        return getMeasuredWidth() - app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin() - menuLeft - pillRight;
    }

    int prevWidth;

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int additionalTop = occupyStatusBar ? getStatusBarInset() : 0;
        if (prevWidth != getMeasuredWidth()) {
            prevWidth = getMeasuredWidth();
            checkAvatarContainerWidth(animatorAvatarContainerWidth.isAnimating());
        }

        int textLeft;
        if (backButtonImageView != null && backButtonImageView.getVisibility() != GONE) {
            backButtonImageView.layout(0, additionalTop, backButtonImageView.getMeasuredWidth(), additionalTop + backButtonImageView.getMeasuredHeight());
            textLeft = glassMode ? dp(76) : dp(AndroidUtilities.isTablet() ? 80 : 72);
        } else {
            textLeft = glassMode ? dp(24) : dp(AndroidUtilities.isTablet() ? 26 : 18);
        }
        textLeft += additionalTextLeft;
        final int titleCenterX = centeredTitleX(getMeasuredWidth());

        if (menu != null && menu.getVisibility() != GONE) {
            int menuLeft = menu.searchFieldVisible() ? dp(menuOccupyBack ? 0 : AndroidUtilities.isTablet() ? 74 : 66) : (getMeasuredWidth()) - menu.getMeasuredWidth();
            menu.layout(menuLeft, additionalTop, menuLeft + menu.getMeasuredWidth(), additionalTop + menu.getMeasuredHeight());
            if (alignChatMenuToEdge && separateGlassButtons && !isSearchFieldVisible) {
                final int pillRight = getUnshiftedMenuPillRight();
                if (pillRight != Integer.MIN_VALUE) {
                    final int edgeOffset = getMenuPillEdgeOffset(menuLeft, pillRight);
                    if (menu.searchFieldVisible() && !isMenuOffsetSuppressed) {
                        // Closing: the invisible-to-be search field is still taking space.
                        // Leave that field at its search position and anchor only the native
                        // action children. Once it is gone, wrapping the menu changes neither
                        // their on-screen location nor their shared pill.
                        final int searchOffset = dp(3) - app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
                        menu.setTranslationX(searchOffset);
                        menu.translateXItems(edgeOffset - searchOffset);
                    } else if (!menu.searchFieldVisible()) {
                        menu.setTranslationX(edgeOffset);
                    }
                }
            }
        }

        for (int i = 0; i < 2; i++) {
            if (titleTextView[i] != null && titleTextView[i].getVisibility() != GONE) {
                int textTop;
                if (((fromBottom && i == 0) || (!fromBottom && i == 1)) && overlayTitleAnimation && titleAnimationRunning) {
                    textTop = (getCurrentActionBarHeight() - titleTextView[i].getTextHeight()) / 2;
                } else {
                    if ((subtitleTextView != null && subtitleTextView.getVisibility() != GONE)) {
                        textTop = (getCurrentActionBarHeight() / 2 - titleTextView[i].getTextHeight()) / 2 + dp(2) + dp(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 2 : 3);
                    } else {
                        textTop = (getCurrentActionBarHeight() - titleTextView[i].getTextHeight()) / 2;
                    }
                }

                if (isCentered() && !centerTitleAndGlass) {
                    titleTextView[i].layout(titleCenterX - titleTextView[i].getMeasuredWidth() / 2, additionalTop + textTop - titleTextView[i].getPaddingTop(), titleCenterX + titleTextView[i].getMeasuredWidth() / 2, additionalTop + textTop + titleTextView[i].getTextHeight() - titleTextView[i].getPaddingTop() + titleTextView[i].getPaddingBottom());
                } else {
                    int titleLeft = centerTitleAndGlass ? centeredGlassTitleX(getMeasuredWidth()) - titleTextView[i].getMeasuredWidth() / 2 : textLeft;
                    titleTextView[i].layout(titleLeft, additionalTop + textTop - titleTextView[i].getPaddingTop(), titleLeft + titleTextView[i].getMeasuredWidth(), additionalTop + textTop + titleTextView[i].getTextHeight() - titleTextView[i].getPaddingTop() + titleTextView[i].getPaddingBottom());
                }

            }
        }
        if (additionalSubTitleOverlayContainer != null) {
            int textTop = getCurrentActionBarHeight() / 2 + (getCurrentActionBarHeight() / 2 - additionalSubTitleOverlayContainer.getMeasuredHeight()) / 2 - dp(2);
            if (isCentered()) {
                additionalSubTitleOverlayContainer.layout(titleCenterX - additionalSubTitleOverlayContainer.getMeasuredWidth() / 2, additionalTop + textTop, titleCenterX + additionalSubTitleOverlayContainer.getMeasuredWidth() / 2, additionalTop + textTop + additionalSubTitleOverlayContainer.getMeasuredHeight());
            } else {
                additionalSubTitleOverlayContainer.layout(textLeft, additionalTop + textTop, textLeft + additionalSubTitleOverlayContainer.getMeasuredWidth(), additionalTop + textTop + additionalSubTitleOverlayContainer.getMeasuredHeight());
            }
        }
        if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
            int textTop = getCurrentActionBarHeight() / 2 + (getCurrentActionBarHeight() / 2 - subtitleTextView.getTextHeight()) / 2 - dp(2);

            if (isCentered() && !centerTitleAndGlass) {
                subtitleTextView.layout(titleCenterX - subtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop, titleCenterX + subtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop + subtitleTextView.getTextHeight());
            } else {
                int titleLeft = centerTitleAndGlass ? centeredGlassTitleX(getMeasuredWidth()) - subtitleTextView.getMeasuredWidth() / 2 : textLeft;
                subtitleTextView.layout(titleLeft, additionalTop + textTop, titleLeft + subtitleTextView.getMeasuredWidth(), additionalTop + textTop + subtitleTextView.getTextHeight());
            }

        }

        if (additionalSubtitleTextView != null && additionalSubtitleTextView.getVisibility() != GONE) {
            int textTop = getCurrentActionBarHeight() / 2 + (getCurrentActionBarHeight() / 2 - additionalSubtitleTextView.getTextHeight()) / 2 - dp(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 1 : 1);

            if (isCentered()) {
                additionalSubtitleTextView.layout(titleCenterX - additionalSubtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop, titleCenterX + additionalSubtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop + additionalSubtitleTextView.getTextHeight());
            } else {
                additionalSubtitleTextView.layout(textLeft, additionalTop + textTop, textLeft + additionalSubtitleTextView.getMeasuredWidth(), additionalTop + textTop + additionalSubtitleTextView.getTextHeight());
            }

        }

        if (avatarSearchImageView != null) {
            avatarSearchImageView.layout(
                    dp(56 + 8),
                    additionalTop + (getCurrentActionBarHeight() - avatarSearchImageView.getMeasuredHeight()) / 2,
                    dp(56 + 8) + avatarSearchImageView.getMeasuredWidth(),
                    additionalTop + (getCurrentActionBarHeight() + avatarSearchImageView.getMeasuredHeight()) / 2
            );
        }

        int childCount = getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE || child == titleTextView[0] || child == titleTextView[1] || child == additionalSubTitleOverlayContainer || child == subtitleTextView || child == menu || child == backButtonImageView || child == additionalSubtitleTextView || child == avatarSearchImageView) {
                continue;
            }

            LayoutParams lp = (LayoutParams) child.getLayoutParams();

            int width = child.getMeasuredWidth();
            int height = child.getMeasuredHeight();
            int childLeft;
            int childTop;

            int gravity = lp.gravity;
            if (gravity == -1) {
                gravity = Gravity.TOP | Gravity.LEFT;
            }

            final int absoluteGravity = gravity & Gravity.HORIZONTAL_GRAVITY_MASK;
            final int verticalGravity = gravity & Gravity.VERTICAL_GRAVITY_MASK;

            switch (absoluteGravity & Gravity.HORIZONTAL_GRAVITY_MASK) {
                case Gravity.CENTER_HORIZONTAL:
                    childLeft = (getMeasuredWidth() - width) / 2 + lp.leftMargin - lp.rightMargin;
                    break;
                case Gravity.RIGHT:
                    childLeft = getMeasuredWidth() - width - lp.rightMargin;
                    break;
                case Gravity.LEFT:
                default:
                    childLeft = lp.leftMargin;
            }

            switch (verticalGravity) {
                case Gravity.CENTER_VERTICAL:
                    childTop = (bottom - top - height) / 2 + lp.topMargin - lp.bottomMargin;
                    break;
                case Gravity.BOTTOM:
                    childTop = (bottom - top) - height - lp.bottomMargin;
                    break;
                default:
                    childTop = lp.topMargin;
            }
            child.layout(childLeft, childTop, childLeft + width, childTop + height);
        }
    }

    public void onMenuButtonPressed() {
        if (isActionModeShowed()) {
            return;
        }
        if (menu != null) {
            menu.onMenuButtonPressed();
        }
    }

    public void onResume() {
        resumed = true;
        updateAttachState();
    }

    protected void onPause() {
        resumed = false;
        updateAttachState();
        if (menu != null) {
            menu.hideAllPopupMenus();
        }
    }

    public void setAllowOverlayTitle(boolean value) {
        allowOverlayTitle = value;
    }

    public void setTitleActionRunnable(Runnable action) {
        lastRunnable = titleActionRunnable = action;
    }

    boolean overlayTitleAnimationInProgress;

    public void setTitleOverlayText(String title, int titleId, Runnable action) {
        if (!allowOverlayTitle || parentFragment.parentLayout == null) {
            return;
        }
        overlayTitleToSet[0] = title;
        overlayTitleToSet[1] = titleId;
        overlayTitleToSet[2] = action;
        if (overlayTitleAnimationInProgress) {
            return;
        }
        if (lastOverlayTitle == null && title == null || (lastOverlayTitle != null && lastOverlayTitle.equals(title))) {
            return;
        }
        lastOverlayTitle = title;

        if (additionalSubTitleOverlayContainer != null) {
            final CharSequence textToSet;
            if (titleId == R.string.ConnectingToProxyWithDots) {
                textToSet = AndroidUtilities.replaceArrows(getString(R.string.TitleSetupProxy), true, dp(8f / 3f), dp(2));
            } else {
                textToSet = null;
            }
            additionalSubTitleOverlayContainer.setText(textToSet, true);
        }


        CharSequence textToSet = title != null ? LocaleController.getString(title, titleId) : lastTitle;
        Drawable rightDrawableToSet = title != null ? null : getVisibleTitleRightDrawable(lastRightDrawable);
        boolean ellipsize = false;
        if (title != null) {
            int index = TextUtils.indexOf(textToSet, "...");
            if (index >= 0) {
                SpannableString spannableString = SpannableString.valueOf(textToSet);
                ellipsizeSpanAnimator.wrap(spannableString, index);
                textToSet = spannableString;
                ellipsize = true;
            }
        }
        titleOverlayShown = title != null;
        if ((textToSet != null && titleTextView[0] == null) || getMeasuredWidth() == 0 || (titleTextView[0] != null && titleTextView[0].getVisibility() != View.VISIBLE)) {
            createTitleTextView(0);
            if (supportsHolidayImage) {
                titleTextView[0].invalidate();
                invalidate();
            }
            titleTextView[0].setText(textToSet);
            titleTextView[0].setDrawablePadding(dp(4));
            titleTextView[0].setRightDrawable(rightDrawableToSet);
            titleTextView[0].setRightDrawableOnClick(rightDrawableOnClickListener);
            if (rightDrawableToSet instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) rightDrawableToSet).setParentView(titleTextView[0]);
            }
            if (ellipsize) {
                ellipsizeSpanAnimator.addView(titleTextView[0]);
            } else {
                ellipsizeSpanAnimator.removeView(titleTextView[0]);
            }
        } else if (titleTextView[0] != null) {
            titleTextView[0].animate().cancel();
            if (titleTextView[1] != null) {
                titleTextView[1].animate().cancel();
            }
            if (titleTextView[1] == null) {
                createTitleTextView(1);
            }
            titleTextView[1].setText(textToSet);
            titleTextView[1].setDrawablePadding(dp(4));
            titleTextView[1].setRightDrawable(rightDrawableToSet);
            titleTextView[1].setRightDrawableOnClick(rightDrawableOnClickListener);
            if (rightDrawableToSet instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) rightDrawableToSet).setParentView(titleTextView[1]);
            }
            if (ellipsize) {
                ellipsizeSpanAnimator.addView(titleTextView[1]);
            }
            overlayTitleAnimationInProgress = true;
            // the new title keeps the alpha the title had, e.g. hidden under the topics opened in the side panel
            final float titleAlpha = adaptiveBackgroundHideTitle ? 1.0f - onTopAnimated : titleTextView[0].getAlpha();
            SimpleTextView tmp = titleTextView[1];
            titleTextView[1] = titleTextView[0];
            titleTextView[0] = tmp;
            titleTextView[0].setAlpha(0);
            titleTextView[0].setTranslationY(-dp(20));
            titleTextView[0].animate()
                    .alpha(titleAlpha)
                    .translationY(0)
                    .setDuration(220).start();
            final SimpleTextView outgoing = titleTextView[1];
            ViewPropertyAnimator animator = outgoing.animate()
                    .alpha(0);
            if (subtitleTextView == null) {
                animator.translationY(dp(20));
            } else {
                animator.scaleY(0.7f).scaleX(0.7f);
            }
            requestLayout();
            centerScale = true;
            animator.setDuration(220).setListener(new AnimatorListenerAdapter() {
                private boolean completed;

                @Override
                public void onAnimationCancel(Animator animation) {
                    completeAnimation();
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    completeAnimation();
                }

                private void completeAnimation() {
                    if (completed || titleTextView[1] != outgoing) {
                        return;
                    }
                    completed = true;
                    if (titleTextView[1] != null && titleTextView[1].getParent() != null) {
                        ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                        viewGroup.removeView(titleTextView[1]);
                    }
                    ellipsizeSpanAnimator.removeView(titleTextView[1]);
                    titleTextView[1] = null;
                    overlayTitleAnimationInProgress = false;
                    setTitleOverlayText((String) overlayTitleToSet[0], (int) overlayTitleToSet[1], (Runnable) overlayTitleToSet[2]);
                }
            }).start();
        }
        titleActionRunnable = action != null ? action : lastRunnable;
    }

    public boolean isSearchFieldVisible() {
        return isSearchFieldVisible;
    }

    /** The status bar's height of the bar's own window (a sheet's) when it has insets of its own; -1: the app's. */
    private int statusBarInsetOverride = -1;

    public void setStatusBarInsetOverride(int inset) {
        if (statusBarInsetOverride != inset) {
            statusBarInsetOverride = inset;
            if (actionMode != null) {
                actionMode.setPadding(0, occupyStatusBar ? getStatusBarInset() : 0, 0, 0);
            }
            requestLayout();
        }
    }

    private int bottomPreviewStatusInset = -1;

    public void setBottomPreviewStatusInset(int inset) {
        if (bottomPreviewStatusInset == inset) return;
        bottomPreviewStatusInset = inset;
        if (actionMode != null) {
            actionMode.setPadding(0, occupyStatusBar ? getStatusBarInset() : 0, 0, 0);
        }
        requestLayout();
    }

    protected int getStatusBarInset() {
        if (bottomPreviewStatusInset >= 0) return bottomPreviewStatusInset;
        return statusBarInsetOverride >= 0 ? statusBarInsetOverride : AndroidUtilities.statusBarHeight;
    }

    public void setOccupyStatusBar(boolean value) {
        occupyStatusBar = value;
        if (actionMode != null) {
            actionMode.setPadding(0, occupyStatusBar ? getStatusBarInset() : 0, 0, 0);
        }
    }

    public boolean getOccupyStatusBar() {
        return occupyStatusBar;
    }

    public void setItemsBackgroundColor(int color, boolean isActionMode) {
        if (isActionMode) {
            itemsActionModeBackgroundColor = color;
            if (actionModeVisible) {
                if (backButtonImageView != null) {
                    backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsActionModeBackgroundColor));
                }
            }
            if (actionMode != null) {
                actionMode.updateItemsBackgroundColor();
            }
        } else {
            itemsBackgroundColor = color;
            if (backButtonImageView != null) {
                backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsBackgroundColor));
            }
            if (menu != null) {
                menu.updateItemsBackgroundColor();
            }
        }
    }

    public void setItemsColor(int color, boolean isActionMode) {
        if (separateGlassButtons && !nativeIosGlassLayout) {
            color = app.exteraless.appearance.ChatHeaderUiHelper.getHeaderButtonIconColor(resourcesProvider);
        }
        if (isActionMode) {
            itemsActionModeColor = color;
            if (actionMode != null) {
                actionMode.updateItemsColor();
            }
            if (backButtonImageView != null) {
                Drawable drawable = backButtonImageView.getDrawable();
                if (drawable instanceof BackDrawable) {
                    ((BackDrawable) drawable).setRotatedColor(color);
                } else if (drawable instanceof BitmapDrawable || drawable instanceof VectorDrawable) {
                    backButtonImageView.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                }
            }
        } else {
            itemsColor = color;
            if (backButtonImageView != null) {
                if (itemsColor != 0) {
                    Drawable drawable = backButtonImageView.getDrawable();
                    if (drawable instanceof BackDrawable) {
                        ((BackDrawable) drawable).setColor(color);
                    } else if (drawable instanceof MenuDrawable) {
                        ((MenuDrawable) drawable).setIconColor(color);
                    } else if (drawable instanceof BitmapDrawable || drawable instanceof VectorDrawable) {
                        backButtonImageView.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                    }
                }
            }
            if (menu != null) {
                menu.updateItemsColor();
            }
        }

        if (backButtonImageView != null && mAlwaysApplyColorFilterToBackButton) {
            backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        }
    }

    public void setCastShadows(boolean value) {
        if (castShadows != value && getParent() instanceof View) {
            ((View) getParent()).invalidate();
            invalidate();
        }
        castShadows = value;
    }

    public void setDrawGlassMiddlePill(boolean value) {
        if (drawGlassMiddlePill == value) return;
        drawGlassMiddlePill = value;
        invalidate();
    }

    public void setGlassShadowAlpha(float alpha) {
        if (glassDrawable != null) glassDrawable.setShadowAlpha(alpha);
        if (glassDrawableBack instanceof BlurredBackgroundDrawable) ((BlurredBackgroundDrawable) glassDrawableBack).setShadowAlpha(alpha);
        if (glassDrawableMenu instanceof BlurredBackgroundDrawable) ((BlurredBackgroundDrawable) glassDrawableMenu).setShadowAlpha(alpha);
        invalidate();
    }

    public void setShadowAlpha(int alpha) {
        if (this.shadowAlpha == alpha) return;
        if (getParent() instanceof View) {
            ((View) getParent()).invalidate();
            invalidate();
        }
        this.shadowAlpha = alpha;
    }

    public int getShadowAlpha() {
        return shadowAlpha;
    }

    public boolean getCastShadows() {
        return castShadows;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (chatAvatarContainer != null && glassMode) {
            if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                final int x = (int) ev.getX();
                final int y = (int) ev.getY();
                View child = findChildUnder(this, x, y, chatAvatarContainer);
                if (child == null) {
                    child = findChildUnder(this, x, y, null);
                }

                boolean contains = false;
                contains |= glassDrawable != null && glassDrawable.getBounds().contains(x, y);
                contains |= !drawGlassMiddlePill && child == chatAvatarContainer;
                contains |= separateGlassButtons && chatAvatarContainer.hasSeparatedCenteredHeader()
                        && glassDrawableMenu != null && glassDrawableMenu.getBounds().contains(x, y);
                if (child != null && child != chatAvatarContainer) {
                    contains |= glassDrawableBack != null && glassDrawableBack.getBounds().contains(x, y);
                    contains |= glassDrawableMenu != null && glassDrawableMenu.getBounds().contains(x, y);
                }
                // отдельные круглые кнопки: общей подложки меню нет (её границы не заданы), поэтому нажатия
                // на лупу и соседние кнопки в комментариях/темах раньше отбрасывались — проверяем сами круги
                if (!contains && separateGlassButtons) {
                    contains = isOverSeparateMenuCircle(x, y);
                }

                if (!contains) {
                    return false;
                }
            }
        }

        return super.dispatchTouchEvent(ev);
    }

    /** Точка (в координатах ActionBar) попала на круг одной из кнопок меню в стиле отдельных кнопок. */
    private boolean isOverSeparateMenuCircle(float x, float y) {
        if (menu == null || menu.getVisibility() != VISIBLE) {
            return false;
        }
        final float half = dp(23) + dp(4);
        for (int i = 0, n = menu.getChildCount(); i < n; i++) {
            final View item = menu.getChildAt(i);
            if (!(item instanceof ActionBarMenuItem) || item.getVisibility() != VISIBLE || item.getWidth() <= 0) continue;
            final float cx = menu.getX() + item.getX() + item.getWidth() / 2f;
            if (Math.abs(x - cx) <= half && y >= 0 && y <= getHeight()) {
                return true;
            }
        }
        return false;
    }

    public static View findChildUnder(ViewGroup parent, float x, float y, View exclude) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);

            if (child.getVisibility() != View.VISIBLE || child == exclude) continue;

            if (x >= child.getX() && x <= (child.getX() + child.getWidth())
                    && y >= child.getTop() && y <= child.getBottom()) {
                return child;
            }
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (forceSkipTouches) {
            return false;
        }
        return super.onTouchEvent(event) || interceptTouches;
    }

    public static int getCurrentActionBarHeight() {
        if (AndroidUtilities.isTablet()) {
            // not lower in the landscape: the glass buttons (46dp) are as far from the top as from the side (6dp)
            return dp(46 + 6 * 2);
        } else if (AndroidUtilities.displaySize.x > AndroidUtilities.displaySize.y) {
            return dp(48);
        } else {
            return dp(56);
        }
    }

    public void setTitleAnimated(CharSequence title, boolean fromBottom, long duration) {
        setTitleAnimated(title, fromBottom, duration, null);
    }

    private void discardOutgoingTitle() {
        SimpleTextView old = titleTextView[1];
        if (old == null) return;
        titleTextView[1] = null;
        old.animate().setListener(null).cancel();
        ellipsizeSpanAnimator.removeView(old);
        if (old.getParent() instanceof ViewGroup parent) parent.removeView(old);
        titleAnimationRunning = false;
        overlayTitleAnimationInProgress = false;
    }

    public void setTitleAnimated(CharSequence title, boolean fromBottom, long duration, Interpolator interpolator) {
        if (titleTextView[0] == null || title == null) {
            setTitle(title);
            return;
        }
        boolean crossfade = overlayTitleAnimation && !TextUtils.isEmpty(subtitle);
        if (crossfade) {
            if (subtitleTextView.getVisibility() != View.VISIBLE) {
                subtitleTextView.setVisibility(View.VISIBLE);
                subtitleTextView.setAlpha(0);
            }
            subtitleTextView.animate().alpha(fromBottom ? 0 : 1f).setDuration(220).start();
        }
        discardOutgoingTitle();
        titleTextView[1] = titleTextView[0];
        titleTextView[0] = null;
        setTitle(title);
        this.fromBottom = fromBottom;
        titleTextView[0].setAlpha(0);
        if (!crossfade) {
            titleTextView[0].setTranslationY(fromBottom ? dp(20) : -dp(20));
        }
        ViewPropertyAnimator a1 = titleTextView[0].animate().alpha(1f).translationY(0).setDuration(duration);
        if (interpolator != null) {
            a1.setInterpolator(interpolator);
        }
        a1.start();

        titleAnimationRunning = true;
        final SimpleTextView outgoing = titleTextView[1];
        ViewPropertyAnimator a = outgoing.animate().alpha(0);
        if (!crossfade) {
            a.translationY(fromBottom ? -dp(20) : dp(20));
        }
        if (interpolator != null) {
            a.setInterpolator(interpolator);
        }
        a.setDuration(duration).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (titleTextView[1] != outgoing) return;
                if (titleTextView[1] != null && titleTextView[1].getParent() != null) {
                    ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                    viewGroup.removeView(titleTextView[1]);
                }
                titleTextView[1] = null;
                titleAnimationRunning = false;

                if (crossfade && fromBottom) {
                    subtitleTextView.setVisibility(View.GONE);
                }

                requestLayout();
            }
        }).start();
        requestLayout();
    }

    // NagramX: use folder name as title
    public void setTitleAnimatedX(CharSequence title, Drawable rightDrawable, boolean forward, long duration) {
        if (titleTextView[0] == null || title == null) {
            setTitle(title, rightDrawable);
            return;
        }
        discardOutgoingTitle();
        titleTextView[1] = titleTextView[0];
        titleTextView[0] = null;
        setTitle(title, rightDrawable);
        titleTextView[0].setAlpha(0);
        titleTextView[0].setTranslationX(forward ? AndroidUtilities.dp(20) : -AndroidUtilities.dp(20));
        titleTextView[0].animate().alpha(1f).translationX(0).setDuration(duration).start();

        titleAnimationRunning = true;
        final SimpleTextView outgoing = titleTextView[1];
        ViewPropertyAnimator a = outgoing.animate().alpha(0);
        a.translationX(forward ? -AndroidUtilities.dp(20) : AndroidUtilities.dp(20));
        a.setDuration(duration).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (titleTextView[1] != outgoing) return;
                if (titleTextView[1] != null && titleTextView[1].getParent() != null) {
                    ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                    viewGroup.removeView(titleTextView[1]);
                }
                titleTextView[1] = null;
                titleAnimationRunning = false;

                requestLayout();
            }
        }).start();
        requestLayout();
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        updateAttachState();
        if (actionModeVisible) {
            final int color = actionModeColor == 0 ? actionBarColor : actionModeColor;
            if (color == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else if (ColorUtils.calculateLuminance(color) < 0.7f) {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
            } else {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
            }
        }
        if (lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
            ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(titleTextView[0]);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        headerButtonPills.clear();
        selectionButtonPills.clear();
        attached = false;
        updateAttachState();
        if (actionModeVisible) {
            if (actionBarColor == 0 || actionModeColor == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else {
                if (ColorUtils.calculateLuminance(actionBarColor) < 0.7f) {
                    AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
                } else {
                    AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
                }
            }
        }
        if (lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
            ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(null);
        }
    }

    private void updateAttachState() {
        boolean attachState = attached && resumed;
        if (this.attachState != attachState) {
            this.attachState = attachState;
            if (attachState) {
                ellipsizeSpanAnimator.onAttachedToWindow();
            } else {
                ellipsizeSpanAnimator.onDetachedFromWindow();
            }
        }
    }

    public ActionBarMenu getActionMode() {
        return actionMode;
    }

    public void setOverlayTitleAnimation(boolean ovelayTitleAnimation) {
        this.overlayTitleAnimation = ovelayTitleAnimation;
    }

    public void beginDelayedTransition() {
        if (!LocaleController.isRTL) {
            TransitionSet transitionSet = new TransitionSet();
            transitionSet.setOrdering(TransitionSet.ORDERING_TOGETHER);
            transitionSet.addTransition(new Fade());
            transitionSet.addTransition(new ChangeBounds() {


                public void captureStartValues(TransitionValues transitionValues) {
                    super.captureStartValues(transitionValues);
                    if (transitionValues.view instanceof SimpleTextView) {
                        float textSize = ((SimpleTextView) transitionValues.view).getTextPaint().getTextSize();
                        transitionValues.values.put("text_size", textSize);
                    }
                }

                public void captureEndValues(TransitionValues transitionValues) {
                    super.captureEndValues(transitionValues);
                    if (transitionValues.view instanceof SimpleTextView) {
                        float textSize = ((SimpleTextView) transitionValues.view).getTextPaint().getTextSize();
                        transitionValues.values.put("text_size", textSize);
                    }
                }

                @Override
                public Animator createAnimator(ViewGroup sceneRoot, TransitionValues startValues, TransitionValues endValues) {
                    if (startValues != null && startValues.view instanceof SimpleTextView) {
                        AnimatorSet animatorSet = new AnimatorSet();
                        if (startValues != null && endValues != null) {
                            Animator animator = super.createAnimator(sceneRoot, startValues, endValues);
                            float s = (float) startValues.values.get("text_size") / (float) endValues.values.get("text_size");
                            startValues.view.setScaleX(s);
                            startValues.view.setScaleY(s);
                            if (animator != null) {
                                animatorSet.playTogether(animator);
                            }
                        }
                        animatorSet.playTogether(ObjectAnimator.ofFloat(startValues.view, SCALE_X, 1f));
                        animatorSet.playTogether(ObjectAnimator.ofFloat(startValues.view, SCALE_Y, 1f));
                        animatorSet.addListener(new AnimatorListenerAdapter() {

                            @Override
                            public void onAnimationStart(Animator animation) {
                                super.onAnimationStart(animation);
                                startValues.view.setLayerType(LAYER_TYPE_HARDWARE, null);
                            }

                            @Override
                            public void onAnimationEnd(Animator animation) {
                                super.onAnimationEnd(animation);
                                startValues.view.setLayerType(LAYER_TYPE_NONE, null);
                            }
                        });
                        return animatorSet;
                    } else {
                        return super.createAnimator(sceneRoot, startValues, endValues);
                    }
                }
            });
            centerScale = false;
            transitionSet.setDuration(220);
            transitionSet.setInterpolator(CubicBezierInterpolator.DEFAULT);
            TransitionManager.beginDelayedTransition(this, transitionSet);
        }
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    private boolean drawBlurBackdrop = true;

    public void setDrawBlurBackdrop(boolean draw) {
        if (drawBlurBackdrop == draw) return;
        drawBlurBackdrop = draw;
        invalidate();
    }

    public void setDrawBlurBackground(BlurredBackgroundDrawer drawer) {
        blurredBackground = true;
        blurredBackgroundDrawer = drawer;
        setBackground(null);
    }

    private boolean doNotDrawChild;

    /**
     * The visible glass pill of the title (the chat's avatar and name) as last drawn, in this bar's coordinates: what a
     * screen opened from the title grows out of (BotProfileWidgetActivity). False when the bar draws none.
     */
    public boolean getCenterGlassRect(Rect out) {
        if (glassDrawable == null || glassOnlyBack || !drawGlassTitle) {
            return false;
        }
        glassDrawable.getBoundsWithPaddingInset(out);
        return out.width() > 0 && out.height() > 0;
    }

    public void setSkipDrawChild(boolean skip) {
        if (doNotDrawChild != skip) {
            doNotDrawChild = skip;
            invalidate();
        }
    }

    private float searchFactor;
    // Keep the last measured title width while the menu is replaced with the search field.
    // An inset also survives a window resize during the transition.
    private int titleEndInset = -1;

    private int searchPlateRight(int restingRight, int expandedRight) {
        if (!isSearchActive()) titleEndInset = expandedRight - restingRight;
        if (titleEndInset < 0) return restingRight;
        return expandedRight - Math.round(titleEndInset * (1f - searchFactor));
    }

    public void setSearchFactor(float factor) {
        if (searchFactor != factor) {
            searchFactor = factor;
            if (useCommentSearchTransition() && menu != null) {
                menu.setCommentSearchContentAlpha(getCommentSearchContentAlpha());
                menu.invalidate();
            }
            if (factor == 0f && separateGlassButtons) requestLayout();
            invalidate();
        }
    }

    public void checkAvatarContainerWidth(boolean animated) {
        if (chatAvatarContainer == null) {
            return;
        }

        final boolean hasAvatar = chatAvatarContainer.hasVisibleAvatar() && !chatAvatarContainer.isAvatarCentered();
        int visualWidth = chatAvatarContainer.getVisualWidth();
        if (hasAvatar) {
            //visualWidth = Math.max(visualWidth, dp(168));
        }

        final int width = Math.min(getMeasuredWidth() - dp(6 + 46 + 6 + 6 + 46 + 6), visualWidth);
        if (animated) {
            if (animatorAvatarContainerWidth.getToFactor() != width) {
                animatorAvatarContainerWidth.animateTo(width);
            }
        } else {
            animatorAvatarContainerWidth.forceFactor(width);
        }
        animatorAvatarContainerHasAvatar.setValue(hasAvatar, animated);
    }

    private final FactorAnimator animatorAvatarContainerWidth = new FactorAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);
    private final BoolAnimator animatorAvatarContainerHasAvatar = new BoolAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);

    private final FactorAnimator animatorMenuItemsWidth = new FactorAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 320);
    private final BoolAnimator animatorHasMenuItems = new BoolAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 320);

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        invalidate();
    }

    private int forcedMenuWidth;
    private int forcedMenuMinWidth;
    private boolean hasForcedMenuWidth;
    private boolean hasForcedMenuMinWidth;

    public void setForcedMenuWidth(int width) {
        hasForcedMenuWidth = true;
        if (forcedMenuWidth != width) {
            forcedMenuWidth = width;
            invalidate();
        }
    }

    public void setForcedMenuMinWidth(int width) {
        hasForcedMenuMinWidth = true;
        if (forcedMenuMinWidth != width) {
            forcedMenuMinWidth = width;
            invalidate();
        }
    }

    private boolean isAnimationsAllowed;

    public void checkMenuItemsWidth() {
        int defaultMenuWidth = Math.max(0, menu != null ? (int) menu.getItemsWidth() - dp(1) - dp(1) : 0);
        if (!isSearchFieldVisible && (chatAvatarContainer == null || chatAvatarContainer.isAvatarCentered() && chatAvatarContainer.hasVisibleAvatar()) && menu != null && menu.isCenteredTitle()) {
            defaultMenuWidth = Math.max(defaultMenuWidth, dp(46));
        }
        final int actionMenuWidth = Math.max(0, actionMode != null ? actionMode.getItemsWidth(true) - dp(1) - dp(1) : 0);
        final int searchMenuWidth = dp(46);
        final int width = /*isSearchFieldVisible ? searchMenuWidth :*/ (actionModeVisible ? actionMenuWidth : defaultMenuWidth);

        animatorHasMenuItems.setValue(width > 0, isAnimationsAllowed);
        if (animatorMenuItemsWidth.getToFactor() != width) {
            if (isAnimationsAllowed) {
                animatorMenuItemsWidth.animateTo(width);
            } else {
                animatorMenuItemsWidth.forceFactor(width);
            }
        }
    }

    public boolean doNotDrawGlassMenu;
    private boolean drawGlassTitle = true;

    public void setDrawGlassTitle(boolean draw) {
        if (drawGlassTitle != draw) {
            drawGlassTitle = draw;
            invalidate();
        }
    }

    private Path sectionsPath;

    @Override
    public void draw(@NonNull Canvas canvas) {


        super.draw(canvas);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        glassButtonDrawIndex = 0;
        if (drawSectionsBackground) {
            final int color = Theme.multAlpha(getThemedColor(Theme.key_windowBackgroundGray), customHeaderAlpha / 255f);

            final int t = getHeight() - extraHeight;
            final int s = dp(12) + dp(16);

            if (sectionsPath == null) {
                sectionsPath = new Path();
                sectionsPath.addRect(-s, -s, s, s, Path.Direction.CW);
                sectionsPath.addCircle(0, 0, dp(16), Path.Direction.CCW);
            }

            canvas.drawRect(0, 0, getWidth(), t, Theme.fillingPaint(color));
            canvas.save();
            canvas.translate(0, t);

            canvas.save();
            canvas.clipRect(0, 0, s, dp(16));
            canvas.translate(s, dp(16));
            canvas.drawPath(sectionsPath, Theme.fillingPaint(color));
            canvas.restore();

            canvas.save();
            canvas.clipRect(getWidth() - s, 0, getWidth(), dp(16));
            canvas.translate(getWidth() - s, dp(16));
            canvas.drawPath(sectionsPath, Theme.fillingPaint(color));
            canvas.restore();

            canvas.restore();
        }

        final int p = dp(6);
        final int s = dp(46);

        final float actionModeFactor = getActionModeFactor();
        final int animatedMenuWidth = (int) animatorMenuItemsWidth.getFactor();
        // Alpha and width animators can start on different frames. Keep the
        // name plate outside every action that is actually visible now.
        final int liveMenuWidth = menu != null && actionModeFactor == 0f && searchFactor == 0f && !isSearchActive()
                && menu.getVisibility() == VISIBLE ? Math.max(0, menu.getItemsWidth() - dp(2)) : 0;
        final int menuWidthA = hasForcedMenuWidth ? forcedMenuWidth : Math.max(animatedMenuWidth, liveMenuWidth);
        final int menuWidth = hasForcedMenuMinWidth ? Math.max((int) (forcedMenuMinWidth * (1f - searchFactor)), menuWidthA) : menuWidthA;

        final boolean hasBackButton = backButtonImageView != null && backButtonImageView.getVisibility() == View.VISIBLE;

        final int t = getHeight() - extraHeight - (getCurrentActionBarHeight() + s) / 2 - p;
        final int b = t + s + p * 2;

        // --- отдельные круглые подложки под кнопки меню ---
        // стиль отдельных кнопок: подложки сплошные и в поиске тоже; круги меню рисуются только вне поиска
        final boolean selecting = separateGlassButtons && !nativeIosGlassLayout && actionMode != null && actionModeFactor > 0 && actionMode.getVisibility() == VISIBLE;
        final boolean suppressIdlePills = hideIdleHeaderPills && !selecting && searchFactor == 0f;
        final boolean separateStyle = separateGlassButtons && (!nativeIosGlassLayout || actionModeFactor == 0f)
                && (menu != null || centerTitleAndGlass) && !selecting
                && !glassOnlyBack && !doNotDrawGlassMenu && !hideGlassPills;
        final boolean separate = separateStyle && menu != null && searchFactor == 0
                && !(useCommentSearchTransition() && isSearchActive());
        int separateCount = 0;
        java.util.Arrays.fill(separateGlyphs, null);
        int separateMinLeft = Integer.MAX_VALUE;
        final boolean dialogsTitlePill = usesDialogsTitlePill();
        if (separate) {
            for (int i = 0, n = menu.getChildCount(); i < n && separateCount < separateCx.length; i++) {
                final View item = menu.getChildAt(i);
                if (!(item instanceof ActionBarMenuItem menuItem) || item.getVisibility() != VISIBLE
                        || item.getWidth() <= 0 || item.getAlpha() <= 0f && !ActionBarPopupWindow.isReplacedAnchor(item)) continue;
                final float cx = menu.getX() + item.getX() + item.getWidth() / 2f;
                final int radius = menuPillRadius(item.getWidth());
                separatePress[separateCount] = menuItem.getHeaderPressProgress();
                separateGlyphs[separateCount] = menuItem.getIconView();
                separateCx[separateCount] = cx;
                separateReserved[separateCount] = item == openMenuItem && openMenuOverlay != null && openMenuOverlay.takesAnchorSurface();
                separateAlpha[separateCount] = separateReserved[separateCount] ? 0f : item.getAlpha();
                separateRadius[separateCount] = radius;
                separateMinLeft = Math.min(separateMinLeft, Math.round(cx) - radius - p);
                separateCount++;
            }
            if (useCommentSearchTransition()) {
                commentSearchRestingCount = separateCount;
                commentSearchRestingWidth = getWidth();
            }
        }
        // правая граница вытянутой плашки заголовка: зазор до первого круга такой же, как у «назад»
        final int edgeMargin = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
        final int gapLeft = app.exteraless.appearance.ChatHeaderUiHelper.getLeftGap();
        final int gapRight = app.exteraless.appearance.ChatHeaderUiHelper.getRightGap();
        // видимый правый край плашки = видимый левый край первого круга - gapRight (+p на тень)
        // плашка ровно по ширине поля ввода: оно зеркально по краям (отступ + круг + зазор);
        // если справа больше кнопок и они заходят на поле, плашка укорачивается до них
        final int fieldRightVisible = getWidth() - edgeMargin - (menuHasVisibleItems() || reserveTitleMenuSlot ? s + gapLeft : 0);
        final int idleStretchedRight = Math.min(fieldRightVisible, separateCount > 0 ? separateMinLeft + p - gapRight : fieldRightVisible) + p;
        final int stretchedRight = bottomPreviewChromeProgress >= 0f
                ? Math.round(lerp(getWidth() - edgeMargin + p, idleStretchedRight, previewChromeFactor())) : idleStretchedRight;
        // видимый левый край плашки = правый край круга «назад» + gapLeft (-p на тень)
        final int stretchedLeft = edgeMargin - p + (hasBackButton ? Math.round((s + gapLeft) * previewChromeFactor()) : additionalTextLeft);

        if (!suppressIdlePills && separateStyle && dialogsTitlePill && titleTextView[0] != null
                && titlesContainer != null && (titlesContainer.getVisibility() == VISIBLE || searchFactor > 0f)) {
            int left = dialogsTitleLeft() - p;
            int right = dialogsTitleRight(getWidth()) + p;
            right = Math.max(left, searchPlateRight(right, getWidth() - edgeMargin + p));
            if (right > left) drawSolidShape(canvas, left, t, right, b, p, Math.max(searchFactor, titlesContainer.getAlpha()));
        }
        if (!suppressIdlePills && !selecting && glassDrawable != null && drawGlassMiddlePill && !glassOnlyBack && drawGlassTitle && !hideGlassPills) {
            final ChatAvatarContainer centeredAvatar = separateStyle ? findGlassAvatarContainer() : null;
            final View avatarView = centeredAvatar != null && centeredAvatar.hasSeparatedCenteredHeader()
                    ? getGlassMenuAvatarView(centeredAvatar) : null;
            if (avatarView != null) {
                // iOS: the title and the avatar are separate islands using the selected surface.
                // These bounds come from the same measured container as their
                // touch targets, even when another header action is present.
                centeredAvatar.setTranslationX(0);
                final int left = centeredAvatar.getLeft() - p;
                final int idleRight = centeredAvatar.getLeft()
                        + app.exteraless.appearance.ChatHeaderUiHelper.getCenteredChatTitleWidth(centeredAvatar.getWidth()) + p;
                final int right = Math.max(left, searchPlateRight(idleRight, getWidth() - edgeMargin + p));
                glassDrawable.setBounds(left, t, right, b);
                if (!doNotDrawCenterGlass) drawSolidShape(canvas, left, t, right, b, p, 1f);
                final int avatarLeft = centeredAvatar.getLeft() + avatarView.getLeft();
                if (glassDrawableMenu != null) glassDrawableMenu.setBounds(avatarLeft - p, t, avatarLeft + s + p, b);
                if (openMenuItem == null || openMenuItem.getAnchor() != avatarView) {
                    drawSolidShape(canvas, avatarLeft - p, t, avatarLeft + s + p, b, p, centeredAvatar.getAlpha());
                }
            } else if (centerTitleAndGlass && titleTextView[0] != null && titleTextView[0].getVisibility() == View.VISIBLE) {
                int availableLeft = Math.max(0, stretchedLeft);
                int availableRight = Math.max(availableLeft, Math.min(getWidth(), stretchedRight));
                int titleWidth = Math.min(availableRight - availableLeft,
                        (int) Math.ceil(titleTextView[0].getTextWidth()) + p * 2 + dp(32));
                if (separateStyle) {
                    availableLeft = centeredGlassTitleLeft() - p;
                    availableRight = (separateCount > 0
                            ? separateMinLeft + p - gapRight : centeredGlassTitleRight(getWidth())) + p;
                    titleWidth = Math.max(0, availableRight - availableLeft);
                }
                int titleLeft = Math.max(availableLeft, Math.min(availableRight - titleWidth,
                        (getWidth() - titleWidth) / 2 + Math.round(titleTextView[0].getTranslationX())));
                glassDrawable.setBounds(titleLeft, t, titleLeft + titleWidth, b);
                if (!doNotDrawCenterGlass) {
                    if (separateStyle) drawSolidShape(canvas, titleLeft, t, titleLeft + titleWidth, b, p, 1f);
                    else glassDrawable.draw(canvas);
                }
            } else {
                final int menuWidthWithPadding = menuWidth + ((hasForcedMenuWidth || hasForcedMenuMinWidth) ? (menuWidth > 0 ? p : 0) : (int) (p * animatorHasMenuItems.getFloatValue()));
                final int rightOffset = lerp(menuWidthWithPadding, Math.max(menuWidthWithPadding, p + s), chatAvatarContainer == null ? 0f : 1f - animatorAvatarContainerHasAvatar.getFloatValue());

                final int leftDefault = lerp(hasBackButton ? s + p : 0, s + p, chatAvatarContainer == null? 0f : 1f - animatorAvatarContainerHasAvatar.getFloatValue());
                final int rightDefault = getWidth() - rightOffset;
                final int widthDefault = rightDefault - leftDefault;
                int left, right;
                if (!separateStyle && chatAvatarContainer != null && chatAvatarContainer.isAvatarCentered()) {
                    final int width = lerp(Math.min(widthDefault, (int) animatorAvatarContainerWidth.getFactor() + p * 2 + Math.round(glassAvatarGap)), widthDefault, Math.max(searchFactor, actionModeFactor));
                    final float titleCenter = chatAvatarContainer.getTitleCenterX();
                    left = Math.max(leftDefault, Math.min(rightDefault - width, Math.round(chatAvatarContainer.getLeft() + titleCenter - width / 2f)));
                    right = left + width;
                    chatAvatarContainer.setTranslationX(0);
                    chatAvatarContainer.setPivotX(titleCenter);
                } else if (chatAvatarContainer != null) {
                    final int width = separateStyle
                            ? Math.max(0, stretchedRight - stretchedLeft)
                            : lerp(Math.min(widthDefault, (int) animatorAvatarContainerWidth.getFactor() + p * 2 + Math.round(glassAvatarGap)), widthDefault, Math.max(searchFactor, actionModeFactor));
                    left = separateStyle ? stretchedLeft : (rightDefault + leftDefault - width) / 2;
                    right = left + width;

                    final float translationX = left
                            - ((MarginLayoutParams)(chatAvatarContainer.getLayoutParams())).leftMargin
                            - chatAvatarContainer.getLeftPadding()
                            + p + Math.round(glassAvatarGap);
                    chatAvatarContainer.setTranslationX(translationX);
                    chatAvatarContainer.setPivotX((chatAvatarContainer.getMeasuredWidth()) / 2f - translationX );
                } else {
                    // обычные чаты: поле chatAvatarContainer пустое, контейнер находим среди детей
                    left = separate ? stretchedLeft : leftDefault;
                    right = separate ? stretchedRight : rightDefault;
                    if (separateStyle) {
                        final ChatAvatarContainer glassAvatar = findGlassAvatarContainer();
                        if (glassAvatar != null) {
                            glassAvatar.setTranslationX(stretchedLeft - leftDefault);
                        }
                    }
                }

                if (separateStyle && menu != null) {
                    left = stretchedLeft;
                    right = Math.max(left, searchPlateRight(stretchedRight, getWidth() - edgeMargin + p));
                }
                glassDrawable.setBounds(left, t, right, b);
                if (!doNotDrawCenterGlass) {
                    if (separateStyle) {
                        drawSolidShape(canvas, left, t, right, b, p, 1f);
                    } else {
                        glassDrawable.draw(canvas);
                    }
                }
            }
        }
        if (glassDrawableBack != null && hasBackButton) {
            glassDrawableBack.setBounds(separateStyle || selecting ? edgeMargin - p : 0, t, (separateStyle || selecting ? edgeMargin - p : 0) + s + p * 2, b);
            if (!hideGlassPills && !suppressIdlePills) {
                if (separateStyle || selecting) {
                    drawSolidShape(canvas, edgeMargin - p, t, edgeMargin - p + s + p * 2, b, p, previewChromeFactor());
                } else {
                    if (bottomPreviewChromeProgress >= 0f) glassDrawableBack.setAlpha(Math.round(255 * previewChromeFactor()));
                    glassDrawableBack.draw(canvas);
                    if (bottomPreviewChromeProgress >= 0f) glassDrawableBack.setAlpha(255);
                }
            }
        }
        final boolean groupHeaderButtons = !nativeIosGlassLayout
                && (groupChatHeaderActions || app.exteraless.features.BuiltInFeatures.groupHeaderButtons());
        if (groupHeaderButtons) headerButtonPills.reset();
        if (separate && !suppressIdlePills) {
            for (int i = 0; i < separateCount; i++) {
                final int cx = Math.round(separateCx[i]);
                final int radius = separateRadius[i];
                // Each measured action owns its surface. The shared menu-width
                // animator can be zero after a popup temporarily hides its only anchor.
                float alpha = separateAlpha[i] * previewChromeFactor();
                if (groupHeaderButtons) headerButtonPills.add(cx, radius, dp(23), alpha, separatePress[i], separateGlyphs[i], separateReserved[i]);
                else drawSolidShape(canvas, cx - radius, (t + b) / 2 - radius, cx + radius, (t + b) / 2 + radius, 0, alpha);
            }
        }
        // открытие/закрытие поиска: круги под кнопками меню плавно появляются/гаснут вместе с searchFactor,
        // чтобы не было ни стандартного стекла, ни скачка кругов в конце анимации
        if (separateStyle && menu != null && !separate && searchFactor < 1f) {
            final float fadeT = 1f - searchFactor;
            if (useCommentSearchTransition() && commentSearchRestingCount > 0) {
                // The live menu remeasures to full search width immediately;
                // fade the circles at their last resting positions instead.
                for (int i = 0; i < commentSearchRestingCount; i++) {
                    final int cx = Math.round(separateCx[i]) + getWidth() - commentSearchRestingWidth;
                    final int radius = separateRadius[i];
                    final float alpha = separateAlpha[i] * fadeT;
                    if (groupHeaderButtons) headerButtonPills.add(cx, radius, dp(23), alpha, 0f, null);
                    else drawSolidShape(canvas, cx - radius, (t + b) / 2 - radius,
                            cx + radius, (t + b) / 2 + radius, 0, alpha);
                }
            } else for (int i = 0, n = menu.getChildCount(); i < n; i++) {
                final View item = menu.getChildAt(i);
                if (!(item instanceof ActionBarMenuItem) || item.getVisibility() != VISIBLE
                        || item.getWidth() <= 0 || item.getAlpha() <= 0f) continue;
                final int cx = Math.round(menu.getX() + item.getX() + item.getWidth() / 2f);
                final int radius = menuPillRadius(item.getWidth());
                float alpha = item.getAlpha() * fadeT;
                if (groupHeaderButtons) headerButtonPills.add(cx, radius, dp(23), alpha, 0f, null);
                else drawSolidShape(canvas, cx - radius, (t + b) / 2 - radius, cx + radius, (t + b) / 2 + radius, 0, alpha);
            }
        }
        if (groupHeaderButtons) headerButtonPills.draw(canvas, (t + b) / 2f, 1f, resourcesProvider);
        else headerButtonPills.clear();
        // в стиле отдельных кнопок стандартную стеклянную плашку меню не рисуем никогда (в том числе при закрытии поиска)
        if (!suppressIdlePills && !selecting && !separateStyle && glassDrawableMenu != null && menuWidth > 0 && !glassOnlyBack && !doNotDrawGlassMenu && !hideGlassPills && !isMenuPillInOverlay()) {
            int menuLeft = getWidth() - Math.max(s, menuWidth) - p * 2;
            int menuTop = t;
            int menuRight = getWidth();
            int menuBottom = b;
            final ChatAvatarContainer avatarContainer = findGlassAvatarContainer();
            final View avatarView = getGlassMenuAvatarView(avatarContainer);
            if (avatarView != null) {
                final float cx = avatarContainer.getLeft() + avatarContainer.getTranslationX()
                        + avatarView.getLeft() + avatarView.getWidth() / 2f;
                final float cy = avatarContainer.getTop() + avatarContainer.getTranslationY()
                        + avatarView.getTop() + avatarView.getHeight() / 2f;
                final int half = (s + p * 2) / 2;
                if (menu == null || menu.getVisibility() != VISIBLE || menu.getItemsWidth() <= 0) {
                    menuLeft = Math.round(cx) - half;
                    menuRight = Math.round(cx) + half;
                    menuTop = Math.round(cy) - half;
                    menuBottom = Math.round(cy) + half;
                } else {
                    menuLeft = Math.min(menuLeft, Math.round(cx) - half);
                }
            }
            if (avatarContainer != null && avatarContainer.isAvatarCentered()) {
                final float outer = glassAvatarRadius;
                final float inner = menuRight - menuLeft <= menuBottom - menuTop ? glassAvatarRadius : dp(23);
                if (outer != glassMenuAppliedOuterRadius || inner != glassMenuAppliedInnerRadius) {
                    glassMenuAppliedOuterRadius = outer;
                    glassMenuAppliedInnerRadius = inner;
                    glassDrawableMenu.setRadius(inner, outer, outer, inner);
                }
            }
            glassDrawableMenu.setBounds(menuLeft, menuTop, menuRight, menuBottom);
            glassDrawableMenu.setAlpha(Math.round((hasForcedMenuWidth ? 255 : 255 * animatorHasMenuItems.getFloatValue()) * previewChromeFactor()));
            glassDrawableMenu.draw(canvas);
        }

        if (blurredBackground && drawBlurBackdrop && blurredBackgroundDrawer != null && actionBarColor != Color.TRANSPARENT) {
            rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
            blurScrimPaint.setColor(actionBarColor);
            blurredBackgroundDrawer.drawBlurRect(canvas, getY(), rectTmp, blurScrimPaint);
        }

        isAnimationsAllowed = true;
        if (doNotDrawChild) {
            // the back button stays until the header of the next screen comes in over it
            if (backButtonImageView != null && backButtonImageView.getVisibility() == VISIBLE) {
                drawChild(canvas, backButtonImageView, getDrawingTime());
            }
            return;
        }

        super.dispatchDraw(canvas);
    }

    private int customHeaderAlpha = 255;

    public void setGlassCenterAlpha(int alpha) {
        if (customHeaderAlpha != alpha) {
            customHeaderAlpha = alpha;
            invalidate();
        }

        if (glassDrawable != null && glassDrawable.getAlpha() != alpha) {
            glassDrawable.setAlpha(alpha);
            invalidate();
        }
    }

    public void setForceSkipTouches(boolean forceSkipTouches) {
        this.forceSkipTouches = forceSkipTouches;
    }

    public void setDrawBackButton(boolean b) {
        this.drawBackButton = b;
        if (backButtonImageView != null) {
            backButtonImageView.invalidate();
        }
    }

    // NekoX Changes

    private StaticLayout countLayout;

    public class UnreadImageView extends AppCompatImageView {
        public UnreadImageView(Context context) {
            super(context);
        }

        @Override
        public void setImageResource(int resId) {
            if (resId == 0) {
                setImageDrawable(null);
                return;
            }
            try {
                setImageDrawable(getContext().getResources().getDrawable(resId, getContext().getTheme()));
            } catch (Throwable t) {
                super.setImageResource(resId);
            }
        }

        private int unreadCount = 0;
        private int pluginUnreadBadgeDepth;

        public void beginPluginUnreadBadge() {
            pluginUnreadBadgeDepth++;
        }

        public void endPluginUnreadBadge() {
            pluginUnreadBadgeDepth = Math.max(0, pluginUnreadBadgeDepth - 1);
        }

        private RectF rect = new RectF();

        @Override
        public void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (countLayout == null || unreadCount == 0 || pluginUnreadBadgeDepth > 0)
                return;

            Paint paint = Theme.dialogs_countPaint;
            String unreadCountString = unreadCount > 99 ? "99+" : Integer.toString(unreadCount);
            int countWidth = Math.max(AndroidUtilities.dp(12), (int) Math.ceil(Theme.dialogs_countTextPaint.measureText(unreadCountString)));
            int countLeft = getMeasuredWidth() - countWidth - AndroidUtilities.dp(20);
            int countTop = 0;

            int x = countLeft - AndroidUtilities.dp(5.5f);
            rect.set(x, countTop, x + countWidth + AndroidUtilities.dp(11), countTop + AndroidUtilities.dp(23));
            canvas.drawRoundRect(rect, 11.5f * AndroidUtilities.density, 11.5f * AndroidUtilities.density, paint);
            canvas.save();
            canvas.translate(countLeft, countTop + AndroidUtilities.dp(4));
            countLayout.draw(canvas);
            canvas.restore();
        }

        public void setUnread(int count) {
            if (count != unreadCount) {
                unreadCount = count;
                String countString = count > 99 ? "99+" : Integer.toString(count);
                int countWidth = count == 0 ? 0 : Math.max(AndroidUtilities.dp(12), (int) Math.ceil(Theme.dialogs_countTextPaint.measureText(countString)));
                countLayout = new StaticLayout(countString, Theme.dialogs_countTextPaint, countWidth, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);
                invalidate();
            }
        }
    }

    public void unreadBadgeSetCount(int count) {
        if (backButtonImageView != null && NekoConfig.unreadBadgeOnBackButton.Bool()) {
            backButtonImageView.setUnread(count);
        }
    }

    public void setUseContainerForTitles() {
        this.useContainerForTitles = true;
        if (titlesContainer == null) {
            titlesContainer = new FrameLayout(getContext()) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
                }

                @Override
                protected void onLayout(boolean changed, int left, int top, int right, int bottom) {

                }
            };
            addView(titlesContainer);
        }
    }

    public FrameLayout getTitlesContainer() {
        return titlesContainer;
    }

    @Override
    public void updateColors() {
        adaptive_updateColor();
        if (glassDrawable != null) {
            glassDrawable.updateColors();
        }
        if (glassDrawableMenu != null) {
            glassDrawableMenu.updateColors();
        }
        if (glassDrawableBack != null) {
            glassDrawableBack.updateColors();
        }
        for (int i = 0; i < glassButtonDrawables.size(); i++) {
            glassButtonDrawables.get(i).updateColors();
        }
        if (additionalSubTitleOverlayContainer != null) {
            additionalSubTitleOverlayContainer.updateColors();
        }
    }
    @Override
    public void addColorKeys(HashSet<Integer> colors) {
        colors.add(adaptive_lowerColorKey);
        colors.add(adaptive_topColorKey);
    }

    private ActionBarAnimatedSubtitleOverlayContainer additionalSubTitleOverlayContainer;
    public FrameLayout createAdditionalSubTitleOverlayContainer() {
        if (additionalSubTitleOverlayContainer == null) {
            additionalSubTitleOverlayContainer = new ActionBarAnimatedSubtitleOverlayContainer(getContext(), resourcesProvider, ellipsizeSpanAnimator) {
                @Override
                public void onItemChanged(ReplaceAnimator<?> animator) {
                    super.onItemChanged(animator);
                    final float overlayVisibility = getTotalVisibility();
                    if (titlesContainer != null) {
                        titlesContainer.setTranslationY(overlayVisibility * dp(-11));
                    }
                }
            };
            additionalSubTitleOverlayContainer.setClipChildren(false);
            addView(additionalSubTitleOverlayContainer);
        }
        return additionalSubTitleOverlayContainer;
    }
    public FrameLayout getAdditionalSubTitleOverlayContainer() {
        return additionalSubTitleOverlayContainer;
    }

    private boolean adaptiveBackground, adaptiveBackgroundHideTitle;
    // on tablets background stays in its top (gray) state regardless of scroll
    private boolean adaptiveBackgroundStatic;
    private float adaptive_backgroundFactor() {
        return adaptiveBackgroundStatic ? 1.0f : onTopAnimated;
    }
    private int adaptive_topColorKey;
    private int adaptive_lowerColorKey;
    private boolean onTop = true;
    private float onTopAnimated = 1.0f;
    private ValueAnimator adaptive_animator;
    public void setAdaptiveBackground(RecyclerView list) {
        setAdaptiveBackground(list, false, Theme.key_windowBackgroundGray, Theme.key_actionBarDefault);
    }
    public void setAdaptiveBackground(RecyclerView list, boolean hideTitle) {
        setAdaptiveBackground(list, hideTitle, Theme.key_windowBackgroundGray, Theme.key_actionBarDefault);
    }
    private void setAdaptiveBackground(RecyclerView list, boolean hideTitle, final int topColorKey, final int lowerColorKey) {
        this.adaptive_topColorKey = topColorKey;
        this.adaptive_lowerColorKey = lowerColorKey;
        this.adaptiveBackgroundStatic = AndroidUtilities.isTablet();
        final Runnable checkScroll = () -> {
            final boolean onTop = !list.canScrollVertically(-1);
            if (ActionBar.this.onTop == onTop) return;
            if (adaptive_animator != null)
                adaptive_animator.cancel();
            adaptive_animator = ValueAnimator.ofFloat(onTopAnimated, (ActionBar.this.onTop = onTop) ? 1.0f : 0.0f);
            adaptive_animator.addUpdateListener(anm -> {
                onTopAnimated = (float) anm.getAnimatedValue();
                adaptive_updateColor();
            });
            adaptive_animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    onTopAnimated = onTop ? 1.0f : 0.0f;
                    adaptive_updateColor();
                }
            });
            adaptive_animator.setDuration(320);
            adaptive_animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            adaptive_animator.start();
        };
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                checkScroll.run();
            }
        });
        this.adaptiveBackgroundHideTitle = hideTitle;
        if (this.adaptiveBackground) {
            checkScroll.run();
        } else {
            this.adaptiveBackground = true;
            this.onTopAnimated = (this.onTop = !list.canScrollVertically(-1)) ? 1 : 0;
            adaptive_updateColor();
        }
    }

    public void setAdaptiveBackground(SectionsScrollView list) {
        setAdaptiveBackground(list, Theme.key_windowBackgroundGray, Theme.key_actionBarDefault);
    }
    private void setAdaptiveBackground(SectionsScrollView list, final int topColorKey, final int lowerColorKey) {
        this.adaptive_topColorKey = topColorKey;
        this.adaptive_lowerColorKey = lowerColorKey;
        this.adaptiveBackgroundStatic = AndroidUtilities.isTablet();
        adaptive_updateColor();
        final Runnable checkScroll = () -> {
            final boolean onTop = !list.canScrollVertically(-1);
            if (ActionBar.this.onTop == onTop) return;
            if (adaptive_animator != null)
                adaptive_animator.cancel();
            adaptive_animator = ValueAnimator.ofFloat(onTopAnimated, (ActionBar.this.onTop = onTop) ? 1.0f : 0.0f);
            adaptive_animator.addUpdateListener(anm -> {
                onTopAnimated = (float) anm.getAnimatedValue();
                adaptive_updateColor();
            });
            adaptive_animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    onTopAnimated = onTop ? 1.0f : 0.0f;
                    adaptive_updateColor();
                }
            });
            adaptive_animator.setDuration(320);
            adaptive_animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            adaptive_animator.start();
        };
        list.onScroll(checkScroll);
        if (this.adaptiveBackground) {
            checkScroll.run();
        } else {
            this.adaptiveBackground = true;
            this.onTopAnimated = (this.onTop = !list.canScrollVertically(-1)) ? 1 : 0;
            adaptive_updateColor();
        }
    }
    private void adaptive_updateColor() {
        if (!adaptiveBackground) return;
        if (adaptiveBackgroundHideTitle) {
            if (titlesContainer != null) {
                titlesContainer.setAlpha(1.0f - onTopAnimated);
            } else if (titleTextView[0] != null) {
                titleTextView[0].setAlpha(1.0f - onTopAnimated);
            }
        }

        final float factor = adaptive_backgroundFactor();
        int lowerColor = adaptive_lowerColorKey == -1 ? 0 : Theme.getColor(adaptive_lowerColorKey, resourcesProvider);
        int topColor = adaptive_topColorKey == -1 ? 0 : Theme.getColor(adaptive_topColorKey, resourcesProvider);

        if (topColor == 0) {
            topColor = ColorUtils.setAlphaComponent(lowerColor, 0);
        }
        if (lowerColor == 0) {
            lowerColor = ColorUtils.setAlphaComponent(topColor, 0);
        }

        setBackgroundColor(ColorUtils.blendARGB(lowerColor, topColor, factor));
        setShadowAlpha((int) ((1.0f - factor) * 0xFF));
        if (blurredBackground) {
            invalidate();
        }
    }

    /**
     * Центрировать ли заголовок. Порт {@code ActionBar.shouldCenterTitle()} exteraGram
     * (12.9.0, строка 629): либо экран попросил явно ({@link #centerTitle()}), либо
     * включена настройка exteraGram.
     *
     * Чаты сюда не попадают: там заголовок рисует ChatAvatarContainer, а не
     * titleTextView этого ActionBar. Отдельная центровка заголовка чата — фича
     * NagramX ({@code NaConfig.centerActionBarTitle}), она живёт своей жизнью и
     * этой настройкой не управляется.
     */
    private boolean isCentered() {
        if (forceDisableCenterTitle) {
            return false;
        }
        return isCenterTitle || app.exteraless.appearance.AppearanceConfig.INSTANCE.centerTitle();
    }

    private boolean forceDisableCenterTitle;

    /**
     * Запретить центровку для конкретного ActionBar. У exteraGram так делают
     * AudioPlayerAlert и BottomSheetWithRecyclerListView: там заголовок прижат
     * влево по макету, и центровка его ломает.
     */
    public void setForceDisableCenterTitle(boolean value) {
        if (forceDisableCenterTitle == value) {
            return;
        }
        forceDisableCenterTitle = value;
        if (titleTextView != null) {
            for (int a = 0; a < titleTextView.length; a++) {
                if (titleTextView[a] != null) {
                    titleTextView[a].setGravity(isCentered()
                            ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
                }
            }
        }
        requestLayout();
    }

    // --- Spring Animation ---
    public void onDrawCrossfadeBackground(Canvas canvas) {
        if (blurredBackground && drawBlurBackdrop && blurredBackgroundDrawer != null && actionBarColor != Color.TRANSPARENT) {
            rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
            blurScrimPaint.setColor(actionBarColor);
            blurredBackgroundDrawer.drawBlurRect(canvas, getY(), rectTmp, blurScrimPaint);
        } else {
            Drawable drawable = getBackground();
            if (drawable != null) {
                drawable.setBounds(0, 0, getWidth(), getHeight());
                drawable.draw(canvas);
            }
        }
    }

    public int getItemsColor() {
        return itemsColor;
    }
    // --- Spring Animation ---
}
