package app.exteraless.appearance;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.DialogCell;

import java.util.function.IntConsumer;

import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;

/** A staged editor using the same native cells, palette, spacing and paths as the chat list. */
public final class ChatCardStylePicker {
    private ChatCardStylePicker() {}

    public static String title() { return tr("Карточки чатов", "Chat cards"); }

    public static String summary() {
        return ChatCardStyle.enabled() ? densityNames()[ChatCardStyle.getDensityPreset()]
                + " · " + radiusNames()[ChatCardStyle.getRadiusPreset()] : tr("Выключены", "Off");
    }

    private static String[] densityNames() {
        return new String[]{tr("Компактно", "Compact"), tr("Обычно", "Standard"), tr("Свободно", "Spacious")};
    }

    private static String[] radiusNames() {
        return new String[]{tr("Малые", "Subtle"), tr("Средние", "Standard"), tr("Крупные", "Rounded")};
    }

    private static String[] backdropNames() {
        return new String[]{tr("Как в теме", "Theme default"), tr("Нейтральный", "Neutral"),
                tr("Тональный", "Tonal"), tr("Контрастный", "High separation")};
    }

    public static Dialog create(Activity activity, Theme.ResourcesProvider provider, Runnable applied) {
        ChatCardStyle.Options original = ChatCardStyle.options();
        ChatCardStyle.Options[] draft = {original};
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(activity, provider, title());
        sheet.prioritizeContentScrollingWhenOverflowing();
        sheet.addSubtitle(tr("Предпросмотр настоящих строк списка чатов", "Live preview of the native chat-list rows"));
        Preview preview = new Preview(activity, provider, draft[0]);
        sheet.addContentView(preview);

        ChoiceGroup style = new ChoiceGroup(activity, colors, tr("Вид списка", "List style"),
                new String[]{tr("Карточки", "Cards"), tr("Список", "List")}, 2);
        ChoiceGroup density = new ChoiceGroup(activity, colors, tr("Плотность", "Density"), densityNames(), 3);
        ChoiceGroup radius = new ChoiceGroup(activity, colors, tr("Скругление", "Corners"), radiusNames(), 3);
        ChoiceGroup backdrop = new ChoiceGroup(activity, colors, tr("Фон списка чатов", "Chat list background"), backdropNames(), 2);
        Runnable bind = () -> {
            ChatCardStyle.Options selected = draft[0];
            style.bind(selected.enabled() ? 0 : 1, true);
            density.bind(selected.density(), selected.enabled());
            radius.bind(selected.radius(), selected.enabled());
            backdrop.bind(selected.backdrop(), selected.enabled());
            preview.bind(selected);
        };
        style.onChoice = choice -> {
            draft[0] = new ChatCardStyle.Options(choice == 0, draft[0].backdrop(), draft[0].density(), draft[0].radius());
            bind.run();
        };
        density.onChoice = choice -> {
            draft[0] = new ChatCardStyle.Options(draft[0].enabled(), draft[0].backdrop(), choice, draft[0].radius());
            bind.run();
        };
        radius.onChoice = choice -> {
            draft[0] = new ChatCardStyle.Options(draft[0].enabled(), draft[0].backdrop(), draft[0].density(), choice);
            bind.run();
        };
        backdrop.onChoice = choice -> {
            draft[0] = new ChatCardStyle.Options(draft[0].enabled(), choice, draft[0].density(), draft[0].radius());
            bind.run();
        };
        sheet.addContentView(style);
        sheet.addContentView(density);
        sheet.addContentView(radius);
        sheet.addContentView(backdrop);
        bind.run();
        sheet.addConfirmationButtons(LocaleController.getString(R.string.Cancel), LocaleController.getString(R.string.ApplyTheme), false, () -> {
            if (draft[0].equals(original)) return;
            ChatCardStyle.applyOptions(draft[0]);
            if (applied != null) AndroidUtilities.runOnUIThread(applied);
        });
        return sheet;
    }

    private static final class ChoiceGroup extends LinearLayout {
        final ExpressiveStyle colors;
        final TextView[] buttons;
        IntConsumer onChoice;

