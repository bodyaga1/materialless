package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Switch;
import app.exteraless.appearance.MotionPreset;
import app.exteraless.appearance.AppearanceConfig;

import app.exteraless.appearance.MaterialMotion;

/** One accessible row. The list owns clicks, highlighting and the long-press link menu. */
public final class ExpressivePreference extends FrameLayout implements Theme.Colorable {
    private final Theme.ResourcesProvider provider;
    private final LinearLayout body, copy;
    private final boolean large;
    private boolean emphasized;
    private final ImageView badge, arrow;
    private final TextView title, detail;
    private final Switch toggle;
    private int top, bottom;
    private int style;
    private String settingKey, lastBoundSettingKey;
    private MotionPreset installedPreset;
    private boolean pressMotion;
    private ExpressiveStyle palette;
    private int paletteBackground, paletteAccent;

    public ExpressivePreference(Context context, Theme.ResourcesProvider provider, boolean check, boolean large) {
        super(context);
        this.provider = provider;
        this.large = large;
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        body = new LinearLayout(context);
        body.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setDuplicateParentStateEnabled(true);
        refreshPressMotion();
        body.setBaselineAligned(false);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        addView(body, params);

        badge = new ImageView(context);
        badge.setDuplicateParentStateEnabled(true);
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        body.addView(badge, dp(38), dp(38));
        copy = new LinearLayout(context);
        copy.setOrientation(LinearLayout.VERTICAL);
        title = ExpressiveStyle.label(context, null, large ? 17 : 16, 0, true);
        detail = ExpressiveStyle.label(context, null, large ? 14 : 13, 0, false);
        copy.addView(title, -1, -2);
        copy.addView(detail, ExpressiveStyle.row(-1, -2, 0, 4));
        body.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));
        if (check) {
            arrow = null;
            toggle = new Switch(context, provider);
            toggle.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
            body.setClipChildren(false);
            toggle.setClickable(false);
            toggle.setFocusable(false);
            LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(dp(37), dp(36));
            toggleParams.setMarginStart(dp(8));
            toggleParams.setMarginEnd(dp(7));
            body.addView(toggle, toggleParams);
        } else {
            toggle = null;
            arrow = new ImageView(context);
            arrow.setImageResource(R.drawable.msg_arrowright);
            arrow.setScaleX(LocaleController.isRTL ? -1 : 1);
            body.addView(arrow, dp(20), dp(20));
        }
        applyGeometry(false, true);
    }

    public void setEmphasis(boolean emphasized) {
        this.emphasized = emphasized;
    }

    private void applyGeometry(boolean hasDescription, boolean first) {
        boolean narrow = getResources().getConfiguration().screenWidthDp <= 360
                && getResources().getConfiguration().fontScale >= 1.4f;
        boolean check = toggle != null;
        body.setMinimumHeight(dp(SettingsCardLayout.minimumHeight(large, emphasized, hasDescription)));
        int pad = dp(emphasized ? large ? 16 : 12 : large ? 12 : 8);
        body.setPadding(dp(SettingsCardLayout.SIDE_INSET), pad, dp(SettingsCardLayout.SIDE_INSET), pad);
        LayoutParams bodyParams = (LayoutParams) body.getLayoutParams();
        int gap = first ? 0 : dp(SettingsCardLayout.CONNECTED_GAP);
        if (bodyParams.topMargin != gap) {
            bodyParams.topMargin = gap;
            body.setLayoutParams(bodyParams);
        }
        int size = dp(SettingsCardLayout.iconSize(large, emphasized, narrow));
        ViewGroup.LayoutParams badgeParams = badge.getLayoutParams();
        if (badgeParams.width != size || badgeParams.height != size) {
            badgeParams.width = badgeParams.height = size;
            badge.setLayoutParams(badgeParams);
        }
        int inset = dp(narrow ? 6 : emphasized ? 10 : 8);
        badge.setPadding(inset, inset, inset, inset);
        badge.setVisibility(narrow && check ? GONE : VISIBLE);
        copy.setPaddingRelative(dp(narrow ? check ? 0 : 8 : emphasized ? 14 : 12), 0, dp(8), 0);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, SettingsCardLayout.titleSize(large, emphasized));
    }

    public void bind(int icon, String label, String description, boolean first, boolean last, boolean checked) {
        bind(icon, label, description, first, last, checked, icon);
    }

    public void bind(int icon, String label, String description, boolean first, boolean last, boolean checked, int style) {
        refreshPressMotion();
        if (!TextUtils.equals(lastBoundSettingKey, settingKey)) setPressed(false);
        title.setText(label);
        detail.setText(description);
        boolean hasDescription = !TextUtils.isEmpty(description);
        detail.setVisibility(hasDescription ? VISIBLE : GONE);
        applyGeometry(hasDescription, first);
        badge.setImageResource(icon);
        int radius = AppearanceConfig.sectionRadius();
        top = SettingsCardLayout.radius(radius, first);
        bottom = SettingsCardLayout.radius(radius, last);
        this.style = style;
        setContentDescription(TextUtils.isEmpty(description) ? label : label + ", " + description);
        // Animate a change to this setting, never an old switch state from a recycled row.
        if (toggle != null) {
            if (!TextUtils.equals(lastBoundSettingKey, settingKey)) toggle.setCheckedImmediately(checked);
            else toggle.setChecked(checked, isAttachedToWindow() && MaterialMotion.enabled());
        }
        lastBoundSettingKey = settingKey;
        updateColors();
    }

    private void refreshPressMotion() {
        MotionPreset preset = MaterialMotion.preset();
        boolean enabled = MaterialMotion.enabled();
        if (installedPreset == preset && pressMotion == enabled) return;
        installedPreset = preset;
        pressMotion = enabled;
        MaterialMotion.applyPress(this, .06f, .9f);
    }

    @Override public void setPressed(boolean pressed) {
        refreshPressMotion();
        super.setPressed(pressed);
    }

    public void setChecked(boolean checked) {
        if (toggle != null) toggle.setChecked(checked, isAttachedToWindow() && MaterialMotion.enabled());
    }

    public void setSettingKey(String key) { settingKey = key; }

    public String getSettingKey() { return settingKey; }

    /** Null restores the normal navigation arrow when this holder is recycled. */
    public void setDisclosureState(Boolean expanded) {
        if (arrow != null) {
            arrow.setRotation(expanded == null ? 0f : (expanded ? -90f : 90f) * (LocaleController.isRTL ? -1f : 1f));
        }
    }

    public void drawLinkHighlight(android.graphics.Canvas canvas, int color, float alpha) {
        android.graphics.drawable.GradientDrawable outline = ExpressiveStyle.shape((color & 0xffffff) | 0x22000000, top, bottom);
        outline.setStroke(dp(2), color);
        outline.setAlpha(Math.round(255 * alpha));
        outline.setBounds(body.getLeft(), body.getTop(), body.getRight(), body.getBottom());
        outline.draw(canvas);
    }

    private ExpressiveStyle settingsPalette() {
        int background = Theme.getColor(Theme.key_windowBackgroundGray, provider);
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton, provider);
        if (palette == null || paletteBackground != background || paletteAccent != accent) {
            paletteBackground = background;
            paletteAccent = accent;
            palette = new ExpressiveStyle(background, accent);
        }
        return palette;
    }

    @Override public void updateColors() {
        ExpressiveStyle colors = settingsPalette();
        int accent = colors.settingsAccent(style);
        int fill = colors.settingsCardSurface(accent);
        int secondary = colors.secondaryOn(fill);
        body.setBackground(ExpressiveStyle.shape(fill, top, bottom));
        title.setTextColor(ExpressiveStyle.readableInk(colors.text, fill));
        detail.setTextColor(secondary);
        body.setForeground(ExpressiveStyle.settingsPress(top, bottom, colors.dark));
        badge.setBackground(ExpressiveStyle.settingsPreferenceBadge(accent, emphasized));
        badge.setColorFilter(ExpressiveStyle.ink(accent));
        if (arrow != null) arrow.setColorFilter(secondary);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(toggle == null ? "android.widget.Button" : "android.widget.Switch");
        if (toggle != null) {
            info.setCheckable(true);
            info.setChecked(toggle.isChecked());
        }
    }
}
