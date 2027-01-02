package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import app.exteraless.appearance.PressMorph;

import java.util.function.IntConsumer;

/** A centered single-choice dialog with the same tonal controls as materialless action sheets. */
public final class ExpressiveChoiceDialog {
    private ExpressiveChoiceDialog() {}

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, CharSequence title,
                                     String[] names, int selected, IntConsumer onChoice) {
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(12));
        TextView heading = ExpressiveStyle.label(context, title, 24, colors.text, true);
        content.addView(heading, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 20));

        AlertDialog dialog = new AlertDialog.Builder(context, provider)
                .setView(content)
                .setBlurredBackground(false)
                .create();
        dialog.setBackgroundColor(colors.surface);
        final boolean[] handled = {false};
        for (int i = 0; i < names.length; i++) {
            final int choice = i;
            boolean active = selected == i;
            int fill = active ? colors.primary : ExpressiveStyle.mix(colors.surface, colors.primary, .09f);
            int ink = active ? ExpressiveStyle.ink(fill) : colors.text;
            TextView button = ExpressiveStyle.label(context, names[i], 16, ink, true);
            button.setGravity(Gravity.CENTER);
            button.setMinHeight(dp(56));
            button.setFocusable(true);
            button.setPadding(dp(12), dp(12), dp(12), dp(12));
            button.setSelected(active);
            boolean first = i == 0 || i - 1 == selected;
            boolean last = i == names.length - 1 || i + 1 == selected;
            int top = first ? 28 : 4;
            int bottom = last ? 28 : 4;
            button.setBackground(active ? PressMorph.Surface.flat(button, fill, ink, 13, 28)
                    : PressMorph.Surface.grouped(button, fill, ink, 13, top, top, bottom, bottom));
            if (active) {
                Drawable check = context.getResources().getDrawable(R.drawable.baseline_check_24).mutate();
                check.setTint(ink);
                check.setBounds(0, 0, dp(24), dp(24));
                button.setCompoundDrawablesRelative(null, null, check, null);
            }
            button.setOnClickListener(v -> {
                if (handled[0] || !dialog.isShowing()) return;
                handled[0] = true;
                dialog.dismiss();
                onChoice.accept(choice);
            });
            content.addView(button, LayoutHelper.createLinear(-1, -2, 0, 0, 0, active || last ? 8 : 2));
        }
        TextView cancel = ExpressiveStyle.label(context, LocaleController.getString(R.string.Cancel), 16, colors.primary, true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setMinHeight(dp(48));
        cancel.setFocusable(true);
        cancel.setBackground(PressMorph.Surface.flat(cancel, Color.TRANSPARENT, colors.primary, 13, 24));
        cancel.setOnClickListener(v -> dialog.dismiss());
        content.addView(cancel, LayoutHelper.createLinear(-1, -2, 0, 4, 0, 0));
        return dialog;
    }
}
