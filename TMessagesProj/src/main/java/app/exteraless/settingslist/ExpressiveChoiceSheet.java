package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.appearance.PressMorph;

import java.util.function.IntConsumer;

/** Single choice with immediate apply, using the existing edge-to-edge expressive sheet. */
public final class ExpressiveChoiceSheet {
    private ExpressiveChoiceSheet() {}

    public static ExpressiveActionSheet create(Context context, Theme.ResourcesProvider provider, CharSequence title,
                                                String[] names, int selected, IntConsumer onChoice) {
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, provider, title);
        sheet.prioritizeContentScrollingWhenOverflowing();
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        for (int i = 0; i < names.length; i++) {
            final int choice = i;
            boolean active = selected == i;
            int fill = active ? colors.primary : ExpressiveStyle.mix(colors.surface, colors.primary, .09f);
            int ink = active ? ExpressiveStyle.ink(fill) : colors.text;
            TextView button = ExpressiveStyle.label(context, names[i], 16, ink, true);
            button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            button.setMinHeight(dp(56));
            button.setFocusable(true);
            button.setPaddingRelative(dp(20), dp(12), dp(20), dp(12));
            button.setSelected(active);
            boolean first = i == 0 || i - 1 == selected;
            boolean last = i == names.length - 1 || i + 1 == selected;
            int top = first ? 28 : 4;
            int bottom = last ? 28 : 4;
            button.setBackground(active ? PressMorph.Surface.flat(button, fill, ink, 13, 28)
                    : PressMorph.Surface.grouped(button, fill, ink, 13, top, top, bottom, bottom));
            button.setOnClickListener(v -> {
                if (sheet.isDismissed()) return;
                sheet.dismiss();
                onChoice.accept(choice);
            });
            sheet.addContentView(button, active || last ? 8 : 2);
        }
        TextView cancel = ExpressiveStyle.label(context, LocaleController.getString(R.string.Cancel), 16, colors.primary, true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setMinHeight(dp(56));
        cancel.setFocusable(true);
        cancel.setPadding(dp(12), dp(12), dp(12), dp(12));
        cancel.setBackground(PressMorph.Surface.flat(cancel, Color.TRANSPARENT, colors.primary, 13, 20));
        cancel.setOnClickListener(v -> {
            if (!sheet.isDismissed()) sheet.dismiss();
        });
        sheet.addContentView(cancel);
        return sheet;
    }
}
