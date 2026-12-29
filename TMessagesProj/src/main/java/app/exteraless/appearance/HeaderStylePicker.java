package app.exteraless.appearance;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveStyle;

/** Three staged examples of the actual header geometry and surface roles. */
public final class HeaderStylePicker {
    private HeaderStylePicker() {}

    public static String title() { return tr("Стиль шапок", "Header style"); }

    public static String name(int style) {
        return switch (style) {
            case 1 -> tr("Студия профиля", "Profile Studio");
            case 2 -> "Telegram";
            default -> "materialless";
        };
    }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, Runnable applied) {
        final ExpressiveStyle colors = new ExpressiveStyle(provider);
        final int[] selected = {BuiltInFeatures.headerStyle()};
        final TextView[] labels = new TextView[3];
        final LinearLayout[] choices = new LinearLayout[3];
        final LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(6), dp(12), dp(6));
        for (int id = 0; id < 3; id++) {
            final int choice = id;
            LinearLayout row = choices[id] = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(8), 0, dp(4));
            TextView label = labels[id] = ExpressiveStyle.label(context, name(id), 16, colors.text, true);
            label.setPaddingRelative(dp(12), 0, dp(12), 0);
            row.addView(label, new LinearLayout.LayoutParams(-1, -2));
            View preview = new Preview(context, provider, id);
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(preview, new LinearLayout.LayoutParams(-1, dp(60)));
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                selected[0] = choice;
                updateSelection(choices, labels, selected[0], colors);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(6);
            list.addView(row, lp);
        }
        updateSelection(choices, labels, selected[0], colors);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(list, new android.widget.FrameLayout.LayoutParams(-1, -2));
        scroll.setVerticalScrollBarEnabled(false);
        return new AlertDialog.Builder(context, provider).setTitle(title()).setView(scroll)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> {
                    if (BuiltInFeatures.headerStyle() == selected[0] || !BuiltInFeatures.redesignsEnabled()) return;
                    BuiltInFeatures.setInt(BuiltInFeatures.HEADER_STYLE, selected[0]);
                    applied.run();
                }).create();
    }

    private static void updateSelection(LinearLayout[] rows, TextView[] labels, int selected, ExpressiveStyle colors) {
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

    private static final class Preview extends View {
        private final Theme.ResourcesProvider provider;
        private final int style;
        private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Drawable back, done;

        Preview(Context context, Theme.ResourcesProvider provider, int style) {
            super(context);
            this.provider = provider;
            this.style = style;
            back = context.getResources().getDrawable(R.drawable.ic_ab_back).mutate();
            done = context.getResources().getDrawable(R.drawable.ic_ab_done).mutate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float edge = ChatHeaderUiHelper.getEdgeMargin(style), gap = ChatHeaderUiHelper.getHeaderGap(style);
            float size = Math.min(dp(46), Math.max(0, (getWidth() - edge * 2 - gap * 2) / 3f));
            if (size <= 0) return;
            float y = (getHeight() - size) / 2f, left = edge, right = getWidth() - edge;
            int fill = ChatHeaderUiHelper.getHeaderButtonFillColor(provider, style);
            int ink = ChatHeaderUiHelper.getHeaderButtonIconColor(provider, style);
            int positive = ChatHeaderUiHelper.getHeaderPositiveFillColor(provider, style);
            int positiveInk = ChatHeaderUiHelper.getHeaderPositiveIconColor(provider, style);
            boolean rtl = LocaleController.isRTL;
            pill(canvas, left, y, left + size, y + size, rtl ? positive : fill);
            pill(canvas, right - size, y, right, y + size, rtl ? fill : positive);
            icon(canvas, rtl ? done : back, left + size / 2f, y + size / 2f, rtl ? positiveInk : ink);
            icon(canvas, rtl ? back : done, right - size / 2f, y + size / 2f, rtl ? ink : positiveInk);
            float titleLeft = left + size + gap, titleRight = right - size - gap;
            pill(canvas, titleLeft, y, titleRight, y + size, fill);
            paint.setTextSize(dp(16));
            paint.setColor(ink);
            paint.setTextAlign(Paint.Align.CENTER);
            CharSequence text = TextUtils.ellipsize(tr("Настройки", "Settings"), paint,
                    Math.max(0, titleRight - titleLeft - dp(12)), TextUtils.TruncateAt.END);
            canvas.drawText(text.toString(), (titleLeft + titleRight) / 2f,
                    y + size / 2f - (paint.ascent() + paint.descent()) / 2f, paint);
        }

        private void pill(Canvas canvas, float l, float t, float r, float b, int color) {
            if (r <= l || b <= t) return;
            rect.set(l, t, r, b);
            paint.setColor(color);
            canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, paint);
            ChatHeaderUiHelper.drawHeaderOutline(canvas, paint, rect, rect.height() / 2f,
                    ChatHeaderUiHelper.getHeaderOutlineColor(provider, style), 1f);
        }

        private void icon(Canvas canvas, Drawable drawable, float cx, float cy, int color) {
            int half = dp(11), x = Math.round(cx), y = Math.round(cy);
            drawable.setBounds(x - half, y - half, x + half, y + half);
            drawable.setTint(color);
            drawable.draw(canvas);
        }
    }
}
