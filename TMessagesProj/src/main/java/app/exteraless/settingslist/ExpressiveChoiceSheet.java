package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import java.util.function.IntConsumer;

/** Single choice with immediate apply, using the existing edge-to-edge expressive sheet. */
public final class ExpressiveChoiceSheet {
    private ExpressiveChoiceSheet() {}

    public static ExpressiveActionSheet create(Context context, Theme.ResourcesProvider provider, CharSequence title,
                                                String[] names, int selected, IntConsumer onChoice) {
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, provider, title);
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        for (int i = 0; i < names.length; i++) {
            final int choice = i;
            boolean active = selected == i;
            int fill = active ? colors.primary : ExpressiveStyle.mix(colors.surface, colors.primary, .09f);
            int ink = active ? ExpressiveStyle.ink(fill) : colors.text;
            TextView button = ExpressiveStyle.label(context, names[i], 16, ink, true);
            button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            button.setMinHeight(dp(56));
            button.setPaddingRelative(dp(20), dp(12), dp(20), dp(12));
            button.setSelected(active);
            button.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, 28, 28), ink));
            if (active) {
                Drawable check = context.getResources().getDrawable(R.drawable.baseline_check_24).mutate();
                check.setTint(ink);
                check.setBounds(0, 0, dp(24), dp(24));
                button.setCompoundDrawablePadding(dp(12));
                button.setCompoundDrawablesRelative(null, null, check, null);
            }
            button.setOnClickListener(v -> {
                if (sheet.isDismissed()) return;
                sheet.dismiss();
                onChoice.accept(choice);
            });
            sheet.addContentView(button);
        }
        sheet.addCenteredChoice(LocaleController.getString(R.string.Cancel), false, true, null);
        return sheet;
    }
}
