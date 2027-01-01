package app.exteraless.appearance;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveStyle;

/** Three comparable, staged material choices over a locally rendered example chat. */
public final class SurfaceStylePicker {
    private SurfaceStylePicker() {}

    public static String title() { return tr("Стиль подложек", "Surface style"); }

    public static String name(int mode) {
        return switch (mode) {
            case PlateStyle.LIQUID -> "Telegram Liquid Glass";
            case PlateStyle.FROST -> tr("Матовое стекло", "Frosted glass");
            default -> tr("Классическая", "Classic");
        };
    }

    private static String detail(int mode) {
        return switch (mode) {
            case PlateStyle.LIQUID -> tr("Прозрачная поверхность с преломлением", "Translucent surface with refraction");
            case PlateStyle.FROST -> tr("Мягкое размытие и тональная поверхность", "Soft blur and tonal surface");
            default -> tr("Обычная подложка в цветах темы", "Standard theme surface");
        };
    }

    public static AlertDialog create(Activity activity, Theme.ResourcesProvider provider, Runnable applied) {
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        final int[] selected = {BuiltInFeatures.plateStyle()};
        final Choice[] rows = new Choice[3];
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        content.setPadding(dp(12), dp(6), dp(12), dp(10));

        for (int id = 0; id < rows.length; id++) {
            final int mode = id;
            Choice row = rows[id] = new Choice(activity, provider, mode, colors);
            row.setOnClickListener(v -> {
                selected[0] = mode;
                updateSelection(rows, selected[0], colors);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);
            content.addView(row, lp);
        }
        updateSelection(rows, selected[0], colors);

        String availability = AppearancePreviewScene.liquidAvailable()
                ? tr("Liquid Glass и размытие доступны на этом устройстве при аппаратной отрисовке.",
                     "Liquid Glass and blur are available with hardware rendering on this device.")
                : AppearancePreviewScene.blurAvailable()
                ? tr("Размытие доступно. Liquid Glass сейчас заменяется матовым стеклом.",
                     "Blur is available. Liquid Glass currently falls back to frosted glass.")
                : tr("Размытие недоступно или отключено. Подложки используют непрозрачный вариант.",
                     "Blur is unavailable or disabled. Plates use their opaque fallback.");
        TextView note = ExpressiveStyle.label(activity, availability + "\n" +
                tr("Размытие: Android 12+. Преломление: Android 13+, если включено в настройках производительности.",
                   "Blur: Android 12+. Refraction: Android 13+ when enabled in performance settings."),
                12, colors.secondary, false);
        note.setPadding(dp(4), dp(3), dp(4), dp(5));
        content.addView(note, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        return new AlertDialog.Builder(activity, provider).setTitle(title()).setView(scroll)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> {
                    if (BuiltInFeatures.plateStyle() == selected[0] || !BuiltInFeatures.redesignsEnabled()) return;
                    BuiltInFeatures.setInt(BuiltInFeatures.PLATE_STYLE, selected[0]);
                    applied.run();
                }).create();
    }

    private static void updateSelection(Choice[] choices, int selected, ExpressiveStyle colors) {
        for (int i = 0; i < choices.length; i++) choices[i].setChecked(i == selected, colors);
    }

    private static final class Choice extends LinearLayout {
        private final int mode;
        private final TextView label, description;

        Choice(Context context, Theme.ResourcesProvider provider, int mode, ExpressiveStyle colors) {
            super(context);
            this.mode = mode;
            setOrientation(VERTICAL);
            setPadding(dp(8), dp(10), dp(8), dp(9));
            setFocusable(true);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            label = ExpressiveStyle.label(context, name(mode), 16, colors.text, true);
            label.setPaddingRelative(dp(5), 0, dp(5), dp(4));
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(label, new LinearLayout.LayoutParams(-1, -2));
            description = ExpressiveStyle.label(context, detail(mode), 12, colors.secondary, false);
            description.setPaddingRelative(dp(5), 0, dp(5), dp(7));
            description.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(description, new LinearLayout.LayoutParams(-1, -2));
            ComposerButtonShape.Preview sample = ComposerButtonShape.createPreview(context, provider,
                    BuiltInFeatures.composerButtonShape(), true, true, true);
            sample.setSurfaceStyleOverride(mode);
            sample.setShowHeader(true);
            // Equal chat contents and geometry in every material; only the plate changes.
            addView(sample, new LinearLayout.LayoutParams(-1, dp(150)));
            MaterialMotion.pressCard(this, false);
        }

        void setChecked(boolean selected, ExpressiveStyle colors) {
            setSelected(selected);
            String name = name(mode) + (selected ? " · " + tr("Выбрано", "Selected") : "");
            int fill = selected ? colors.hero : colors.surface;
            label.setText(name);
            label.setTextColor(ExpressiveStyle.readableInk(colors.text, fill));
            description.setTextColor(colors.secondaryOn(fill));
            setContentDescription(name + ". " + detail(mode));
            setBackground(ExpressiveStyle.button(fill, 22, selected ? colors.primary : colors.outline));
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(RadioButton.class.getName());
            info.setCheckable(true);
            info.setChecked(isSelected());
        }
    }
}
