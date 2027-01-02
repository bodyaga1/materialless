package org.telegram.ui.Cells;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.RecyclerListView;

import app.exteraless.settingslist.ExpressiveStyle;

/** Presentation only. The original cells still own touch targets, accessibility and state. */
public final class MaterialRowStyle {
    private MaterialRowStyle() {}

    public static void apply(View row, ExpressiveStyle colors, Theme.ResourcesProvider provider) {
        int normal = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider);
        int value = Theme.getColor(Theme.key_windowBackgroundWhiteValueText, provider);
        if (row instanceof TextCell cell) {
            cell.textView.setTypeface(AndroidUtilities.bold());
            int current = cell.textView.getTextColor();
            if (current == normal) cell.textView.setTextColor(colors.text);
            if (current == normal || current == colors.text) cell.styleSettingsIcon(colors);
            if (cell.valueTextView.getTextColor() == value) cell.valueTextView.setTextColor(colors.primary);
            return;
        }
        if (row instanceof TextInfoPrivacyCell info) {
            secondary(info.getTextView(), colors, provider);
            return;
        }
        if (row instanceof CheckBoxCell cell && cell.getAnimatedTextView() != null) {
            AnimatedTextView label = cell.getAnimatedTextView();
            label.setTypeface(AndroidUtilities.bold());
            if (label.getTextColor() == normal) label.setTextColor(colors.text);
            secondary(cell.getValueTextView(), colors, provider);
            return;
        }
        if (!(row instanceof TextSettingsCell || row instanceof TextCheckCell || row instanceof TextCheckCell2
                || row instanceof NotificationsCheckCell || row instanceof CheckBoxCell || row instanceof TextCheckbox2Cell
                || row instanceof RadioCell || row instanceof DialogRadioCell || row instanceof TextRadioCell
                || row instanceof TextColorCell || row instanceof RadioColorCell
                || row instanceof SettingsSearchCell || row instanceof RadioButtonCell)) return;

        // Only style the label pair. Nested controls (e.g. a collapse counter) have their own typography.
        ViewGroup group = (ViewGroup) row;
        if (row instanceof RadioButtonCell && group.getChildAt(0) instanceof ViewGroup labels) group = labels;
        CharSequence title = null;
        ImageView leadingIcon = null;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ImageView icon && leadingIcon == null
                    && (row instanceof SettingsSearchCell || row instanceof NotificationsCheckCell)) {
                leadingIcon = icon;
            } else if (child instanceof TextView text) {
                if (title == null) {
                    title = text.getText();
                    text.setTypeface(AndroidUtilities.bold());
                    // Preserve warning, destructive and disabled colors set by the adapter.
                    if (text.getCurrentTextColor() == normal) text.setTextColor(colors.text);
                } else {
                    secondary(text, colors, provider);
                }
            } else if (child instanceof AnimatedTextView detail) {
                if (detail.getTextColor() == value) detail.setTextColor(colors.primary);
                else if (detail.getTextColor() == Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, provider)) {
                    detail.setTextColor(colors.secondary);
                }
            }
        }
        if (leadingIcon != null) {
            if (leadingIcon.getDrawable() != null) badge(leadingIcon, colors, title);
            else leadingIcon.setBackground(null);
        }
        if (row instanceof TextSettingsCell cell) cell.styleSettingsRow(colors);
        if (row instanceof TextCheckCell cell && !cell.colorfulIcon) badge(cell.imageView, colors, title);
    }

    private static void secondary(TextView text, ExpressiveStyle colors, Theme.ResourcesProvider provider) {
        int current = text.getCurrentTextColor();
        if (current == Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, provider)
                || current == Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, provider)) {
            text.setTextColor(colors.secondary);
        }
    }

    public static void badge(ImageView icon, ExpressiveStyle colors, CharSequence label) {
        int seed = -1;
        if (icon != null && icon.getParent() instanceof View row && row.getParent() instanceof RecyclerListView list) {
            seed = list.getSettingsGroupSeed(row);
        }
        badge(icon, colors, seed < 0 ? (label == null ? 0 : label.toString().hashCode()) : seed);
    }

    public static void badge(ImageView icon, ExpressiveStyle colors, int seed) {
        if (icon == null || icon.getVisibility() != View.VISIBLE) return;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) icon.getLayoutParams();
        params.width = params.height = dp(38);
        params.leftMargin = params.rightMargin = dp(14);
        params.topMargin = 0;
        params.gravity = (params.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) | Gravity.CENTER_VERTICAL;
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        int accent = colors.settingsAccent(seed);
        icon.setDuplicateParentStateEnabled(true);
        // The themed section owns the shape; do not generate a different ornamental
        // silhouette from every label or touch a separately supplied colorful icon.
        boolean connectedSettings = icon.getParent() instanceof View row
                && row.getParent() instanceof RecyclerListView list && list.hasSettingsGroupStyles();
        icon.setBackground(connectedSettings ? ExpressiveStyle.settingsPreferenceBadge(accent, false)
                : ExpressiveStyle.settingsBadge(seed, accent));
        icon.setColorFilter(ExpressiveStyle.ink(accent));
    }

    static void centerControl(View control) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) control.getLayoutParams();
        params.gravity = (params.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) | Gravity.CENTER_VERTICAL;
        params.topMargin = 0;
    }

    /** Keep a two-line label centered while allowing a wrapped description to grow freely. */
    static int labelHeight(View row, View title, View detail, int singleDp, int detailDp, int measured) {
        boolean hasDetail = detail.getVisibility() == View.VISIBLE;
        int target = dp(RecyclerListView.settingsRowHeight(row, hasDetail ? 64 : singleDp));
        int content = measured > 0 ? measured : dp(hasDetail ? detailDp : singleDp);
        float shift = hasDetail ? Math.max(0, target - content) / 2f : 0;
        title.setTranslationY(shift);
        detail.setTranslationY(shift);
        return Math.max(target, content);
    }
}
