package app.exteraless.appearance;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveStyle;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

/** Selection is staged until Apply. The expressive sample is the same renderer used on launch. */
public final class LaunchAnimationPicker {
    private LaunchAnimationPicker() {}

    public static String title() { return tr("Анимация запуска", "Launch animation"); }

    public static String name(int style) {
        return switch (style) {
            case BuiltInFeatures.SPLASH_EXPRESSIVE -> "Material 3 Expressive";
            case BuiltInFeatures.SPLASH_OFF -> tr("Без анимации", "No animation");
            default -> tr("Логотип materialless", "materialless logo");
        };
    }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, Runnable applied) {
        final ExpressiveStyle colors = new ExpressiveStyle(provider);
        final int[] selected = {BuiltInFeatures.splashStyle()};
        final LinearLayout[] choices = new LinearLayout[3];
        final TextView[] labels = new TextView[3];
        final LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(6), dp(12), dp(6));
        for (int id = 0; id < 3; id++) {
            final int mode = id;
            LinearLayout row = choices[id] = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(12), dp(12), dp(12), dp(12));
            TextView label = labels[id] = ExpressiveStyle.label(context, name(id), 16, colors.text, true);
            row.addView(label, new LinearLayout.LayoutParams(-1, -2));
            if (id == BuiltInFeatures.SPLASH_EXPRESSIVE) {
                View sample = new ExpressiveLaunchView(context, provider);
                sample.setBackground(ExpressiveStyle.shape(colors.surface, 18, 18));
                sample.setClipToOutline(true);
                row.addView(sample, ExpressiveStyle.row(-1, dp(120), 0, 8));
            }
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                selected[0] = mode;
                select(choices, labels, selected[0], colors);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(6);
            list.addView(row, lp);
        }
        select(choices, labels, selected[0], colors);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(list);
        scroll.setVerticalScrollBarEnabled(false);
        return new AlertDialog.Builder(context, provider).setTitle(title()).setView(scroll)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> {
                    if (BuiltInFeatures.splashStyle() == selected[0] || !BuiltInFeatures.redesignsEnabled()) return;
                    BuiltInFeatures.setInt(BuiltInFeatures.SPLASH_STYLE, selected[0]);
                    applied.run();
                }).create();
    }

    private static void select(LinearLayout[] rows, TextView[] labels, int selected, ExpressiveStyle colors) {
        for (int i = 0; i < rows.length; i++) {
            boolean active = i == selected;
            String label = name(i) + (active ? " · " + tr("Выбрано", "Selected") : "");
            labels[i].setText(label);
            rows[i].setContentDescription(label);
            rows[i].setSelected(active);
            rows[i].setBackground(ExpressiveStyle.button(active ? colors.hero : colors.surface, 22,
                    active ? colors.primary : colors.outline));
        }
    }
}
