package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

/** Grouped, scrollable profile actions. Each callback runs after the sheet is dismissed. */
public final class ExpressiveActionSheet extends BottomSheet {
    private final LinearLayout card;
    private final ArrayList<View> actions = new ArrayList<>();
    private final ArrayList<Boolean> destructiveActions = new ArrayList<>();
    private final ExpressiveStyle colors;

    public ExpressiveActionSheet(Context context, Theme.ResourcesProvider provider, CharSequence title) {
        super(context, false, provider);
        colors = new ExpressiveStyle(provider);
        setApplyTopPadding(false);
        setApplyBottomPadding(false);
        setBackgroundColor(Color.TRANSPARENT);
        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(24), dp(16), dp(16));
        card.setBackground(ExpressiveStyle.shape(colors.surface, 32, 32));
        if (title != null && title.length() > 0) {
            TextView heading = ExpressiveStyle.label(context, title, 28, colors.text, true);
            heading.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(heading, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 16));
        }
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(card);
        LinearLayout outer = new LinearLayout(context);
        outer.setPadding(dp(8), 0, dp(8), dp(8));
        outer.addView(scroll, LayoutHelper.createLinear(-1, -2));
        setCustomView(outer);
    }

    public void addSubtitle(CharSequence value) {
        TextView subtitle = ExpressiveStyle.label(getContext(), value, 14, colors.secondary, false);
        subtitle.setTypeface(Typeface.DEFAULT);
        card.addView(subtitle, LayoutHelper.createLinear(-1, -2, 0, -8, 0, 16));
    }

    public void addAction(CharSequence title, int icon, boolean destructive, Runnable action) {
        TextView row = new TextView(getContext());
        row.setText(title);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        row.setTypeface(Typeface.DEFAULT_BOLD);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setMinHeight(dp(56));
        row.setPaddingRelative(dp(20), dp(12), dp(20), dp(12));
        row.setCompoundDrawablePadding(dp(20));
        int ink = destructive ? getThemedColor(Theme.key_text_RedRegular) : colors.text;
        row.setTextColor(ink);
        if (icon != 0) {
            android.graphics.drawable.Drawable drawable = getContext().getResources().getDrawable(icon).mutate();
            drawable.setTint(ink);
            drawable.setBounds(0, 0, dp(24), dp(24));
            row.setCompoundDrawablesRelative(drawable, null, null, null);
        }
        row.setOnClickListener(v -> {
            dismiss();
            action.run();
        });
        actions.add(row);
        destructiveActions.add(destructive);
        card.addView(row, LayoutHelper.createLinear(-1, -2));
        for (int i = 0; i < actions.size(); i++) {
            boolean red = destructiveActions.get(i);
            boolean first = i == 0 || red != destructiveActions.get(i - 1);
            boolean last = i == actions.size() - 1 || red != destructiveActions.get(i + 1);
            int fill = red ? ExpressiveStyle.mix(colors.surface, getThemedColor(Theme.key_text_RedRegular), .30f) :
                    ExpressiveStyle.mix(colors.surface, colors.primary, .09f);
            View item = actions.get(i);
            item.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill | 0xff000000,
                    first ? 24 : 4, last ? 24 : 4), red ? getThemedColor(Theme.key_text_RedRegular) : colors.text));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) item.getLayoutParams();
            lp.topMargin = i == 0 ? 0 : dp(first ? 12 : 2);
            item.setLayoutParams(lp);
        }
    }
}