        ChoiceGroup(Context context, ExpressiveStyle colors, String title, String[] choices, int columns) {
            super(context);
            this.colors = colors;
            setOrientation(VERTICAL);
            setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            TextView label = ExpressiveStyle.label(context, title, 14, colors.secondary, true);
            label.setPaddingRelative(dp(4), dp(5), dp(4), dp(6));
            addView(label, new LayoutParams(-1, -2));
            buttons = new TextView[choices.length];
            // Every option remains at least 48dp tall. Narrow or large-text screens use two columns.
            if (context.getResources().getConfiguration().screenWidthDp < 360
                    || context.getResources().getConfiguration().fontScale > 1.15f) columns = Math.min(2, columns);
            for (int first = 0; first < choices.length; first += columns) {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(HORIZONTAL);
                for (int index = first; index < Math.min(first + columns, choices.length); index++) {
                    final int choice = index;
                    TextView button = buttons[index] = ExpressiveStyle.label(context, choices[index], 14, colors.text, true);
                    button.setGravity(Gravity.CENTER);
                    button.setMinHeight(dp(48));
                    button.setPadding(dp(6), dp(9), dp(6), dp(9));
                    button.setFocusable(true);
                    button.setOnClickListener(v -> { if (onChoice != null) onChoice.accept(choice); });
                    LayoutParams item = new LayoutParams(0, -1, 1);
                    if (index > first) item.setMarginStart(dp(4));
                    row.addView(button, item);
                }
                addView(row, ExpressiveStyle.row(-1, -2, 0, first == 0 ? 0 : 4));
            }
        }

        void bind(int selected, boolean enabled) {
            for (int i = 0; i < buttons.length; i++) {
                TextView button = buttons[i];
                int fill = i == selected ? colors.primary : ExpressiveStyle.mix(colors.surface, colors.primary, .09f);
                int ink = i == selected ? ExpressiveStyle.ink(fill) : colors.text;
                button.setTextColor(ink);
                button.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, i == selected ? 24 : 14, i == selected ? 24 : 14), ink));
                button.setSelected(i == selected);
                button.setEnabled(enabled);
                button.setAlpha(enabled ? 1f : .45f);
            }
        }
    }

    /** Local synthetic dialogs, like the standard theme preview. No account data or network requests. */
    private static final class Preview extends LinearLayout {
        private final Theme.ResourcesProvider provider;
        private final DialogCell[] cells = new DialogCell[3];

        Preview(Context context, Theme.ResourcesProvider provider, ChatCardStyle.Options options) {
            super(context);
            this.provider = provider;
            setOrientation(VERTICAL);
            setPadding(0, dp(6), 0, dp(6));
            setClipToOutline(true);
            setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            setContentDescription(tr("Предпросмотр списка чатов", "Chat list preview"));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            final int date = (int) (System.currentTimeMillis() / 1000);
            final String[] names = {LocaleController.getString(R.string.ThemePreviewDialog1),
                    LocaleController.getString(R.string.ThemePreviewDialog2), LocaleController.getString(R.string.ThemePreviewDialog3)};
            final String[] messages = {LocaleController.getString(R.string.ThemePreviewDialogMessage1),
                    LocaleController.getString(R.string.ThemePreviewDialogMessage2), LocaleController.getString(R.string.ThemePreviewDialogMessage3)};
            for (int i = 0; i < cells.length; i++) {
                DialogCell cell = cells[i] = new DialogCell(null, context, false, false, UserConfig.selectedAccount, provider) {
                    @Override public boolean dispatchTouchEvent(MotionEvent event) { return false; }
                };
                cell.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                cell.useSeparator = false;
                addView(cell, new LayoutParams(-1, -2));
                cell.setChatCardPreview(options);
                cell.setCardPosition(i == 0, i == cells.length - 1);
                DialogCell.CustomDialog example = new DialogCell.CustomDialog();
                example.id = i;
                example.name = names[i];
                example.message = messages[i];
                example.date = date - i * 3600;
                example.pinned = i == 0;
                example.unread_count = i == 1 ? 2 : i == 2 ? 5 : 0;
                example.muted = i == 2;
                cell.setDialog(example);
            }
            bind(options);
        }

        void bind(ChatCardStyle.Options draft) {
            int background = ChatCardStyle.backdropColor(provider, draft.enabled() ? draft.backdrop() : ChatCardStyle.BACKDROP_THEME);
            setBackground(ExpressiveStyle.shape(background, 24, 24));
            for (DialogCell cell : cells) cell.setChatCardPreview(draft);
        }
    }
}
