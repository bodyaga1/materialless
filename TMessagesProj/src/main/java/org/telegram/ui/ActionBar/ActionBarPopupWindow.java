/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.utils.ViewOutlineProviderImpl;
import org.telegram.ui.Components.ChatScrimPopupContainerLayout;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PopupSwipeBackLayout;

import app.exteraless.appearance.LiquidMenuGeometry;
import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.ChatHeaderUiHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.WeakHashMap;

public class ActionBarPopupWindow extends PopupWindow {

    public static final int MENU_CORNER_DP = 23;

    public static int expressiveSurfaceColor(Theme.ResourcesProvider provider) {
        final int base = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, provider) | 0xff000000;
        return app.exteraless.settingslist.ExpressiveStyle.mix(base,
                Theme.getColor(Theme.key_featuredStickers_addButton, provider), .10f) | 0xff000000;
    }

    private static Method layoutInScreenMethod;
    private static final Field superListenerField;
    private static DecelerateInterpolator decelerateInterpolator = new DecelerateInterpolator();
    private AnimatorSet windowAnimatorSet;
    private boolean animationEnabled = true;
    private int dismissAnimationDuration = 150;
    private boolean isClosingAnimated;
    private int currentAccount = UserConfig.selectedAccount;
    private boolean pauseNotifications;
    private long outEmptyTime = -1;
    private boolean scaleOut;
    private boolean expressiveHeaderReveal;
    private boolean liquidHeaderEnabled, liquidHeaderReveal, liquidWasUpdating;
    private final LiquidMenuGeometry.Motion liquidMotion = new LiquidMenuGeometry.Motion();
    private View revealAnchor;
    private boolean explicitRevealAnchor;
    private boolean anchorSizedReveal;
    private boolean replaceRevealAnchor;
    private View replacedAnchor;
    private static final WeakHashMap<View, AnchorAppearance> replacedAnchors = new WeakHashMap<>();

    private static final class AnchorAppearance {
        final float alpha;
        int menus;

        AnchorAppearance(float alpha) {
            this.alpha = alpha;
        }
    }

    public static boolean isReplacedAnchor(View view) {
        return replacedAnchors.containsKey(view);
    }

    public static boolean usesLiquidHeaderStyle() {
        // Animation is independent of the selected header material or spacing preset.
        return app.exteraless.features.BuiltInFeatures.redesignsEnabled();
    }

    public void setLiquidHeaderMorph(boolean enabled) {
        liquidHeaderEnabled = enabled;
    }

    boolean usesLiquidHeaderMorph() { return liquidHeaderEnabled; }

    public void setReplaceRevealAnchor(boolean replace) {
        replaceRevealAnchor = replace;
    }

    private void replaceAnchorIfShowing() {
        if (!isShowing() || !replaceRevealAnchor || revealAnchor == null || replacedAnchor != null) return;
        replacedAnchor = revealAnchor;
        AnchorAppearance appearance = replacedAnchors.get(replacedAnchor);
        if (appearance == null) {
            appearance = new AnchorAppearance(replacedAnchor.getAlpha());
            replacedAnchors.put(replacedAnchor, appearance);
        }
        appearance.menus++;
        replacedAnchor.setAlpha(0f);
        invalidateAnchorBar(replacedAnchor);
    }

    private void restoreAnchor() {
        if (replacedAnchor == null) return;
        View anchor = replacedAnchor;
        replacedAnchor = null;
        AnchorAppearance appearance = replacedAnchors.get(anchor);
        if (appearance != null && --appearance.menus == 0) {
            replacedAnchors.remove(anchor);
            if (anchor.getAlpha() == 0f) anchor.setAlpha(appearance.alpha);
            invalidateAnchorBar(anchor);
        }
    }

    private static void invalidateAnchorBar(View anchor) {
        for (View view = anchor; view != null; view = view.getParent() instanceof View parent ? parent : null) {
            view.invalidate();
            if (view instanceof ActionBar || view instanceof SimpleActionBar) break;
        }
    }

    @Override public void setOnDismissListener(OnDismissListener listener) {
        super.setOnDismissListener(() -> {
            restoreAnchor();
            if (listener != null) listener.onDismiss();
        });
    }

    static {
        Field f = null;
        try {
            f = PopupWindow.class.getDeclaredField("mOnScrollChangedListener");
            f.setAccessible(true);
        } catch (NoSuchFieldException e) {
            /* ignored */
        }
        superListenerField = f;
    }

    private static final ViewTreeObserver.OnScrollChangedListener NOP = () -> {
        /* do nothing */
    };

    private ViewTreeObserver.OnScrollChangedListener mSuperScrollListener;
    private ViewTreeObserver mViewTreeObserver;
    private AnimationNotificationsLocker notificationsLocker = new AnimationNotificationsLocker();

    public void setScaleOut(boolean b) {
        scaleOut = b;
    }

    public interface OnDispatchKeyEventListener {
        void onDispatchKeyEvent(KeyEvent keyEvent);
    }

    public static class ActionBarPopupWindowLayout extends FrameLayout {
        public final static int FLAG_USE_SWIPEBACK = 1;
        public final static int FLAG_SHOWN_FROM_BOTTOM = 2;
        public final static int FLAG_DONT_USE_SCROLLVIEW = 4;
        public boolean updateAnimation;
        public boolean clipChildren;
        public boolean swipeBackGravityRight;
        public boolean swipeBackGravityBottom;
        public boolean bottomChatPreview;
        private boolean connectedActionRows;
        private int bottomChatPreviewSurface;

        private OnDispatchKeyEventListener mOnDispatchKeyEventListener;
        private float backScaleX = 1;
        private float backScaleY = 1;
        private boolean startAnimationPending = false;
        private int backAlpha = 255;
        private int lastStartedChild = 0;
        public boolean shownFromBottom;
        private boolean animationEnabled = true;
        private ArrayList<AnimatorSet> itemAnimators;
        private HashMap<View, Integer> positions = new HashMap<>();
        private int gapStartY = -1000000;
        private int gapEndY = -1000000;
        private final Rect bgPaddings = new Rect();
        private onSizeChangedListener onSizeChangedListener;
        private float reactionsEnterProgress = 1f;
        private LiquidMorph liquidMorph;
        private boolean suppressMorphTouch;

        private static final class LiquidMorph {
            final View anchor;
            final Path outline = new Path();
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            final float[] outlineValues = new float[LiquidMenuGeometry.OUTLINE_VALUES], radii = new float[8];
            final int[] anchorLocation = new int[2], popupLocation = new int[2];
            final RectF start = new RectF(), end = new RectF();
            final LiquidMenuGeometry.Motion motion;
            boolean shapeValid;

            LiquidMorph(View anchor, LiquidMenuGeometry.Motion motion) { this.anchor = anchor; this.motion = motion; }

            boolean draw(ActionBarPopupWindowLayout layout, Canvas canvas) {
                shapeValid = false;
                if (anchor == null || !anchor.isAttachedToWindow() || !layout.isAttachedToWindow()) return false;
                anchor.getLocationOnScreen(anchorLocation);
                layout.getLocationOnScreen(popupLocation);
                float ax = anchorLocation[0] - popupLocation[0] + anchor.getWidth() * anchor.getScaleX() * .5f;
                float ay = anchorLocation[1] - popupLocation[1] + anchor.getHeight() * anchor.getScaleY() * .5f;
                float r = Math.min(dp(23), Math.min(anchor.getWidth(), anchor.getHeight()) * .5f);
                Rect padding = layout.bgPaddings;
                start.set(ax - r, ay - r, ax + r, ay + r);
                float w = layout.getWidth() * layout.getBackScaleX();
                float h = layout.getHeight() * layout.getBackScaleY();
                float left = layout.getSwipeBack() != null && layout.getSwipeBack().stickToRight
                        ? layout.getWidth() - w : 0f;
                end.set(left + padding.left, padding.top,
                        left + w - padding.right, h - padding.bottom);
                if (end.isEmpty() || start.isEmpty()) return false;
                traceLiquidOutline(outline, outlineValues, radii, motion, start, end);
                shapeValid = true;
                // Draw the original button separately, underneath the menu.
                // Never dissolve its color over the entire growing backdrop:
                // that made the profile behind it show through mid-animation.
                final float anchorAlpha = motion.anchorAlpha();
                if (anchorAlpha > .004f) {
                    paint.setColor(ChatHeaderUiHelper.getHeaderButtonFillColor(layout.resourcesProvider));
                    paint.setAlpha(Math.round(Color.alpha(paint.getColor()) * anchorAlpha));
                    canvas.drawRoundRect(start, r, r, paint);
                    View icon = anchor instanceof ActionBarMenuItem item ? item.getIconView() : anchor;
                    if (icon != null && icon.getWidth() > 0 && icon.getHeight() > 0) {
                        float x = ax - icon.getWidth() * .5f, y = ay - icon.getHeight() * .5f;
                        int saved = canvas.saveLayerAlpha(x, y, x + icon.getWidth(), y + icon.getHeight(),
                                Math.round(255 * anchorAlpha));
                        canvas.translate(x, y);
                        icon.draw(canvas);
                        canvas.restoreToCount(saved);
                    }
                }
                // Segmented M3E menus have no continuous backing in the settled
                // state. Supply it while the menu opens/closes, then let rows own it.
                if (layout.hasExpressiveActions()) {
                    paint.setColor(liquidMenuColor(layout, layout.resourcesProvider));
                    paint.setAlpha(Math.round(Color.alpha(paint.getColor()) * motion.surfaceAlpha()
                            * (1f - motion.contentAlpha())));
                    canvas.drawPath(outline, paint);
                }
                return true;
            }
        }

        private PopupSwipeBackLayout swipeBackLayout;
        @Nullable
        private ScrollView scrollView;
        protected LinearLayout linearLayout;

        private int backgroundColor = Color.WHITE;
        protected Drawable backgroundDrawable;

        private boolean fitItems;
        private final Theme.ResourcesProvider resourcesProvider;
        private View topView;
        protected ActionBarPopupWindow window;

        public int subtractBackgroundHeight;
        Rect rect;

        public Rect getPadding() {
            return bgPaddings;
        }

        public ActionBarPopupWindowLayout(Context context) {
            this(context, null);
        }

        public ActionBarPopupWindowLayout(Context context, Theme.ResourcesProvider resourcesProvider) {
            this(context, R.drawable.popup_fixed_alert2, resourcesProvider);
        }

        public ActionBarPopupWindowLayout(Context context, int resId, Theme.ResourcesProvider resourcesProvider) {
            this(context, resId, resourcesProvider, 0);
        }

        public ActionBarPopupWindowLayout(Context context, int resId, Theme.ResourcesProvider resourcesProvider, int flags) {
            super(context);
            this.resourcesProvider = Theme.getWindowsProvider(resourcesProvider);

            if (resId != 0) {
                backgroundDrawable = getResources().getDrawable(resId).mutate();
                setPadding(dp(8), dp(8), dp(8), dp(8));
            }
            if (backgroundDrawable != null) {
                backgroundDrawable.getPadding(bgPaddings);
                ThemeBind.backgroundColor(this, Theme.key_actionBarDefaultSubmenuBackground, this.resourcesProvider);
            }


            setWillNotDraw(false);

            if ((flags & FLAG_SHOWN_FROM_BOTTOM) > 0) {
                shownFromBottom = true;
            }

            if ((flags & FLAG_USE_SWIPEBACK) > 0) {
                swipeBackLayout = new PopupSwipeBackLayout(context, this.resourcesProvider);
                addView(swipeBackLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            }

            if ((flags & FLAG_DONT_USE_SCROLLVIEW) == 0) {
                try {
                    scrollView = new ScrollView(context);
                    scrollView.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
                        @Override
                        public void onScrollChanged() {
                            invalidate();
                        }
                    });
                    scrollView.setVerticalScrollBarEnabled(false);
                    if (swipeBackLayout != null) {
                        swipeBackLayout.addView(scrollView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, shownFromBottom ? Gravity.BOTTOM : Gravity.TOP));
                    } else {
                        addView(scrollView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
            }

            linearLayout = new LinearLayout(context) {
                private final Paint customSurfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                private boolean drawExpressiveSurfaces;
                private final Path menuOutline = new Path();
                private final java.util.WeakHashMap<View, Integer> spacerHeights = new java.util.WeakHashMap<>();

                @Override
                protected void dispatchDraw(Canvas canvas) {
                    drawExpressiveSurfaces = !bottomChatPreview && hasExpressiveActions();
                    if (!drawExpressiveSurfaces) {
                        super.dispatchDraw(canvas);
                        return;
                    }
                    int surface = expressiveSurfaceColor(ActionBarPopupWindowLayout.this.resourcesProvider);
                    if (connectedActionRows) {
                        surface = ActionBarPopupWindowLayout.this.getThemedColor(Theme.key_actionBarDefaultSubmenuBackground) | 0xff000000;
                    }
                    float radius = Math.min(expressiveCornerRadius >= 0 ? expressiveCornerRadius : dp(MENU_CORNER_DP),
                            Math.min(getWidth(), getHeight()) / 2f);
                    menuOutline.rewind();
                    menuOutline.addRoundRect(0, 0, getWidth(), getHeight(), radius, radius, Path.Direction.CW);
                    int save = canvas.save();
                    canvas.clipPath(menuOutline);
                    customSurfacePaint.setColor(surface);
                    canvas.drawPath(menuOutline, customSurfacePaint);
                    super.dispatchDraw(canvas);
                    if (connectedActionRows) {
                        // Rounded row surfaces and their real gaps own the seams; no hairline dividers.
                        canvas.restoreToCount(save);
                        return;
                    }
                    customSurfacePaint.setColor(androidx.core.graphics.ColorUtils.blendARGB(surface, Color.BLACK, .24f));
                    boolean previousRow = false;
                    for (int i = 0; i < getChildCount(); i++) {
                        final View row = getChildAt(i);
                        if (row.getVisibility() != VISIBLE || isMenuSpacer(row)) continue;
                        if (previousRow) {
                            customSurfacePaint.setAlpha(Math.round(255 * row.getAlpha()));
                            final float y = row.getY();
                            canvas.drawRect(0, y, getWidth(), y + 1, customSurfacePaint);
                        }
                        previousRow = true;
                    }
                    canvas.restoreToCount(save);
                }

                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    boolean expressive = !bottomChatPreview && hasExpressiveActions();
                    for (int i = 0; i < getChildCount(); i++) {
                        View child = getChildAt(i);
                        if (!isMenuSpacer(child)) continue;
                        ViewGroup.LayoutParams params = child.getLayoutParams();
                        if (expressive) {
                            if (!spacerHeights.containsKey(child)) spacerHeights.put(child, params.height);
                            params.height = 0;
                        } else {
                            Integer originalHeight = spacerHeights.remove(child);
                            if (originalHeight != null) params.height = originalHeight;
                        }
                    }
                    if (fitItems) {
                        int maxWidth = 0;
                        int fixWidth = 0;
                        gapStartY = -1000000;
                        gapEndY = -1000000;
                        ArrayList<View> viewsToFix = null;
                        for (int a = 0, N = getChildCount(); a < N; a++) {
                            View view = getChildAt(a);
                            if (view.getVisibility() == GONE) {
                                continue;
                            }
                            Object tag = view.getTag(R.id.width_tag);
                            Object tag2 = view.getTag(R.id.object_tag);
                            Object fitToWidth = view.getTag(R.id.fit_width_tag);
                            if (tag != null) {
                                view.getLayoutParams().width = LayoutHelper.WRAP_CONTENT;
                            }
                            measureChildWithMargins(view, widthMeasureSpec, 0, heightMeasureSpec, 0);
                            if (fitToWidth != null) {

                            } else if (!(tag instanceof Integer) && tag2 == null) {
                                maxWidth = Math.max(maxWidth, view.getMeasuredWidth());
                                continue;
                            } else if (tag instanceof Integer) {
                                fixWidth = Math.max((Integer) tag, view.getMeasuredWidth());
                                if (!expressive) {
                                    gapStartY = view.getMeasuredHeight();
                                    gapEndY = gapStartY + dp(6);
                                }
                            }
                            if (viewsToFix == null) {
                                viewsToFix = new ArrayList<>();
                            }
                            viewsToFix.add(view);
                        }
                        if (viewsToFix != null) {
                            for (int a = 0, N = viewsToFix.size(); a < N; a++) {
                                viewsToFix.get(a).getLayoutParams().width = Math.max(maxWidth, fixWidth);
                            }
                        }
                    }
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                }

                @Override
                protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
                    if (drawExpressiveSurfaces && isMenuSpacer(child)) {
                        return false;
                    }
                    if (child instanceof GapView && backgroundDrawable != null) return false;
                    if (drawExpressiveSurfaces && !hasExpressiveSurface(child)) {
                        customSurfacePaint.setColor(expressiveSurfaceColor(ActionBarPopupWindowLayout.this.resourcesProvider));
                        customSurfacePaint.setAlpha(Math.round(child.getAlpha() * 255));
                        canvas.drawRect(child.getX(), child.getY(), child.getX() + child.getWidth(),
                                child.getY() + child.getHeight(), customSurfacePaint);
                    }
                    return super.drawChild(canvas, child, drawingTime);
                }
            };
            linearLayout.setOrientation(LinearLayout.VERTICAL);
            if (scrollView != null) {
                scrollView.addView(linearLayout, new ScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else if (swipeBackLayout != null) {
                swipeBackLayout.addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, shownFromBottom ? Gravity.BOTTOM : Gravity.TOP));
            } else {
                addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            }
        }

        @Nullable
        public PopupSwipeBackLayout getSwipeBack() {
            return swipeBackLayout;
        }

        public void setBottomChatPreview() {
            bottomChatPreview = true;
            bottomChatPreviewSurface = new app.exteraless.settingslist.ExpressiveStyle(resourcesProvider).surface;
            ThemeBind.clear(this);
            setBackground(null);
            if (swipeBackLayout != null) swipeBackLayout.setForegroundOnGlass(true);
            setPadding(0, 0, 0, 0);
            linearLayout.getLayoutParams().width = LayoutHelper.MATCH_PARENT;
            if (scrollView != null) scrollView.getLayoutParams().width = LayoutHelper.MATCH_PARENT;
            if (swipeBackLayout != null) swipeBackLayout.getLayoutParams().width = LayoutHelper.MATCH_PARENT;
        }

        /** Preserve the native popup and click targets; group only a menu made entirely of action rows. */
        public boolean setConnectedActionRows(boolean destructiveLast) {
            ArrayList<ActionBarMenuSubItem> rows = new ArrayList<>();
            for (int i = 0; i < getItemsCount(); i++) {
                View item = getItemAt(i);
                if (item.getVisibility() != VISIBLE) continue;
                if (!(item instanceof ActionBarMenuSubItem row)) return false;
                rows.add(row);
            }
            if (rows.isEmpty()) return false;
            connectedActionRows = true;
            int ordinaryCount = rows.size() - (destructiveLast ? 1 : 0);
            for (int i = 0; i < rows.size(); i++) {
                ActionBarMenuSubItem row = rows.get(i);
                boolean destructive = destructiveLast && i == ordinaryCount;
                row.setConnectedPopupRow(i == 0 || destructive, i == ordinaryCount - 1 || destructive, destructive);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
                lp.topMargin = i == 0 ? 0 : dp(destructive ? 8 : 2);
                row.setLayoutParams(lp);
            }
            return true;
        }

        public boolean canScrollBottomPreviewMenu() {
            return bottomChatPreview && scrollView != null
                    && (scrollView.canScrollVertically(-1) || scrollView.canScrollVertically(1));
        }

        static boolean bottomPreviewUsesTwoColumns(int width, int minimumWidth, float fontScale) {
            return width >= minimumWidth && fontScale < 1.65f;
        }

        static boolean bottomPreviewCompactTile(int index, int count, boolean twoColumns) {
            return twoColumns && index > 0 && index < count - 1
                    && !(index == count - 2 && (count - 2) % 2 != 0);
        }

        public void layoutBottomChatPreviewTiles(int width) {
            final ArrayList<ActionBarMenuSubItem> items = new ArrayList<>();
            for (int i = 0; i < linearLayout.getChildCount(); i++) {
                if (linearLayout.getChildAt(i) instanceof ActionBarMenuSubItem) {
                    items.add((ActionBarMenuSubItem) linearLayout.getChildAt(i));
                }
            }
            linearLayout.removeAllViews();
            final boolean twoColumns = bottomPreviewUsesTwoColumns(width, dp(280), getResources().getConfiguration().fontScale);
            LinearLayout row = null;
            int column = 0;
            for (int i = 0; i < items.size(); i++) {
                final ActionBarMenuSubItem item = items.get(i);
                final boolean primary = i == 0;
                final boolean destructive = i == items.size() - 1;
                final boolean compact = bottomPreviewCompactTile(i, items.size(), twoColumns);
                item.configureBottomPreviewTile(primary, destructive, compact);
                if (!compact) {
                    row = null;
                    column = 0;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
                    lp.topMargin = i == 0 ? 0 : dp(6);
                    linearLayout.addView(item, lp);
                    continue;
                }
                if (column == 0) {
                    row = new LinearLayout(getContext());
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
                    lp.topMargin = dp(6);
                    linearLayout.addView(row, lp);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f);
                if (column == 1) lp.setMarginStart(dp(6));
                row.addView(item, lp);
                column = (column + 1) % 2;
            }
        }

        public int bottomChatPreviewSurface() {
            return bottomChatPreviewSurface;
        }

        public View getMenuContent() {
            return linearLayout;
        }

        public int addViewToSwipeBack(View v) {
            swipeBackLayout.addView(v, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, shownFromBottom ? Gravity.BOTTOM : Gravity.TOP));
            return swipeBackLayout.getChildCount() - 1;
        }

        public void setFitItems(boolean value) {
            fitItems = value;
        }

        public void setShownFromBottom(boolean value) {
            shownFromBottom = value;
        }

        public void setDispatchKeyEventListener(OnDispatchKeyEventListener listener) {
            mOnDispatchKeyEventListener = listener;
        }

        public int getBackgroundColor() {
            return backgroundColor;
        }

        public void setBackgroundColor(int color) {
            if (backgroundColor != color && backgroundDrawable != null) {
                backgroundDrawable.setColorFilter(new PorterDuffColorFilter(backgroundColor = color, PorterDuff.Mode.MULTIPLY));
            }
        }

        @Keep
        public void setBackAlpha(int value) {
            if (backAlpha != value) {
                invalidate();
            }
            backAlpha = value;
        }

        @Keep
        public int getBackAlpha() {
            return backAlpha;
        }

        @Keep
        public void setBackScaleX(float value) {
            if (backScaleX != value) {
                backScaleX = value;
                invalidate();
                if (onSizeChangedListener != null) {
                    onSizeChangedListener.onSizeChanged();
                }
            }
        }

        @Keep
        public void setBackScaleY(float value) {
            if (backScaleY != value) {
                backScaleY = value;
                if (animationEnabled && updateAnimation) {
                    int height = getMeasuredHeight() - dp(16);
                    if (shownFromBottom) {
                        for (int a = lastStartedChild; a >= 0; a--) {
                            View child = getItemAt(a);
                            if (child == null || child.getVisibility() != VISIBLE || child instanceof GapView) {
                                continue;
                            }
                            Integer position = positions.get(child);
                            if (position != null && height - (position * dp(48) + dp(32)) > value * height) {
                                break;
                            }
                            lastStartedChild = a - 1;
                            startChildAnimation(child);
                        }
                    } else {
                        int count = getItemsCount();
                        int h = 0;
                        for (int a = 0; a < count; a++) {
                            View child = getItemAt(a);
                            if (child.getVisibility() != VISIBLE) {
                                continue;
                            }
                            h += child.getMeasuredHeight();
                            if (a < lastStartedChild) {
                                continue;
                            }
                            Integer position = positions.get(child);
                            if (position != null && h - dp(24) > value * height) {
                                break;
                            }
                            lastStartedChild = a + 1;
                            startChildAnimation(child);
                        }
                    }
                }
                invalidate();
                if (onSizeChangedListener != null) {
                    onSizeChangedListener.onSizeChanged();
                }
            }
        }

        @Override
        public void setBackgroundDrawable(Drawable drawable) {
            backgroundColor = Color.WHITE;
            backgroundDrawable = drawable;
            if (backgroundDrawable != null) {
                backgroundDrawable.getPadding(bgPaddings);
            } else {
                bgPaddings.setEmpty();
            }
        }

        private void startChildAnimation(View child) {
            if (animationEnabled) {
                AnimatorSet animatorSet = new AnimatorSet();
                animatorSet.playTogether(
                        ObjectAnimator.ofFloat(child, View.ALPHA, 0f, child.isEnabled() ? 1f : 0.5f),
                        ObjectAnimator.ofFloat(child, View.TRANSLATION_Y, dp(shownFromBottom ? 6 : -6), 0));
                animatorSet.setDuration(180);
                animatorSet.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        itemAnimators.remove(animatorSet);

                        if (child instanceof ActionBarMenuSubItem) {
                            ((ActionBarMenuSubItem) child).onItemShown();
                        }
                    }
                });
                animatorSet.setInterpolator(decelerateInterpolator);
                animatorSet.start();
                if (itemAnimators == null) {
                    itemAnimators = new ArrayList<>();
                }
                itemAnimators.add(animatorSet);
            }
        }

        public void setAnimationEnabled(boolean value) {
            animationEnabled = value;
        }

        @Override
        public void addView(View child) {
            linearLayout.addView(child);
        }

        public void addView(View child, LinearLayout.LayoutParams layoutParams) {
            linearLayout.addView(child, layoutParams);
        }

        public int getViewsCount() {
            return linearLayout.getChildCount();
        }

        public int precalculateHeight() {
            int MOST_SPEC = View.MeasureSpec.makeMeasureSpec(dp(1000), View.MeasureSpec.AT_MOST);
            linearLayout.measure(MOST_SPEC, MOST_SPEC);
            return linearLayout.getMeasuredHeight();
        }

        public void removeInnerViews() {
            linearLayout.removeAllViews();
        }

        public float getBackScaleX() {
            return backScaleX;
        }

        public float getBackScaleY() {
            return backScaleY;
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (mOnDispatchKeyEventListener != null) {
                mOnDispatchKeyEventListener.onDispatchKeyEvent(event);
            }
            return super.dispatchKeyEvent(event);
        }

        Path path;

        public static boolean isMenuSpacer(View item) {
            return item instanceof GapView || item instanceof ActionBarMenuItem.ColoredGapView || (item.getClass() == View.class
                    && item.getTag(R.id.object_tag) != null && !item.isClickable());
        }

        public static boolean hasExpressiveSurface(View item) {
            return item instanceof ActionBarMenuSubItem action && action.hasExpressiveMenuSurface()
                    || item instanceof ExpressiveMenuContent content && content.hasExpressiveMenuSurface();
        }

        public boolean hasExpressiveActions() {
            if (!app.exteraless.features.BuiltInFeatures.expressiveSettings()) return false;
            for (int i = 0; i < getItemsCount(); i++) {
                View item = getItemAt(i);
                if (item.getVisibility() == VISIBLE && hasExpressiveSurface(item)) return true;
            }
            return false;
        }

        public boolean hasOnlyExpressiveActions() {
            if (!app.exteraless.features.BuiltInFeatures.expressiveSettings()) return false;
            boolean foundAction = false;
            for (int i = 0; i < getItemsCount(); i++) {
                View item = getItemAt(i);
                if (item.getVisibility() != VISIBLE || isMenuSpacer(item)) continue;
                if (!hasExpressiveSurface(item)) return false;
                foundAction = true;
            }
            return foundAction;
        }

        boolean acceptsGestureAt(float screenX, float screenY) {
            LiquidMorph morph = liquidMorph;
            if (morph == null) return true;
            getLocationOnScreen(morph.popupLocation);
            // During the initial scale-in, the drawn and final hit coordinates differ.
            // Wait until the scale is effectively identity; drag tracking stays live.
            return morph.motion.acceptsRows()
                    && LiquidMenuGeometry.contains(morph.outlineValues, screenX - morph.popupLocation[0], screenY - morph.popupLocation[1]);
        }

        @Override
        public boolean dispatchTouchEvent(android.view.MotionEvent event) {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                suppressMorphTouch = !acceptsGestureAt(event.getRawX(), event.getRawY());
            }
            return suppressMorphTouch || super.dispatchTouchEvent(event);
        }

        @Override
        public void draw(Canvas canvas) {
            LiquidMorph morph = liquidMorph;
            if (morph == null) {
                super.draw(canvas);
                return;
            }
            // Some header menus (notably profiles) also have an Android View
            // background from setBlurredBackgroundFactory. Mask the whole view,
            // not just dispatchDraw: otherwise that background appears at once.
            boolean shaped = morph.draw(this, canvas);
            float alpha = morph.motion.surfaceAlpha();
            if (alpha <= 0f) return;
            int saved = canvas.save();
            if (shaped) canvas.clipPath(morph.outline);
            if (alpha < 1f) canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * alpha));
            super.draw(canvas);
            canvas.restoreToCount(saved);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            final boolean segmentedOnly = swipeBackLayout != null && swipeBackLayout.hasSharedSurfaceForeground()
                    || (swipeBackLayout != null && swipeBackLayout.transitionProgress > .5f
                    ? swipeBackLayout.hasSegmentedForeground() : hasExpressiveActions());
            if (swipeBackGravityRight) {
                setTranslationX(getMeasuredWidth() * (1f - backScaleX));
                if (topView != null) {
                    topView.setTranslationX(getMeasuredWidth() * (1f - backScaleX));
                    topView.setAlpha(1f - swipeBackLayout.transitionProgress);
                    float h = topView.getMeasuredHeight() - dp(16);
                    float yOffset = -h * swipeBackLayout.transitionProgress;
                    topView.setTranslationY(yOffset);
                    setTranslationY(yOffset);
                }
            }
            if (swipeBackGravityBottom) {
                setTranslationY(getMeasuredHeight() * (1f - backScaleY));
            }
            if (backgroundDrawable != null) {
                int start = gapStartY - (scrollView == null ? 0 : scrollView.getScrollY());
                int end = gapEndY - (scrollView == null ? 0 : scrollView.getScrollY());
                boolean hasGap = false;
                for (int i = 0; i < linearLayout.getChildCount(); i++) {
                    if (!segmentedOnly && linearLayout.getChildAt(i) instanceof GapView && linearLayout.getChildAt(i).getVisibility() == View.VISIBLE) {
                        hasGap = true;
                        break;
                    }
                }
                for (int a = 0; a < 2; a++) {
                    if (a == 1 && start < -dp(16)) {
                        break;
                    }
                    int saveCount = canvas.getSaveCount();
                    boolean applyAlpha = true;
                    if (hasGap && backAlpha != 255) {
                        canvas.saveLayerAlpha(0, bgPaddings.top, getMeasuredWidth(), getMeasuredHeight(), backAlpha, Canvas.ALL_SAVE_FLAG);
                        applyAlpha = false;
                    }  else if (gapStartY != -1000000) {
                        canvas.save();
                        canvas.clipRect(0, bgPaddings.top, getMeasuredWidth(), getMeasuredHeight());
                    }
                    backgroundDrawable.setAlpha(segmentedOnly ? 0 : applyAlpha ? backAlpha : 255);
                    if (shownFromBottom) {
                        final int height = getMeasuredHeight();
                        AndroidUtilities.rectTmp2.set(0, (int) (height * (1.0f - backScaleY)), (int) (getMeasuredWidth() * backScaleX), height);
                    } else {
                        if (start > -dp(16)) {
                            int h = (int) (getMeasuredHeight() * backScaleY);
                            if (a == 0) {
                                if (swipeBackLayout != null && swipeBackLayout.stickToRight) {
                                    AndroidUtilities.rectTmp2.set(getMeasuredWidth() - (int) (getMeasuredWidth() * backScaleX), (scrollView == null ? 0 : -scrollView.getScrollY()) + (gapStartY != -1000000 ? dp(1) : 0), getMeasuredWidth(), (gapStartY != -1000000 ? Math.min(h, start + dp(16)) : h) - subtractBackgroundHeight);
                                } else {
                                    AndroidUtilities.rectTmp2.set(0, (scrollView == null ? 0 : -scrollView.getScrollY()) + (gapStartY != -1000000 ? dp(1) : 0), (int) (getMeasuredWidth() * backScaleX), (gapStartY != -1000000 ? Math.min(h, start + dp(16)) : h) - subtractBackgroundHeight);
                                }
                            } else {
                                if (h < end) {
                                    if (gapStartY != -1000000) {
                                        canvas.restore();
                                    }
                                    continue;
                                }
                                if (swipeBackLayout != null && swipeBackLayout.stickToRight) {
                                    AndroidUtilities.rectTmp2.set(getMeasuredWidth() - (int) (getMeasuredWidth() * backScaleX), end, getMeasuredWidth(), h - subtractBackgroundHeight);
                                } else {
                                    AndroidUtilities.rectTmp2.set(0, end, (int) (getMeasuredWidth() * backScaleX), h - subtractBackgroundHeight);
                                }
                            }
                        } else {
                            if (swipeBackLayout != null && swipeBackLayout.stickToRight) {
                                AndroidUtilities.rectTmp2.set(getMeasuredWidth() - (int) (getMeasuredWidth() * backScaleX), (gapStartY < 0 ? 0 : -dp(16)), getMeasuredWidth(), (int) (getMeasuredHeight() * backScaleY) - subtractBackgroundHeight);
                            } else {
                                AndroidUtilities.rectTmp2.set(0, (gapStartY < 0 ? 0 : -dp(16)), (int) (getMeasuredWidth() * backScaleX), (int) (getMeasuredHeight() * backScaleY) - subtractBackgroundHeight);
                            }
                        }
                    }
                    if (reactionsEnterProgress != 1f) {
                        if (rect == null) {
                            rect = new Rect();
                        }
                        rect.set(AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.top, AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.top);
                        AndroidUtilities.lerp(rect, AndroidUtilities.rectTmp2, reactionsEnterProgress, AndroidUtilities.rectTmp2);
                    }
                    if (liquidMorph != null && liquidMorph.shapeValid && !segmentedOnly && !hasGap && gapStartY == -1000000) {
                        float[] bounds = liquidMorph.outlineValues;
                        AndroidUtilities.rectTmp2.set(Math.round(bounds[0]) - bgPaddings.left,
                                Math.round(bounds[1]) - bgPaddings.top, Math.round(bounds[2]) + bgPaddings.right,
                                Math.round(bounds[3]) + bgPaddings.bottom);
                    }
                    backgroundDrawable.setBounds(AndroidUtilities.rectTmp2);
                    if (!segmentedOnly && !bottomChatPreview) backgroundDrawable.draw(canvas);
                    if (clipChildren) {
                        AndroidUtilities.rectTmp2.left += bgPaddings.left;
                        AndroidUtilities.rectTmp2.top += bgPaddings.top;
                        AndroidUtilities.rectTmp2.right -= bgPaddings.right;
                        AndroidUtilities.rectTmp2.bottom -= bgPaddings.bottom;
                        canvas.clipRect(AndroidUtilities.rectTmp2);
                    }
                    if (hasGap) {
                        canvas.save();
                        AndroidUtilities.rectTmp.set(backgroundDrawable.getBounds());
                        AndroidUtilities.rectTmp.inset(dp(8), dp(8));
                        if (path == null) {
                            path = new Path();
                        } else {
                            path.rewind();
                        }
                        path.addRoundRect(AndroidUtilities.rectTmp, dp(12), dp(12), Path.Direction.CW);
                        canvas.clipPath(path);
                        for (int i = 0; i < linearLayout.getChildCount(); i++) {
                            if (linearLayout.getChildAt(i) instanceof GapView && linearLayout.getChildAt(i).getVisibility() == View.VISIBLE) {
                                canvas.save();
                                float x = 0, y = 0;
                                GapView child = (GapView) linearLayout.getChildAt(i);
                                View view = child;
                                while (view != this) {
                                    x += view.getX();
                                    y += view.getY();
                                    view = (View) view.getParent();
                                    if (view == null) {
                                        break;
                                    }
                                }
                                canvas.translate(x, y * (scrollView == null ? 1f : scrollView.getScaleY()) - (scrollView == null ? 0 : scrollView.getScrollY()));
                                child.draw(canvas);
                                canvas.restore();
                            }
                        }
                        canvas.restore();
                    }
                    canvas.restoreToCount(saveCount);
                }
            }
            if (liquidMorph != null) {
                LiquidMorph morph = liquidMorph;
                float alpha = Math.min(1f, morph.motion.contentAlpha() / Math.max(.001f, morph.motion.surfaceAlpha()));
                if (alpha <= .004f) return;
                int save = canvas.save();
                if (alpha < 1f) canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(alpha * 255));
                float scale = morph.motion.contentScale();
                if (morph.motion.opening && scale >= .98f) scale = 1f;
                canvas.scale(scale, scale, morph.start.centerX() <= morph.end.centerX() ? morph.end.left : morph.end.right, morph.end.top);
                super.dispatchDraw(canvas);
                canvas.restoreToCount(save);
            } else if (reactionsEnterProgress != 1f) {
                canvas.saveLayerAlpha((float) AndroidUtilities.rectTmp2.left, (float) AndroidUtilities.rectTmp2.top, AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.bottom, (int) (255 * reactionsEnterProgress), Canvas.ALL_SAVE_FLAG);
                float scale = 0.5f + reactionsEnterProgress * 0.5f;
                canvas.scale(scale, scale, AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.top);
                super.dispatchDraw(canvas);
                canvas.restore();
            } else {
                super.dispatchDraw(canvas);
            }
        }

        void updateHeaderCascade(LiquidMenuGeometry.Motion motion) {
            int index = 0, count = getItemsCount();
            for (int i = 0; i < count; i++) {
                View child = getItemAt(shownFromBottom ? count - 1 - i : i);
                if (child instanceof GapView || child.getVisibility() != VISIBLE) continue;
                float progress = motion.rowProgress(index++);
                child.setAlpha(progress * (child.isEnabled() ? 1f : .5f));
                child.setTranslationY(dp(shownFromBottom ? 12 : -12) * (1f - progress));
            }
        }

        void resetHeaderCascade() {
            for (int i = 0; i < getItemsCount(); i++) {
                View child = getItemAt(i);
                if (child instanceof GapView) continue;
                child.setAlpha(child.isEnabled() ? 1f : .5f);
                child.setTranslationY(0);
            }
        }

        public Drawable getBackgroundDrawable() {
            return backgroundDrawable;
        }

        public int getItemsCount() {
            return linearLayout.getChildCount();
        }

        /**
         * The rows of a glass menu go to the top and bottom edges of its shape with an inset there: the first and last
         * rows grow by it (padded by it, their content stays), so their ripples reach the edges; an edge that is not a
         * row is padded instead. The same on the nested pages; 0 takes it off.
         */
        public void setEdgeRowsInset(int inset) {
            View first = null, last = null;
            for (int a = 0, N = linearLayout.getChildCount(); a < N; a++) {
                final View child = linearLayout.getChildAt(a);
                if (child instanceof ActionBarMenuSubItem) {
                    ((ActionBarMenuSubItem) child).setEdgeInsets(0, 0);
                }
                if (child.getVisibility() != GONE) {
                    if (first == null) {
                        first = child;
                    }
                    last = child;
                }
            }
            int paddingTop = 0, paddingBottom = 0;
            if (inset > 0 && first != null) {
                final int top = first instanceof ActionBarMenuSubItem ? inset : 0;
                final int bottom = last instanceof ActionBarMenuSubItem ? inset : 0;
                paddingTop = inset - top;
                paddingBottom = inset - bottom;
                if (first == last) {
                    if (top > 0 || bottom > 0) {
                        ((ActionBarMenuSubItem) first).setEdgeInsets(top, bottom);
                    }
                } else {
                    if (top > 0) {
                        ((ActionBarMenuSubItem) first).setEdgeInsets(top, 0);
                    }
                    if (bottom > 0) {
                        ((ActionBarMenuSubItem) last).setEdgeInsets(0, bottom);
                    }
                }
            }
            linearLayout.setPadding(linearLayout.getPaddingLeft(), paddingTop, linearLayout.getPaddingRight(), paddingBottom);
            if (swipeBackLayout != null) {
                for (int i = 1; i < swipeBackLayout.getChildCount(); i++) {
                    if (swipeBackLayout.getChildAt(i) instanceof ActionBarPopupWindowLayout) {
                        ((ActionBarPopupWindowLayout) swipeBackLayout.getChildAt(i)).setEdgeRowsInset(inset);
                    }
                }
            }
        }

        public View getItemAt(int index) {
            return linearLayout.getChildAt(index);
        }

        public void scrollToTop() {
            if (scrollView != null) {
                scrollView.scrollTo(0, 0);
            }
        }

        private float expressiveCornerRadius = -1;

        /** An anchored menu's nested tonal plate uses the same corner radius as its outer plate. */
        public void setExpressiveCornerRadius(float radius) {
            expressiveCornerRadius = radius;
            linearLayout.invalidate();
        }

        public void setupRadialSelectors(int color) {
            int count = linearLayout.getChildCount();
            for (int a = 0; a < count; a++) {
                View child = linearLayout.getChildAt(a);
                if (child instanceof ActionBarMenuSubItem action && app.exteraless.features.BuiltInFeatures.expressiveSettings()) {
                    action.setSelectorColor(color);
                    action.updateSelectorBackground(a == 0, a == count - 1);
                } else if (!app.exteraless.features.BuiltInFeatures.expressiveSettings() || !isMenuSpacer(child)) {
                    child.setBackground(Theme.createRadSelectorDrawable(color, a == 0 ? 6 : 0, a == count - 1 ? 6 : 0));
                }
            }
        }

        public void updateRadialSelectors() {
            boolean expressive = app.exteraless.features.BuiltInFeatures.expressiveSettings();
            int count = linearLayout.getChildCount();
            View firstVisible = null;
            View lastVisible = null;
            for (int a = 0; a < count; a++) {
                View child = linearLayout.getChildAt(a);
                if (child.getVisibility() != View.VISIBLE || expressive && isMenuSpacer(child)) {
                    continue;
                }
                if (firstVisible == null) {
                    firstVisible = child;
                }
                lastVisible = child;
            }

            boolean prevGap = false;
            for (int a = 0; a < count; a++) {
                View child = linearLayout.getChildAt(a);
                if (child.getVisibility() != View.VISIBLE) {
                    continue;
                }
                Object tag = child.getTag(R.id.object_tag);
                if (child instanceof ActionBarMenuSubItem) {
                    ((ActionBarMenuSubItem) child).updateSelectorBackground(child == firstVisible || !expressive && prevGap, child == lastVisible);
                }
                if (tag != null) {
                    prevGap = true;
                } else {
                    prevGap = false;
                }
            }
        }

        protected int getThemedColor(int key) {
            return Theme.getColor(key, resourcesProvider);
        }

        public void setOnSizeChangedListener(ActionBarPopupWindow.onSizeChangedListener onSizeChangedListener) {
            this.onSizeChangedListener = onSizeChangedListener;
        }

        public int getVisibleHeight() {
            return (int) (getMeasuredHeight() * backScaleY);
        }

        public void setTopView(View topView) {
            this.topView = topView;
        }

        public void setSwipeBackForegroundColor(int color) {
            getSwipeBack().setForegroundColor(color);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            if (swipeBackLayout != null) {
                swipeBackLayout.invalidateTransforms(!startAnimationPending);
            }
        }

        public void setParentWindow(ActionBarPopupWindow popupWindow) {
            window = popupWindow;
        }

        public void setReactionsTransitionProgress(float transitionEnterProgress) {
            this.reactionsEnterProgress = transitionEnterProgress;
            invalidate();
        }
    }

    public ActionBarPopupWindow() {
        super();
        init();
    }

    public ActionBarPopupWindow(Context context) {
        super(context);
        init();
    }

    public ActionBarPopupWindow(int width, int height) {
        super(width, height);
        init();
    }

    public ActionBarPopupWindow(View contentView) {
        super(contentView);
        init();
    }

    public ActionBarPopupWindow(View contentView, int width, int height, boolean focusable) {
        super(contentView, width, height, focusable);
        init();
    }

    public ActionBarPopupWindow(View contentView, int width, int height) {
        super(contentView, width, height);
        init();
    }

    public void setAnimationEnabled(boolean value) {
        animationEnabled = value;
    }

    // [NEWS-PREVIEW] kept, so another interceptor can run before it (PopupWindow has no getter)
    private View.OnTouchListener touchInterceptor;

    @Override
    public void setTouchInterceptor(View.OnTouchListener l) {
        touchInterceptor = l;
        super.setTouchInterceptor(l);
    }

    public View.OnTouchListener getTouchInterceptor() {
        return touchInterceptor;
    }

    @SuppressWarnings("PrivateAPI")
    public void setLayoutInScreen(boolean value) {
        try {
            if (layoutInScreenMethod == null) {
                layoutInScreenMethod = PopupWindow.class.getDeclaredMethod("setLayoutInScreenEnabled", boolean.class);
                layoutInScreenMethod.setAccessible(true);
            }
            layoutInScreenMethod.invoke(this, true);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void init() {
        View contentView = getContentView();
        if (app.exteraless.features.BuiltInFeatures.expressiveSettings()
                && (contentView instanceof ActionBarPopupWindowLayout || contentView instanceof ChatScrimPopupContainerLayout)) {
            setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        if (contentView instanceof ActionBarPopupWindowLayout && ((ActionBarPopupWindowLayout) contentView).getSwipeBack() != null) {
            setTouchInterceptor((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    Drawable backgroundDrawable = ((ActionBarPopupWindowLayout) contentView).getBackgroundDrawable();
                    AndroidUtilities.rectTmp.set(backgroundDrawable.getBounds());
                    AndroidUtilities.rectTmp.offset(contentView.getX(), contentView.getY());
                    if (!AndroidUtilities.rectTmp.contains(e.getX(), e.getY())) {
                        dismiss();
                        return true;
                    }
                }
                return false;
            });
        }
        if (superListenerField != null) {
            try {
                mSuperScrollListener = (ViewTreeObserver.OnScrollChangedListener) superListenerField.get(this);
                superListenerField.set(this, NOP);
            } catch (Exception e) {
                mSuperScrollListener = null;
            }
        }
    }

    public void setDismissAnimationDuration(int value) {
        dismissAnimationDuration = value;
    }

    private void unregisterListener() {
        if (mSuperScrollListener != null && mViewTreeObserver != null) {
            if (mViewTreeObserver.isAlive()) {
                mViewTreeObserver.removeOnScrollChangedListener(mSuperScrollListener);
            }
            mViewTreeObserver = null;
        }
    }

    private void registerListener(View anchor) {
        if (mSuperScrollListener != null) {
            ViewTreeObserver vto = (anchor.getWindowToken() != null) ? anchor.getViewTreeObserver() : null;
            if (vto != mViewTreeObserver) {
                if (mViewTreeObserver != null && mViewTreeObserver.isAlive()) {
                    mViewTreeObserver.removeOnScrollChangedListener(mSuperScrollListener);
                }
                if ((mViewTreeObserver = vto) != null) {
                    vto.addOnScrollChangedListener(mSuperScrollListener);
                }
            }
        }
    }

    public void dimBehind() {
        dimBehind(0.2f);
    }

    public void dimBehind(float amount) {
        View container = getContentView().getRootView();
        Context context = getContentView().getContext();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) container.getLayoutParams();
        p.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        p.dimAmount = amount;
        wm.updateViewLayout(container, p);
    }

    public void setFocusableFlag(boolean enable) {
        View container = getContentView().getRootView();
        Context context = getContentView().getContext();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) container.getLayoutParams();

        if (p != null) {
            if (enable) {
                p.flags |= WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            } else {
                p.flags &= ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            }
            wm.updateViewLayout(container, p);
        }
    }

    private void dismissDim() {
        View container = getContentView().getRootView();
        Context context = getContentView().getContext();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);

        if (container.getLayoutParams() == null || !(container.getLayoutParams() instanceof WindowManager.LayoutParams)) {
            return;
        }
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) container.getLayoutParams();
        try {
            if ((p.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0) {
                p.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                p.dimAmount = 0.0f;
                wm.updateViewLayout(container, p);
            }
        } catch (Exception e) {

        }
    }

    @Override
    public void showAsDropDown(View anchor, int xoff, int yoff) {
        showAsDropDown(anchor, xoff, yoff, Gravity.TOP | Gravity.START);
    }

    @Override
    public void showAsDropDown(View anchor, int xoff, int yoff, int gravity) {
        try {
            if (!explicitRevealAnchor) revealAnchor = anchor;
            boolean reveal = canRevealFromAnchor();
            if (reveal) setAnimationStyle(0);
            super.showAsDropDown(anchor, xoff, yoff, gravity);
            replaceAnchorIfShowing();
            registerListener(anchor);
            if (reveal) startAnimation();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private boolean canRevealFromAnchor() {
        return animationEnabled && revealAnchor != null
                && (liquidHeaderEnabled ? MaterialMotion.enabled() : MaterialMotion.expressive())
                && findPopupLayout(getContentView()) != null;
    }

    public static AnimatorSet startAnimation(ActionBarPopupWindowLayout content) {
        content.startAnimationPending = true;
        content.setTranslationY(0);
        content.setAlpha(1.0f);
        content.setPivotX(content.getMeasuredWidth());
        content.setPivotY(0);
        final int count = content.getItemsCount();
        content.positions.clear();
        int visibleCount = 0;
        for (int a = 0; a < count; a++) {
            View child = content.getItemAt(a);
            if (child instanceof GapView) {
                continue;
            }
            child.setAlpha(0.0f);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }
            content.positions.put(child, visibleCount);
            visibleCount++;
        }
        if (content.shownFromBottom) {
            content.lastStartedChild = count - 1;
        } else {
            content.lastStartedChild = 0;
        }
        float finalScaleY = 1f;
        if (content.getSwipeBack() != null) {
            content.getSwipeBack().invalidateTransforms();
            finalScaleY = content.backScaleY;
        }
        AnimatorSet windowAnimatorSet = new AnimatorSet();
        ValueAnimator childtranslations = ValueAnimator.ofFloat(0, 1);
        childtranslations.addUpdateListener(anm -> {
            final int count2 = content.getItemsCount();
            final float t = (float) anm.getAnimatedValue();
            for (int a = 0; a < count2; a++) {
                View child = content.getItemAt(a);
                if (child instanceof GapView) {
                    continue;
                }
                float at = AndroidUtilities.cascade(t, content.shownFromBottom ? count2 - 1 - a : a, count2, 4);
                child.setTranslationY((1f - at) * dp(-6));
                child.setAlpha(at * (child.isEnabled() ? 1f : 0.5f));
            }
        });
        content.updateAnimation = false;
        content.clipChildren = true;
        windowAnimatorSet.playTogether(
                ObjectAnimator.ofFloat(content, "backScaleY", 0.0f, finalScaleY),
                ObjectAnimator.ofInt(content, "backAlpha", 0, 255),
                childtranslations
        );
        windowAnimatorSet.setDuration(150 + 16 * visibleCount);
        windowAnimatorSet.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                content.startAnimationPending = false;
                int count = content.getItemsCount();
                for (int a = 0; a < count; a++) {
                    View child = content.getItemAt(a);
                    if (child instanceof GapView) {
                        continue;
                    }
                    child.setTranslationY(0);
                    child.setAlpha(child.isEnabled() ? 1f : 0.5f);
                }
            }
        });
        windowAnimatorSet.start();
        return windowAnimatorSet;
    }

    public void startAnimation() {
        startAnimation(false);
    }

    public void setAnchorSizedReveal(boolean enabled) {
        anchorSizedReveal = enabled;
    }

    public void setRevealAnchor(View anchor) {
        revealAnchor = anchor;
        explicitRevealAnchor = anchor != null;
    }

    static float anchorPivot(float anchorCenter, float transformedOrigin, float currentPivot, float scale) {
        float origin = transformedOrigin - currentPivot * (1f - scale);
        return anchorCenter - origin;
    }

    private float anchorScale(ViewGroup group, boolean horizontal) {
        if (!anchorSizedReveal || revealAnchor == null) return .2f;
        int available = horizontal ? group.getWidth() : group.getHeight();
        if (available == 0) available = horizontal ? group.getMeasuredWidth() : group.getMeasuredHeight();
        float anchorSize = horizontal ? revealAnchor.getWidth() * revealAnchor.getScaleX()
                : revealAnchor.getHeight() * revealAnchor.getScaleY();
        return Math.max(.02f, Math.min(.98f, anchorSize / Math.max(1, available)));
    }

    static float anchorBoundsPivot(float anchorStart, float transformedOrigin, float currentPivot,
                                  float currentScale, float targetScale) {
        float origin = transformedOrigin - currentPivot * (1f - currentScale);
        return (anchorStart - origin) / (1f - targetScale);
    }

    private void updateRevealPivot(ViewGroup group, ActionBarPopupWindowLayout content) {
        View anchor = revealAnchor;
        if (anchor == null || !anchor.isAttachedToWindow() || !group.isAttachedToWindow() || group.getWidth() == 0) {
            group.setPivotX(org.telegram.messenger.LocaleController.isRTL ? 0f : group.getMeasuredWidth());
            group.setPivotY(content != null && content.shownFromBottom ? group.getMeasuredHeight() : 0f);
            return;
        }
        int[] anchorLocation = new int[2];
        int[] popupLocation = new int[2];
        anchor.getLocationOnScreen(anchorLocation);
        group.getLocationOnScreen(popupLocation);
        float anchorX = anchorLocation[0] + anchor.getWidth() * anchor.getScaleX() * .5f;
        float anchorY = anchorLocation[1] + anchor.getHeight() * anchor.getScaleY() * .5f;
        float x = anchorSizedReveal
                ? anchorBoundsPivot(anchorLocation[0], popupLocation[0], group.getPivotX(), group.getScaleX(), anchorScale(group, true))
                : anchorPivot(anchorX, popupLocation[0], group.getPivotX(), group.getScaleX());
        float y = anchorSizedReveal
                ? anchorBoundsPivot(anchorLocation[1], popupLocation[1], group.getPivotY(), group.getScaleY(), anchorScale(group, false))
                : anchorPivot(anchorY, popupLocation[1], group.getPivotY(), group.getScaleY());
        group.setPivotX(x);
        group.setPivotY(y);
    }

    private void startExpressiveHeaderReveal(ViewGroup group, ActionBarPopupWindowLayout content) {
        expressiveHeaderReveal = true;
        final boolean wasUpdating = content.updateAnimation;
        content.updateAnimation = false;
        content.startAnimationPending = true;
        if (content.getSwipeBack() != null) {
            content.getSwipeBack().invalidateTransforms();
        } else {
            content.setBackScaleY(1f);
        }
        content.setBackAlpha(255);
        content.setTranslationY(0);
        content.setAlpha(1f);
        for (int i = 0; i < content.getItemsCount(); i++) {
            View child = content.getItemAt(i);
            if (child instanceof GapView) continue;
            child.setTranslationY(0f);
            child.setAlpha(child.isEnabled() ? 1f : .5f);
        }

        updateRevealPivot(group, content);
        group.setScaleX(anchorScale(group, true));
        group.setScaleY(anchorScale(group, false));
        group.setAlpha(0f);
        AnimatorSet reveal = new AnimatorSet();
        windowAnimatorSet = reveal;
        // PopupWindow may not have its final screen position until its first layout.
        group.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                group.getViewTreeObserver().removeOnPreDrawListener(this);
                if (windowAnimatorSet == reveal) {
                    updateRevealPivot(group, content);
                }
                return true;
            }
        });
        ObjectAnimator revealX = ObjectAnimator.ofFloat(group, View.SCALE_X, 1f);
        ObjectAnimator revealY = ObjectAnimator.ofFloat(group, View.SCALE_Y, 1f);
        if (anchorSizedReveal) {
            revealX.addUpdateListener(animation -> group.invalidate());
            revealY.addUpdateListener(animation -> group.invalidate());
        }
        reveal.playTogether(revealX, revealY, ObjectAnimator.ofFloat(group, View.ALPHA, 1f));
        reveal.setDuration(240);
        reveal.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EmphasizedDecelerate);
        reveal.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (windowAnimatorSet == reveal) windowAnimatorSet = null;
                content.startAnimationPending = false;
                content.updateAnimation = wasUpdating;
                if (!cancelled) {
                    group.setScaleX(1f);
                    group.setScaleY(1f);
                    group.setAlpha(1f);
                    for (int i = 0; i < content.getItemsCount(); i++) {
                        View child = content.getItemAt(i);
                        if (child instanceof ActionBarMenuSubItem item && child.getVisibility() == View.VISIBLE) {
                            item.onItemShown();
                        }
                    }
                }
            }
        });
        reveal.start();
    }

    private void startLiquidHeaderReveal(ViewGroup group, ActionBarPopupWindowLayout content) {
        liquidHeaderReveal = true;
        liquidMotion.beginOpen();
        final boolean wasUpdating = liquidWasUpdating = content.updateAnimation;
        content.updateAnimation = false;
        content.startAnimationPending = true;
        if (content.getSwipeBack() != null) content.getSwipeBack().invalidateTransforms();
        else content.setBackScaleY(1f);
        content.setBackAlpha(255);
        content.setTranslationY(0f);
        content.setAlpha(1f);
        group.setScaleX(1f);
        group.setScaleY(1f);
        group.setAlpha(1f);
        for (int i = 0; i < content.getItemsCount(); i++) {
            View child = content.getItemAt(i);
            if (child instanceof GapView) continue;
            child.setTranslationY(0f);
            child.setAlpha(child.isEnabled() ? 1f : .5f);
        }
        content.liquidMorph = new ActionBarPopupWindowLayout.LiquidMorph(revealAnchor, liquidMotion);
        content.updateHeaderCascade(liquidMotion);
        ValueAnimator progress = ValueAnimator.ofFloat(0f, LiquidMenuGeometry.OPEN_MS);
        progress.addUpdateListener(animation -> {
            liquidMotion.sample((float) animation.getAnimatedValue());
            content.updateHeaderCascade(liquidMotion);
            content.invalidate();
        });
        AnimatorSet reveal = new AnimatorSet();
        windowAnimatorSet = reveal;
        reveal.playTogether(progress);
        // Exact exteraGram timing: Android ValueAnimator applies system duration scale.
        reveal.setDuration(LiquidMenuGeometry.OPEN_MS);
        reveal.setInterpolator(new android.view.animation.LinearInterpolator());
        reveal.addListener(new AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (windowAnimatorSet == reveal) windowAnimatorSet = null;
                content.startAnimationPending = false;
                content.updateAnimation = wasUpdating;
                if (!cancelled) {
                    content.resetHeaderCascade();
                    content.liquidMorph = null;
                    content.invalidate();
                    for (int i = 0; i < content.getItemsCount(); i++) {
                        View child = content.getItemAt(i);
                        if (child instanceof ActionBarMenuSubItem item && child.getVisibility() == View.VISIBLE) item.onItemShown();
                    }
                }
            }
        });
        // PopupWindow can be placed and measured a few frames after show().
        // Starting its clock before that made the first visible frame jump.
        group.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                group.getViewTreeObserver().removeOnPreDrawListener(this);
                if (windowAnimatorSet == reveal && isShowing()) reveal.start();
                return true;
            }
        });
    }

    /** Identical outline for native popup windows and in-fragment header overlays. */
    static void traceLiquidOutline(Path outline, float[] bounds, float[] radii, LiquidMenuGeometry.Motion motion, RectF start, RectF end) {
        float endRadius = Math.min(dp(MENU_CORNER_DP), Math.min(end.width(), end.height()) * .5f);
        LiquidMenuGeometry.outline(motion, start.left, start.top, start.right, start.bottom,
                end.left, end.top, end.right, end.bottom, endRadius, bounds);
        for (int i = 0; i < 4; i++) radii[i * 2] = radii[i * 2 + 1] = bounds[4 + i];
        outline.rewind();
        outline.addRoundRect(bounds[0], bounds[1], bounds[2], bounds[3], radii, Path.Direction.CW);
    }

    static int liquidMenuColor(ActionBarPopupWindowLayout content, Theme.ResourcesProvider resourcesProvider) {
        int base = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider) | 0xff000000;
        return content.hasExpressiveActions() ? app.exteraless.settingslist.ExpressiveStyle.mix(base,
                Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider), .10f) | 0xff000000 : base;
    }

    public static ActionBarPopupWindowLayout findPopupLayout(View view) {
        if (view instanceof ActionBarPopupWindowLayout layout) return layout;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                ActionBarPopupWindowLayout layout = findPopupLayout(group.getChildAt(i));
                if (layout != null) return layout;
            }
        }
        return null;
    }

    public void startAnimation(boolean fromStickersAlert) {
        if (animationEnabled) {
            if (windowAnimatorSet != null) {
                return;
            }
            expressiveHeaderReveal = false;
            liquidHeaderReveal = false;

            ViewGroup viewGroup = (ViewGroup) getContentView();
            ActionBarPopupWindowLayout content = findPopupLayout(viewGroup);
            if (content == null) return;
            content.startAnimationPending = true;
            if (!fromStickersAlert && MaterialMotion.enabled() && liquidHeaderEnabled && replaceRevealAnchor && revealAnchor != null
                    && content == viewGroup && (content.getSwipeBack() == null || content.getSwipeBack().transitionProgress == 0f)) {
                startLiquidHeaderReveal(viewGroup, content);
                return;
            }
            if (liquidHeaderEnabled && !MaterialMotion.enabled()) {
                content.startAnimationPending = false;
                content.resetHeaderCascade();
                return;
            }
            if (!fromStickersAlert && (MaterialMotion.expressive() || anchorSizedReveal && MaterialMotion.enabled())) {
                startExpressiveHeaderReveal(viewGroup, content);
                return;
            }
            content.setTranslationY(0);
            content.setAlpha(1.0f);
            content.setPivotX(content.getMeasuredWidth());
            content.setPivotY(0);
            int count = content.getItemsCount();
            if (count > 100) {
                int height = AndroidUtilities.displayMetrics.heightPixels;
                int item = content.getItemAt(0).getMeasuredHeight();
                if (item > 0) {
                    int maxItems = height / item;
                    if (count > maxItems) {
                        count = maxItems;
                    }
                }
            }
            content.positions.clear();
            int visibleCount = 0;
            for (int a = 0; a < count; a++) {
                View child = content.getItemAt(a);
                child.setAlpha(0.0f);
                if (child.getVisibility() != View.VISIBLE) {
                    continue;
                }
                content.positions.put(child, visibleCount);
                visibleCount++;
            }
            if (content.shownFromBottom) {
                content.lastStartedChild = count - 1;
            } else {
                content.lastStartedChild = 0;
            }
            float finalScaleY = 1f;
            if (content.getSwipeBack() != null) {
                content.getSwipeBack().invalidateTransforms();
                if (!fromStickersAlert) {
                    finalScaleY = content.backScaleY;
                }
            }
            windowAnimatorSet = new AnimatorSet();
            windowAnimatorSet.playTogether(
                    ObjectAnimator.ofFloat(content, "backScaleY", 0.0f, finalScaleY),
                    ObjectAnimator.ofInt(content, "backAlpha", 0, 255));
            windowAnimatorSet.setDuration(150 + 16 * visibleCount);
            windowAnimatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    windowAnimatorSet = null;
                    ViewGroup viewGroup = (ViewGroup) getContentView();
                    ActionBarPopupWindowLayout content = null;
                    if (viewGroup instanceof ActionBarPopupWindowLayout) {
                        content = (ActionBarPopupWindowLayout) viewGroup;
                        content.startAnimationPending = false;
                    } else {
                        for (int i = 0; i < viewGroup.getChildCount(); i++) {
                            if (viewGroup.getChildAt(i) instanceof ActionBarPopupWindowLayout) {
                                content = (ActionBarPopupWindowLayout) viewGroup.getChildAt(i);
                                content.startAnimationPending = false;
                            }
                        }
                    }
                    int count = content.getItemsCount();
                    for (int a = 0; a < count; a++) {
                        View child = content.getItemAt(a);
                        if (child instanceof GapView) {
                            continue;
                        }
                        child.setAlpha(child.isEnabled() ? 1f : 0.5f);
                    }
                }
            });
            windowAnimatorSet.start();
        }
    }

    @Override
    public void update(View anchor, int xoff, int yoff, int width, int height) {
        super.update(anchor, xoff, yoff, width, height);
        registerListener(anchor);
    }

    @Override
    public void update(View anchor, int width, int height) {
        super.update(anchor, width, height);
        registerListener(anchor);
    }

    @Override
    public void showAtLocation(View parent, int gravity, int x, int y) {
        boolean reveal = canRevealFromAnchor();
        if (reveal) setAnimationStyle(0);
        super.showAtLocation(parent, gravity, x, y);
        replaceAnchorIfShowing();
        unregisterListener();
        if (reveal) startAnimation();
    }

    @Override
    public void dismiss() {
        dismiss(true);
    }

    private void clearLiquidMorph() {
        if (!liquidHeaderReveal) return;
        ActionBarPopupWindowLayout layout = findPopupLayout(getContentView());
        if (layout != null) {
            layout.liquidMorph = null;
            layout.startAnimationPending = false;
            layout.updateAnimation = liquidWasUpdating;
            layout.resetHeaderCascade();
            layout.invalidate();
        }
        liquidHeaderReveal = false;
        liquidMotion.sample(LiquidMenuGeometry.OPEN_MS);
    }

    public void setPauseNotifications(boolean value) {
        pauseNotifications = value;
    }

    public void dismiss(boolean animated) {
        if (liquidHeaderEnabled && !MaterialMotion.enabled()) animated = false;
        setFocusable(false);
        dismissDim();
        if (windowAnimatorSet != null) {
            if (animated && isClosingAnimated) {
                return;
            }
            windowAnimatorSet.cancel();
            windowAnimatorSet = null;
        }
        isClosingAnimated = false;
        if (animationEnabled && animated) {
            isClosingAnimated = true;
            ViewGroup viewGroup = (ViewGroup) getContentView();
            ActionBarPopupWindowLayout content = viewGroup instanceof ActionBarPopupWindowLayout
                    ? (ActionBarPopupWindowLayout) viewGroup : null;
            if (content == null) {
                for (int i = 0; i < viewGroup.getChildCount(); i++) {
                    if (viewGroup.getChildAt(i) instanceof ActionBarPopupWindowLayout layout) {
                        content = layout;
                        break;
                    }
                }
            }
            if (content != null) {
                if (content.itemAnimators != null && !content.itemAnimators.isEmpty()) {
                    for (int a = 0, N = content.itemAnimators.size(); a < N; a++) {
                        AnimatorSet animatorSet = content.itemAnimators.get(a);
                        animatorSet.removeAllListeners();
                        animatorSet.cancel();
                    }
                    content.itemAnimators.clear();
                }
            }
            // A nested panel may have changed the menu's geometry. Preserve its
            // existing dismissal instead of pulling an unrelated panel into the header.
            if (liquidHeaderReveal && (outEmptyTime > 0 || content == null
                    || content.getSwipeBack() != null && content.getSwipeBack().transitionProgress != 0f)) {
                clearLiquidMorph();
            }
            windowAnimatorSet = new AnimatorSet();
            if (outEmptyTime > 0) {
                windowAnimatorSet.playTogether(ValueAnimator.ofFloat(0, 1f));
                windowAnimatorSet.setDuration(outEmptyTime);
            } else if (liquidHeaderReveal && content != null) {
                final ActionBarPopupWindowLayout layout = content;
                liquidMotion.beginClose();
                layout.liquidMorph = new ActionBarPopupWindowLayout.LiquidMorph(revealAnchor, liquidMotion);
                ValueAnimator progress = ValueAnimator.ofFloat(0f, LiquidMenuGeometry.CLOSE_MS);
                progress.addUpdateListener(animation -> {
                    liquidMotion.sample((float) animation.getAnimatedValue());
                    layout.invalidate();
                });
                windowAnimatorSet.playTogether(progress);
                windowAnimatorSet.setDuration(LiquidMenuGeometry.CLOSE_MS);
                windowAnimatorSet.setInterpolator(new android.view.animation.LinearInterpolator());
            } else if (scaleOut || expressiveHeaderReveal) {
                float target = expressiveHeaderReveal ? .55f : .8f;
                float targetX = anchorSizedReveal && expressiveHeaderReveal ? anchorScale(viewGroup, true) : target;
                float targetY = anchorSizedReveal && expressiveHeaderReveal ? anchorScale(viewGroup, false) : target;
                if (expressiveHeaderReveal) {
                    updateRevealPivot(viewGroup, content);
                }
                ObjectAnimator closeX = ObjectAnimator.ofFloat(viewGroup, View.SCALE_X, targetX);
                ObjectAnimator closeY = ObjectAnimator.ofFloat(viewGroup, View.SCALE_Y, targetY);
                if (anchorSizedReveal) {
                    closeX.addUpdateListener(animation -> viewGroup.invalidate());
                    closeY.addUpdateListener(animation -> viewGroup.invalidate());
                }
                windowAnimatorSet.playTogether(closeY, closeX, ObjectAnimator.ofFloat(viewGroup, View.ALPHA, 0.0f));
                windowAnimatorSet.setDuration(expressiveHeaderReveal ? 170 : dismissAnimationDuration);
                if (expressiveHeaderReveal) {
                    windowAnimatorSet.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_BOTH);
                }
            } else {
                windowAnimatorSet.playTogether(
                        ObjectAnimator.ofFloat(viewGroup, View.TRANSLATION_Y, viewGroup.getTranslationY() + dp((content != null && content.shownFromBottom) ? 5 : -5)),
                        ObjectAnimator.ofFloat(viewGroup, View.ALPHA, 0.0f));
                windowAnimatorSet.setDuration(dismissAnimationDuration);
            }

            windowAnimatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    windowAnimatorSet = null;
                    isClosingAnimated = false;
                    setFocusable(false);
                    // A dismissal callback can immediately reopen the same menu layout.
                    // Clear this window's animation before handing control to that callback.
                    clearLiquidMorph();
                    try {
                        ActionBarPopupWindow.super.dismiss();
                    } catch (Exception ignore) {

                    }
                    if (expressiveHeaderReveal) {
                        viewGroup.setScaleX(1f);
                        viewGroup.setScaleY(1f);
                        viewGroup.setAlpha(1f);
                    }
                    unregisterListener();
                    if (pauseNotifications) {
                        notificationsLocker.unlock();
                    }
                }
            });
            if (pauseNotifications) {
                notificationsLocker.lock();
            }
            windowAnimatorSet.start();
        } else {
            clearLiquidMorph();
            try {
                super.dismiss();
            } catch (Exception ignore) {

            }
            unregisterListener();
        }
    }

    public void setEmptyOutAnimation(long time) {
        outEmptyTime = time;
    }

    public interface onSizeChangedListener {
        void onSizeChanged();
    }

    /** Additional popup content that provides its own expressive surface. */
    public interface ExpressiveMenuContent {
        boolean hasExpressiveMenuSurface();
    }

    public static class GapView extends FrameLayout {

        Drawable shadowDrawable;
        // По умолчанию true, т.е. как было
        boolean dividerVisible = true;

        public GapView(Context context, Theme.ResourcesProvider resourcesProvider) {
            this(context, resourcesProvider, Theme.key_actionBarDefaultSubmenuSeparator);
        }

        public GapView(Context context, int color, int shadowColor) {
            super(context);
            this.shadowDrawable = Theme.getThemedDrawable(getContext(), R.drawable.greydivider, shadowColor);
            setBackgroundColor(color);
        }

        public GapView(Context context, Theme.ResourcesProvider resourcesProvider, int colorKey) {
            this(context, resolveGapColor(resourcesProvider, colorKey), Theme.getColor(Theme.key_windowBackgroundGrayShadow, resourcesProvider));
        }

        private static int resolveGapColor(Theme.ResourcesProvider resourcesProvider, int colorKey) {
            final int color = Theme.getColor(colorKey, resourcesProvider);
            if (colorKey == Theme.key_actionBarDefaultSubmenuSeparator) {
                final int bg = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider);
                if (color == bg || Color.alpha(color) == 0) {
                    return Theme.blendOver(bg, Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, resourcesProvider), 0.06f));
                }
            }
            return color;
        }

        public void setColor(int color) {
            setBackgroundColor(color);
        }

        /** На стекле разделитель гасится. */
        public void setDividerVisible(boolean dividerVisible) {
            this.dividerVisible = dividerVisible;
            invalidate();
        }

        @Override
        public void draw(Canvas canvas) {
            View page = this;
            android.view.ViewParent parent = getParent();
            while (parent instanceof View view) {
                if (view instanceof PopupSwipeBackLayout swipeBack) {
                    if (swipeBack.isSegmentedPage(page)) return;
                    break;
                }
                page = view;
                parent = view.getParent();
            }
            super.draw(canvas);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (dividerVisible && shadowDrawable != null) {
                shadowDrawable.setBounds(0, 0, getWidth(), getHeight());
                shadowDrawable.draw(canvas);
            }
        }
    }
}
