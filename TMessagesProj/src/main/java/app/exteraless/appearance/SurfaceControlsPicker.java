package app.exteraless.appearance;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

/** Staged surface controls. Previews never write preferences, play media, or activate camera/microphone. */
public final class SurfaceControlsPicker {
    private SurfaceControlsPicker() {}

    public static String blurName(int mode) {
        return switch (mode) {
            case 1 -> tr("Только шапка", "Header only");
            case 2 -> tr("Шапка и панели", "Header and panels");
            default -> tr("Без размытия", "No blur");
        };
    }

    public static String headerSummary() {
        return (BuiltInFeatures.headerSurface() ? tr("Фон включён", "Backdrop on") :
                tr("Без общего фона", "No backdrop")) + " · " + blurName(BuiltInFeatures.headerBlurMode());
    }

    public static String composerSummary() {
        return (BuiltInFeatures.inputPlate() ? tr("Подложка materialless", "Materialless composer") :
                tr("Стандартное поле", "Standard composer")) + " · "
                + (BuiltInFeatures.inputPlateBlur() ? tr("С размытием", "Blur on") : tr("Без размытия", "Blur off"));
    }

    private static void addBlurAvailabilityHint(ExpressiveActionSheet sheet) {
        if (android.os.Build.VERSION.SDK_INT < 31) {
            sheet.addSubtitle(tr("На этой версии Android используется заливка без размытия.",
                    "This Android version uses a solid surface instead of blur."));
        } else if (!org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings().isBlurEnabled) {
            sheet.addSubtitle(tr("Размытие отключено в настройках стекла; выбор сохранится.",
                    "Blur is disabled in glass settings; your selection will be saved."));
        }
    }

    private static void addPreview(ExpressiveActionSheet sheet, View preview, int height) {
        FrameLayout host = new FrameLayout(preview.getContext());
        host.setClipChildren(true);
        host.addView(preview, new FrameLayout.LayoutParams(-1, dp(height)));
        sheet.addContentView(host);
    }

    private static TextCheckCell addSwitch(ExpressiveActionSheet sheet, Theme.ResourcesProvider provider,
                                           String label, String detail, boolean checked,
                                           java.util.function.Consumer<Boolean> change) {
        Context context = sheet.getContext();
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        TextCheckCell row = new TextCheckCell(context, 16, true, provider);
        row.setWrapTitle(true);
        row.setTextAndValueAndCheck(label, detail, checked, true, false);
        row.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.hero, 22, 22), colors.text));
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            boolean next = !row.isChecked();
            row.setChecked(next);
            change.accept(next);
        });
        sheet.addContentView(row);
        return row;
    }

    /** The currently selected header style remains live as its other properties change. */
    public static ExpressiveActionSheet header(Context context, Theme.ResourcesProvider provider, Runnable applied) {
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, provider, tr("Фон и размытие шапок", "Header backdrop and blur"));
        sheet.prioritizeContentScrollingWhenOverflowing();
        boolean[] surface = {BuiltInFeatures.headerSurface()};
        boolean[] chatPlate = {BuiltInFeatures.headerPlate()};
        int[] mode = {BuiltInFeatures.headerBlurMode()};
        int style = BuiltInFeatures.headerStyle();
        HeaderStylePicker.Preview preview = HeaderStylePicker.createPreview(context, provider, style, surface[0], mode[0], chatPlate[0]);
        addPreview(sheet, preview, 160);
        addBlurAvailabilityHint(sheet);
        Runnable update = () -> preview.setState(style, surface[0], mode[0], chatPlate[0]);
        addSwitch(sheet, provider, tr("Фон за шапкой", "Backdrop behind header"),
                tr("Общая поверхность позади кнопок", "Shared surface behind buttons"), surface[0], value -> {
                    surface[0] = value; update.run();
                });
        addSwitch(sheet, provider, tr("Подложка панелей чата", "Chat panel backdrop"),
                tr("Собственные подложки закрепов и мини-панелей", "Individual surfaces for pinned messages and mini-panels"), chatPlate[0], value -> {
                    chatPlate[0] = value; update.run();
                });
        TextView label = ExpressiveStyle.label(context, tr("Область размытия", "Blur area"), 15, colors.primary, true);
        sheet.addContentView(label);
        TextView[] buttons = new TextView[3];
        Runnable select = () -> {
            for (int i = 0; i < buttons.length; i++) {
                boolean selected = mode[0] == i;
                int fill = selected ? colors.primary : colors.hero;
                int ink = selected ? ExpressiveStyle.ink(fill) : colors.text;
                buttons[i].setTextColor(ink);
                buttons[i].setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, 22, 22), ink));
                buttons[i].setSelected(selected);
                buttons[i].setContentDescription(blurName(i) + (selected ? tr(" · Выбрано", " · Selected") : ""));
            }
        };
        for (int i = 0; i < buttons.length; i++) {
            int choice = i;
            TextView button = buttons[i] = ExpressiveStyle.label(context, blurName(i), 16, colors.text, true);
            button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            button.setMinHeight(dp(52));
            button.setPaddingRelative(dp(18), dp(10), dp(18), dp(10));
            button.setFocusable(true);
            button.setOnClickListener(v -> { mode[0] = choice; select.run(); update.run(); });
            sheet.addContentView(button);
        }
        select.run();
        sheet.addConfirmationButtons(LocaleController.getString(R.string.Cancel), LocaleController.getString(R.string.ApplyTheme), false, () -> {
            BuiltInFeatures.setHeaderSurfaceOptions(surface[0], chatPlate[0], mode[0]);
            applied.run();
        });
        return sheet;
    }

    public static ExpressiveActionSheet composer(Context context, Theme.ResourcesProvider provider, Runnable applied) {
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, provider, tr("Фон панели ввода", "Composer surface"));
        sheet.prioritizeContentScrollingWhenOverflowing();
        boolean[] bottom = {BuiltInFeatures.bottomSurface()};
        boolean[] input = {BuiltInFeatures.inputPlate()};
        boolean[] blur = {BuiltInFeatures.inputPlateBlur()};
        ComposerButtonShape.Preview preview = ComposerButtonShape.createPreview(context, provider,
                BuiltInFeatures.composerButtonShape(), input[0], bottom[0], blur[0]);
        addPreview(sheet, preview, 132);
        addBlurAvailabilityHint(sheet);
        Runnable update = () -> preview.setSurface(input[0], bottom[0], blur[0]);
        addSwitch(sheet, provider, tr("Общий фон нижних панелей", "Bottom panel backdrop"),
                tr("Поверхность за полем ввода и действиями", "Shared background behind composer and actions"), bottom[0], value -> {
                    bottom[0] = value; update.run();
                });
        addSwitch(sheet, provider, tr("Подложка поля ввода", "Composer plate"),
                tr("Отдельные кнопки и поле materialless", "Separate materialless buttons and input"), input[0], value -> {
                    input[0] = value; update.run();
                });
        addSwitch(sheet, provider, tr("Размытие под панелью", "Blur behind composer"),
                tr("Размывает содержимое чата позади", "Blurs chat content behind the composer"), blur[0], value -> {
                    blur[0] = value; update.run();
                });
        sheet.addConfirmationButtons(LocaleController.getString(R.string.Cancel), LocaleController.getString(R.string.ApplyTheme), false, () -> {
            BuiltInFeatures.setComposerSurfaceOptions(bottom[0], input[0], blur[0]);
            applied.run();
        });
        return sheet;
    }
}
