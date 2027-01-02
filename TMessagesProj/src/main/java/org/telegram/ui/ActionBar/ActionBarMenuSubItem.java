package org.telegram.ui.ActionBar;

import org.telegram.messenger.AndroidUtilities;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.Components.AnimatedEmojiSpan;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.CheckBox2;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RLottieImageView;

import java.util.HashSet;

public class ActionBarMenuSubItem extends FrameLayout implements Theme.Colorable {
    // Shared start columns for message-menu action rows and their metadata rows.
    public static final int MENU_ICON_INSET_DP = 18;
    public static final int MENU_LABEL_GAP_DP = 43;
    public static final int MENU_LABEL_INSET_DP = MENU_ICON_INSET_DP + MENU_LABEL_GAP_DP;


    public AnimatedEmojiSpan.TextViewEmojis textView;
    public TextView subtextView;
    public RLottieImageView imageView;
    public boolean checkViewLeft;
    public CheckBox2 checkView;
    private ImageView rightIcon;
    private BackupImageView backupImageView;

    private int textColor;
    private int iconColor;
    private PorterDuff.Mode iconColorMode;
    private int selectorColor;

    // theme keys the current colors came from (-1: custom color set by caller) and the colors they produced
    private int textColorKey = Theme.key_actionBarDefaultSubmenuItem, iconColorKey = Theme.key_actionBarDefaultSubmenuItemIcon, selectorColorKey = Theme.key_dialogButtonSelector;
    private int themedTextColor, themedIconColor, themedSelectorColor;
    private boolean iconColorSet; // imageView filter mode is SRC_IN until setIconColor applies one
    private android.graphics.ColorFilter appliedIconFilter;
    private Drawable appliedSelectorBackground;
    private boolean expressivePopupItem;
    private int connectedPopupTop = -1, connectedPopupBottom = -1;
    private boolean connectedPopupDestructive;
    private boolean expressiveWrappedLabel;
    private int expressiveSurfaceColor;
    private android.graphics.Typeface originalPopupTypeface;

    int selectorRad = 12;
    boolean top;
    boolean bottom;

    private int itemHeight = 48;
    protected final Theme.ResourcesProvider resourcesProvider;
    private boolean previewDivider;

    @Override
    public boolean performClick() {
        if (hasOnClickListeners()) app.exteraless.appearance.TapFeedback.perform(this);
        return super.performClick();
    }

    public void setPreviewDivider(boolean enabled) {
        previewDivider = enabled;
        invalidate();
    }

    @Override protected void dispatchDraw(android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        if (previewDivider) {
            canvas.drawRect(dp(16), getHeight() - 1, getWidth() - dp(16), getHeight(), Theme.dividerPaint);
        }
    }
    public Runnable openSwipeBackLayout;

    public ActionBarMenuSubItem(Context context, boolean top, boolean bottom) {
        this(context, false, top, bottom);
    }

    public ActionBarMenuSubItem(Context context, boolean needCheck, boolean top, boolean bottom) {
        this(context, needCheck ? 1 : 0, top, bottom, null);
    }

    public ActionBarMenuSubItem(Context context, boolean top, boolean bottom, Theme.ResourcesProvider resourcesProvider) {
        this(context, 0, top, bottom, resourcesProvider);
    }

    public ActionBarMenuSubItem(Context context, boolean needCheck, boolean top, boolean bottom, Theme.ResourcesProvider resourcesProvider) {
        this(context, needCheck ? 1 : 0, top, bottom, resourcesProvider);
    }

    public ActionBarMenuSubItem(Context context, int needCheck, boolean top, boolean bottom, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider = Theme.getWindowsProvider(resourcesProvider);

        this.top = top;
        this.bottom = bottom;

        textColor = getThemedColor(Theme.key_actionBarDefaultSubmenuItem);
        iconColor = getThemedColor(Theme.key_actionBarDefaultSubmenuItemIcon);
        iconColorMode = PorterDuff.Mode.MULTIPLY;
        selectorColor = getThemedColor(Theme.key_dialogButtonSelector);
        themedTextColor = textColor;
        themedIconColor = iconColor;
        themedSelectorColor = selectorColor;

        updateBackground();
        setPadding(dp(MENU_ICON_INSET_DP), 0, dp(MENU_ICON_INSET_DP), 0);

        imageView = new RLottieImageView(context);
        imageView.setScaleType(ImageView.ScaleType.CENTER);
        imageView.setColorFilter(appliedIconFilter = new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
        addView(imageView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 40, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT)));

        textView = new AnimatedEmojiSpan.TextViewEmojis(context);
        textView.setTypeface(AndroidUtilities.regular());
        textView.setLines(1);
        textView.setSingleLine(true);
        textView.setGravity(Gravity.LEFT);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        textView.setTextColor(textColor);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        addView(textView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL));

        checkViewLeft = LocaleController.isRTL;
        makeCheckView(needCheck);
    }

    public void makeCheckView(int needCheck) {
        if (needCheck > 0) {
            checkView = new CheckBox2(getContext(), 26, resourcesProvider);
            checkView.setDrawUnchecked(false);
            checkView.setColor(-1, -1, Theme.key_actionBarDefaultSubmenuItem);
            checkView.setDrawBackgroundAsArc(-1);
            if (needCheck == 1) {
                checkViewLeft = !LocaleController.isRTL;
                addView(checkView, LayoutHelper.createFrame(26, LayoutHelper.MATCH_PARENT, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT)));
                textView.setPadding(!LocaleController.isRTL ? dp(34) : 0, 0, !LocaleController.isRTL ? 0 : dp(34), 0);
            } else {
                addView(checkView, LayoutHelper.createFrame(26, LayoutHelper.MATCH_PARENT, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT)));
                textView.setPadding(LocaleController.isRTL ? dp(34) : 0, 0, LocaleController.isRTL ? 0 : dp(34), 0);
            }
        }
    }

    public void setEmojiCacheType(int cacheType) {
        textView.setCacheType(cacheType);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int insets = edgeInsetTop + edgeInsetBottom;
        int height = dp(itemHeight) + insets;
        if (expressivePopupItem && rightIcon != null) {
            int reserve = rightIcon.getVisibility() == VISIBLE
                    ? Math.max(dp(24), rightIcon.getLayoutParams().width) + dp(8) : 0;
            reserveActionSpace(textView, reserve);
            if (subtextView != null) reserveActionSpace(subtextView, reserve);
        }
        super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        if (expressivePopupItem) {
            // Measure the label independently of the old fixed row height.
            int textHeight = unconstrainedTextHeight(textView);
            if (subtextView != null && subtextView.getVisibility() == VISIBLE) {
                textHeight += unconstrainedTextHeight(subtextView) + dp(2);
            }
            height = Math.max(height, textHeight + dp(12) + insets);
        } else if (expandIfMultiline && textView.getLayout() != null && textView.getLayout().getLineCount() > 1) {
            height = dp(itemHeight + 8) + insets;
        }
        if (height != getMeasuredHeight()) {
            super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        }
    }

    private void reserveActionSpace(TextView label, int reserve) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) label.getLayoutParams();
        if (LocaleController.isRTL) params.leftMargin = reserve;
        else params.rightMargin = reserve;
    }

    private int unconstrainedTextHeight(TextView label) {
        label.measure(MeasureSpec.makeMeasureSpec(label.getMeasuredWidth(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return label.getMeasuredHeight();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (expressivePopupItem && subtextView != null && subtextView.getVisibility() == VISIBLE) {
            int textHeight = textView.getMeasuredHeight();
            int subtextHeight = subtextView.getMeasuredHeight();
            int y = (getHeight() - textHeight - subtextHeight - dp(2)) / 2;
            textView.layout(textView.getLeft(), y, textView.getRight(), y + textHeight);
            y += textHeight + dp(2);
            subtextView.layout(subtextView.getLeft(), y, subtextView.getRight(), y + subtextHeight);
        }
    }

    /** Only the avatar chat preview uses these self-contained action tiles. */
    void configureBottomPreviewTile(boolean primary, boolean destructive, boolean compact) {
        app.exteraless.settingslist.ExpressiveStyle colors = new app.exteraless.settingslist.ExpressiveStyle(resourcesProvider);
        int fill = primary ? colors.primary : app.exteraless.settingslist.ExpressiveStyle.mix(
                colors.surface, destructive ? getThemedColor(Theme.key_text_RedRegular) : colors.primary,
                destructive ? .20f : .10f);
        int ink = app.exteraless.settingslist.ExpressiveStyle.ink(fill);
        if (destructive) {
            final int red = getThemedColor(Theme.key_text_RedRegular);
            if (ColorUtils.calculateContrast(red | 0xff000000, fill | 0xff000000) >= 4.5) ink = red;
        }
        setTextColor(ink);
        setIconColor(ink);
        setBackground(app.exteraless.appearance.PressMorph.Surface.flat(this, fill, ink, 13,
                primary || destructive ? 40 : 22));
        setStateListAnimator(null);
        setMinimumWidth(0);
        textView.setTypeface(AndroidUtilities.bold());
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        textView.setSingleLine(false);
        textView.setMaxLines(3);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        textView.setPadding(0, 0, 0, 0);
        final float fontScale = Math.max(1f, getResources().getConfiguration().fontScale);
        if (compact) {
            setPadding(dp(14), dp(8), dp(14), dp(8));
            imageView.setLayoutParams(LayoutHelper.createFrame(28, 28, Gravity.TOP | Gravity.START));
            textView.setGravity(Gravity.TOP | Gravity.START);
            textView.setLayoutParams(LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.START, 0, 30, 0, 0));
            setItemHeight(46 + Math.round(48 * fontScale));
        } else {
            setPadding(dp(16), dp(4), dp(16), dp(4));
            imageView.setLayoutParams(LayoutHelper.createFrame(32, 40, Gravity.CENTER_VERTICAL | Gravity.START));
            textView.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            FrameLayout.LayoutParams label = new FrameLayout.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.START);
            label.setMarginStart(dp(44));
            textView.setLayoutParams(label);
            textView.setMaxLines(2);
            setItemHeight(Math.max(52, 16 + Math.round(36 * fontScale)));
        }
        setContentDescription(textView.getText());
    }

    private int edgeInsetTop, edgeInsetBottom;

    /**
     * A row at the top or bottom edge of a menu grows by these and is padded by them: its ripple reaches the menu's
     * edge, its content stays where it was.
     */
    public void setEdgeInsets(int top, int bottom) {
        if (edgeInsetTop == top && edgeInsetBottom == bottom) {
            return;
        }
        final int paddingTop = getPaddingTop() - edgeInsetTop;
        final int paddingBottom = getPaddingBottom() - edgeInsetBottom;
        edgeInsetTop = top;
        edgeInsetBottom = bottom;
        super.setPadding(getPaddingLeft(), paddingTop + top, getPaddingRight(), paddingBottom + bottom);
        requestLayout();
    }

    @Override
    public void setPadding(int left, int top, int right, int bottom) {
        super.setPadding(left, top + edgeInsetTop, right, bottom + edgeInsetBottom);
    }

    public void setItemHeight(int itemHeight) {
        this.itemHeight = itemHeight;
    }

    public void setChecked(boolean checked) {
        if (checkView == null) {
            return;
        }
        checkView.setChecked(checked, true);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setEnabled(isEnabled());
        if (checkView != null && checkView.isChecked()) {
            info.setCheckable(true);
            info.setChecked(checkView.isChecked());
            info.setClassName("android.widget.CheckBox");
        }
    }

    public void setCheckColor(int colorKey) {
        checkView.setColor(-1, -1, colorKey);
    }

    public void setRightIcon(int icon) {
        setRightIcon(icon, null);
    }

    public void setRightIcon(int icon, OnClickListener listener) {
        if (rightIcon == null) {
            rightIcon = new ImageView(getContext());
            rightIcon.setScaleType(ImageView.ScaleType.CENTER);
            rightIcon.setColorFilter(iconColor, PorterDuff.Mode.MULTIPLY);
            if (LocaleController.isRTL) {
                rightIcon.setScaleX(-1);
            }
            addView(rightIcon, LayoutHelper.createFrame(24, LayoutHelper.MATCH_PARENT, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT)));
        }
        FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) textView.getLayoutParams();
        if (LocaleController.isRTL) {
            layoutParams.leftMargin = rightIcon != null ? dp(32) : 0;
        } else {
            layoutParams.rightMargin = rightIcon != null ? dp(32) : 0;
        }
        textView.setLayoutParams(layoutParams);
        setPadding(dp(LocaleController.isRTL ? listener != null ? 0 : 8 : 18), 0, dp(LocaleController.isRTL ? 18 : listener != null ? 0 : 8), 0);
        if (icon == 0) {
            if (LocaleController.isRTL) layoutParams.leftMargin = 0;
            else layoutParams.rightMargin = 0;
            rightIcon.setVisibility(View.GONE);
        } else {
            rightIcon.setVisibility(View.VISIBLE);
            rightIcon.setImageResource(icon);
            if (listener != null) {
                rightIcon.getLayoutParams().width = dp(40);
                rightIcon.setOnClickListener(listener);
                rightIcon.setBackground(Theme.createRadSelectorDrawable(selectorColor, 6, 0, 0, 6));
            }
        }
    }

    public void setTextAndIcon(CharSequence text, int icon) {
        setTextAndIcon(text, icon, null);
    }

    boolean expandIfMultiline;

    public void setMultiline() {
        setMultiline(true);
    }

    public void setMultiline(boolean changeSize) {
        textView.setLines(2);
        if (changeSize) {
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        } else {
            expandIfMultiline = true;
        }
        textView.setSingleLine(false);
        textView.setGravity(Gravity.CENTER_VERTICAL);
    }

    public void setTextAndIcon(CharSequence text, int icon, Drawable iconDrawable) {
        textView.setText(text);
        if (icon != 0 || iconDrawable != null || checkView != null) {
            if (iconDrawable != null) {
                iconResId = 0;
                imageView.setImageDrawable(iconDrawable);
            } else {
                iconResId = icon;
                imageView.setImageResource(icon);
            }
            imageView.setVisibility(VISIBLE);
            textView.setPadding(checkViewLeft ? (checkView != null ? dp(MENU_LABEL_GAP_DP) : 0) : dp(icon != 0 || iconDrawable != null ? MENU_LABEL_GAP_DP : 0), 0, checkViewLeft ? dp(icon != 0 || iconDrawable != null ? MENU_LABEL_GAP_DP : 0) : (checkView != null ? dp(MENU_LABEL_GAP_DP) : 0), 0);
        } else {
            iconResId = 0;
            imageView.setVisibility(INVISIBLE);
            textView.setPadding(0, 0, 0, 0);
        }
    }

    public void setTextAndIcon(CharSequence text, ImageLocation imageLocation, String imageFilter, Drawable thumb, Object parentObject) {
        textView.setText(text);
        textView.setPadding(checkViewLeft ? (checkView != null ? dp(MENU_LABEL_GAP_DP) : 0) : dp(MENU_LABEL_GAP_DP), 0, checkViewLeft ? dp(MENU_LABEL_GAP_DP) : (checkView != null ? dp(MENU_LABEL_GAP_DP) : 0), 0);
        if (backupImageView == null) {
            backupImageView = new BackupImageView(getContext());
            backupImageView.setRoundRadius(dp(5));
            addView(backupImageView, LayoutHelper.createFrame(28, 28, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT)));
        }
        imageView.setVisibility(INVISIBLE);
        backupImageView.setImage(imageLocation, imageFilter, thumb, parentObject);
    }


    public void setIconColorImage(int iconColor) {
        if (backupImageView != null) {
            backupImageView.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
        }
    }

    public void setImageSize(int widthDp, int heightDp) {
        if (backupImageView != null) {
            backupImageView.setLayoutParams(LayoutHelper.createFrame(widthDp, heightDp, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT)));
        }
    }


    public ActionBarMenuSubItem setColors(int textColor, int iconColor) {
        setTextColor(textColor);
        setIconColor(iconColor);
        return this;
    }

    /** same as setColors(getThemedColor(textKey), getThemedColor(iconKey)), but follows theme changes */
    public ActionBarMenuSubItem setColorKeys(int textKey, int iconKey) {
        setColors(getThemedColor(textKey), getThemedColor(iconKey));
        textColorKey = textKey;
        iconColorKey = iconKey;
        themedTextColor = textColor;
        themedIconColor = iconColor;
        return this;
    }

    public void setTextColor(int textColor) {
        if (this.textColor != textColor) {
            textView.setTextColor(this.textColor = textColor);
        }
    }

    public void setIconColor(int iconColor) {
        setIconColor(iconColor, PorterDuff.Mode.SRC_IN);
    }

    public void setIconColor(int iconColor, PorterDuff.Mode mode) {
        if (this.iconColor != iconColor || this.iconColorMode != mode) {
            imageView.setColorFilter(appliedIconFilter = new PorterDuffColorFilter(this.iconColor = iconColor, this.iconColorMode = mode));
            iconColorSet = true;
        }
    }

    private ValueAnimator enabledAnimator;
    private boolean enabled;
    public void setEnabledByColor(boolean enabled, int colorDisabled, int colorEnabled) {
        if (enabledAnimator != null) {
            enabledAnimator.cancel();
        }
        enabledAnimator = ValueAnimator.ofFloat(this.enabled ? 1.0f : 0.0f, enabled ? 1.0f : 0.0f);
        this.enabled = enabled;
        enabledAnimator.addUpdateListener(anm -> {
            final float t = (float) anm.getAnimatedValue();
            setTextColor(ColorUtils.blendARGB(colorDisabled, colorEnabled, t));
            setIconColor(ColorUtils.blendARGB(colorDisabled, colorEnabled, t));
        });
        enabledAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                final float t = enabled ? 1.0f : 0.0f;
                setTextColor(ColorUtils.blendARGB(colorDisabled, colorEnabled, t));
                setIconColor(ColorUtils.blendARGB(colorDisabled, colorEnabled, t));
            }
        });
        enabledAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        enabledAnimator.start();
    }

    public void setEnabledByColor(boolean enabled, int textColorDisabled, int iconColorDisabled, int colorEnabled) {
        if (enabledAnimator != null) {
            enabledAnimator.cancel();
        }
        enabledAnimator = ValueAnimator.ofFloat(this.enabled ? 1.0f : 0.0f, enabled ? 1.0f : 0.0f);
        this.enabled = enabled;
        enabledAnimator.addUpdateListener(anm -> {
            final float t = (float) anm.getAnimatedValue();
            setTextColor(ColorUtils.blendARGB(textColorDisabled, colorEnabled, t));
            setIconColor(ColorUtils.blendARGB(iconColorDisabled, colorEnabled, t));
        });
        enabledAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                final float t = enabled ? 1.0f : 0.0f;
                setTextColor(ColorUtils.blendARGB(textColorDisabled, colorEnabled, t));
                setIconColor(ColorUtils.blendARGB(iconColorDisabled, colorEnabled, t));
            }
        });
        enabledAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        enabledAnimator.start();
    }

    private int iconResId;
    public int getIconResId() {
        return iconResId;
    }

    public void setIcon(int resId) {
        imageView.setImageResource(iconResId = resId);
    }

    public void setIcon(Drawable drawable) {
        iconResId = 0;
        imageView.setImageDrawable(drawable);
    }

    public void setAnimatedIcon(int resId) {
        iconResId = 0;
        imageView.setAnimation(resId, 24, 24);
    }

    public void onItemShown() {
        if (imageView.getAnimatedDrawable() != null) {
            imageView.getAnimatedDrawable().start();
        }
    }

    public void setVisibility(boolean visibility) {
        setVisibility(visibility ? View.VISIBLE : View.GONE);
    }

    public void setText(CharSequence text) {
        textView.setText(text);
    }

    public void setSubtextColor(int color) {
        if (subtextView != null) {
            // the caller owns the subtext color now: drop the default key binding
            ThemeBind.clear(subtextView);
            subtextView.setTextColor(color);
        }
    }

    public void setSubtext(CharSequence text) {
        if (subtextView == null) {
            subtextView = new TextView(getContext());
            subtextView.setLines(1);
            subtextView.setSingleLine(true);
            subtextView.setGravity(Gravity.LEFT);
            subtextView.setEllipsize(TextUtils.TruncateAt.END);
            ThemeBind.textColor(subtextView, Theme.key_groupcreate_sectionText, resourcesProvider);
            subtextView.setVisibility(GONE);
            subtextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            subtextView.setPadding(LocaleController.isRTL ? 0 : dp(MENU_LABEL_GAP_DP), 0, LocaleController.isRTL ? dp(MENU_LABEL_GAP_DP) : 0, 0);
            addView(subtextView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL, 0, 10, 0, 0));
        }
        boolean visible = !TextUtils.isEmpty(text);
        boolean oldVisible = subtextView.getVisibility() == VISIBLE;
        if (visible != oldVisible) {
            subtextView.setVisibility(visible ? VISIBLE : GONE);
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) textView.getLayoutParams();
            layoutParams.bottomMargin = visible ? dp(10) : 0;
            textView.setLayoutParams(layoutParams);
        }
        subtextView.setText(text);
    }

    public TextView getSubtextView() {
        return subtextView;
    }

    public AnimatedEmojiSpan.TextViewEmojis getTextView() {
        return textView;
    }

    public ImageView getImageView() {
        return imageView;
    }

    private float selectorAlpha = 1f;

    /** same as setSelectorColor(Theme.multAlpha(getThemedColor(key), alpha)), but follows theme changes */
    public void setSelectorColorKey(int key, float alpha) {
        selectorAlpha = alpha;
        setSelectorColor(Theme.multAlpha(getThemedColor(key), alpha));
        selectorColorKey = key;
        themedSelectorColor = selectorColor;
    }

    public void setSelectorColor(int selectorColor) {
        if (this.selectorColor != selectorColor) {
            this.selectorColor = selectorColor;
            if (appliedSelectorBackground != null && getBackground() == appliedSelectorBackground) {
                if (appliedSelectorBackground instanceof app.exteraless.appearance.PressMorph.Surface morph) {
                    morph.setStateLayerColor(selectorColor);
                } else {
                    Theme.setSelectorDrawableColor(appliedSelectorBackground, selectorColor, true);
                }
            } else {
                updateBackground();
            }
        }
    }

    public void updateSelectorBackground(boolean top, boolean bottom) {
        if (this.top == top && this.bottom == bottom) {
            return;
        }
        this.top = top;
        this.bottom = bottom;
        updateBackground();
    }

    public void updateSelectorBackground(boolean top, boolean bottom, int selectorRad) {
        if (this.top == top && this.bottom == bottom && this.selectorRad == selectorRad) {
            return;
        }
        this.top = top;
        this.bottom = bottom;
        this.selectorRad = selectorRad;
        updateBackground();
    }

    /** Opt-in geometry for a group of ordinary actions with a separate destructive row. */
    void setConnectedPopupRow(boolean first, boolean last, boolean destructive) {
        connectedPopupTop = first ? ActionBarPopupWindow.MENU_CORNER_DP : 4;
        connectedPopupBottom = last ? ActionBarPopupWindow.MENU_CORNER_DP : 4;
        connectedPopupDestructive = destructive;
        setItemHeight(54);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        // ItemOptions measures before attaching to a window; size the wrapped rows before anchoring.
        if (expressivePopupItem) updateBackground();
        else refreshExpressivePopupStyle();
    }

    private int expressivePopupFill() {
        int base = getThemedColor(Theme.key_actionBarDefaultSubmenuBackground) | 0xff000000;
        int accent = getThemedColor(connectedPopupDestructive ? Theme.key_text_RedRegular : Theme.key_featuredStickers_addButton);
        return app.exteraless.settingslist.ExpressiveStyle.mix(base, accent,
                connectedPopupDestructive ? .30f : .10f) | 0xff000000;
    }

    public boolean hasExpressiveMenuSurface() {
        return expressivePopupItem && getBackground() == appliedSelectorBackground;
    }

    private boolean isExpressivePopup() {
        if (!app.exteraless.features.BuiltInFeatures.expressiveSettings()) return false;
        android.view.ViewParent parent = getParent();
        while (parent instanceof View) {
            if (parent instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout) return true;
            parent = parent.getParent();
        }
        return false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshExpressivePopupStyle();
    }

    private void refreshExpressivePopupStyle() {
        boolean expressive = isExpressivePopup() && getBackground() == appliedSelectorBackground;
        if (expressivePopupItem == expressive) return;
        expressivePopupItem = expressive;
        if (expressive) {
            originalPopupTypeface = textView.getTypeface();
            textView.setTypeface(AndroidUtilities.bold());
            if (textView.getMaxLines() == 1) {
                expressiveWrappedLabel = true;
                textView.setSingleLine(false);
                textView.setMaxLines(connectedPopupTop >= 0 ? 3 : 2);
                textView.setEllipsize(TextUtils.TruncateAt.END);
            }
        } else if (originalPopupTypeface != null) {
            textView.setTypeface(originalPopupTypeface);
            originalPopupTypeface = null;
            if (expressiveWrappedLabel) {
                textView.setSingleLine(true);
                expressiveWrappedLabel = false;
            }
        }
        if (getBackground() == appliedSelectorBackground) updateBackground();
    }

    public void updateBackground() {
        if (expressivePopupItem) {
            int color = expressiveSurfaceColor = expressivePopupFill();
            if (connectedPopupDestructive) {
                int ink = app.exteraless.settingslist.ExpressiveStyle.readableInk(
                        getThemedColor(Theme.key_text_RedRegular), color);
                setColors(ink, ink);
            }
            int topRadius = connectedPopupTop >= 0 ? connectedPopupTop : top ? ActionBarPopupWindow.MENU_CORNER_DP : 0;
            int bottomRadius = connectedPopupBottom >= 0 ? connectedPopupBottom : bottom ? ActionBarPopupWindow.MENU_CORNER_DP : 0;
            int left = getPaddingLeft(), topPadding = getPaddingTop(), right = getPaddingRight(), bottomPadding = getPaddingBottom();
            app.exteraless.appearance.PressMorph.Surface morph = app.exteraless.appearance.PressMorph.Surface.grouped(
                    this, color, textColor, 13, topRadius, topRadius, bottomRadius, bottomRadius);
            morph.setStateLayerColor(selectorColor);
            setBackground(appliedSelectorBackground = morph);
            setPadding(left, topPadding, right, bottomPadding);
        } else {
            setBackground(appliedSelectorBackground = Theme.createRadSelectorDrawable(
                    selectorColor, top ? selectorRad : 0, bottom ? selectorRad : 0));
        }
        if (expressivePopupItem) {
            setStateListAnimator(null);
        } else {
            app.exteraless.utils.UIUtil.applyScaleStateListAnimator(this, 0.04f, 1.5f);
        }
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    public CheckBox2 getCheckView() {
        return checkView;
    }

    public void openSwipeBack() {
        if (openSwipeBackLayout != null) {
            openSwipeBackLayout.run();
        }
    }

    public ImageView getRightIcon() {
        return rightIcon;
    }

    @Override
    public void updateColors() {
        try {
            if (textColorKey >= 0 && textColor == themedTextColor && textView != null && textView.getCurrentTextColor() == textColor) {
                final int color = getThemedColor(textColorKey);
                setTextColor(color);
                themedTextColor = color;
            }
            if (iconColorKey >= 0 && iconColor == themedIconColor && imageView != null && imageView.getColorFilter() == appliedIconFilter) {
                final int color = getThemedColor(iconColorKey);
                if (color != iconColor) {
                    imageView.setColorFilter(appliedIconFilter = new PorterDuffColorFilter(iconColor = color, iconColorSet && iconColorMode != null ? iconColorMode : PorterDuff.Mode.SRC_IN));
                    if (rightIcon != null) {
                        rightIcon.setColorFilter(color, PorterDuff.Mode.MULTIPLY);
                    }
                }
                themedIconColor = color;
            }
            if (selectorColorKey >= 0 && selectorColor == themedSelectorColor) {
                final int color = Theme.multAlpha(getThemedColor(selectorColorKey), selectorAlpha);
                if (color != selectorColor) {
                    selectorColor = color;
                    final Drawable background = getBackground();
                    if (background == appliedSelectorBackground) {
                        if (background instanceof app.exteraless.appearance.PressMorph.Surface morph) {
                            morph.setStateLayerColor(color);
                        } else if (background instanceof android.graphics.drawable.RippleDrawable) {
                            ((android.graphics.drawable.RippleDrawable) background).setColor(android.content.res.ColorStateList.valueOf(color));
                        }
                    }
                }
                themedSelectorColor = color;
            }
            if (expressivePopupItem && getBackground() == appliedSelectorBackground) {
                int surface = expressivePopupFill();
                if (connectedPopupDestructive || surface != expressiveSurfaceColor) updateBackground();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    @Override
    public void addColorKeys(HashSet<Integer> colors) {
        if (textColorKey >= 0) colors.add(textColorKey);
        if (iconColorKey >= 0) colors.add(iconColorKey);
        if (selectorColorKey >= 0) colors.add(selectorColorKey);
        if (expressivePopupItem) {
            colors.add(Theme.key_actionBarDefaultSubmenuBackground);
            colors.add(Theme.key_featuredStickers_addButton);
            if (connectedPopupDestructive) colors.add(Theme.key_text_RedRegular);
        }
    }
}
