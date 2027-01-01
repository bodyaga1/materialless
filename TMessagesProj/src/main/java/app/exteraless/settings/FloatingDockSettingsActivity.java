package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.HorizontalScrollView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.appearance.FloatingDockEditor;
import app.exteraless.appearance.FloatingDockIcons;
import app.exteraless.appearance.FloatingDockStyle;
import app.exteraless.appearance.FloatingDockView;
import app.exteraless.appearance.NativeDockPreview;
import app.exteraless.appearance.NativeDockPresets;

/**
 * Настройки Floating Dock — экран-порт create_settings() плагина с подразделами:
 * «Размеры и форма», «Вид и поведение поиска», «Цвета и прозрачность», «Нажатия и анимация»,
 * «Свои названия кнопок». Изменения применяются сразу: док слушает FloatingDockConfig.
 */
public class FloatingDockSettingsActivity extends BaseFragment {

    public static final int PAGE_MAIN = 0;
    public static final int PAGE_SIZE = 1;
    public static final int PAGE_SEARCH = 2;
    public static final int PAGE_COLORS = 3;
    public static final int PAGE_BEHAVIOR = 4;
    public static final int PAGE_LABELS = 5;
    public static final int PAGE_STYLES = 6;

    private static final int T_HEADER = 0, T_SWITCH = 1, T_VALUE = 2, T_INFO = 3, T_PREVIEW = 4, T_STYLE = 5;
    private static final int PICK_DOCK = 13542;
    private int fileGeneration;
    private File pendingFile;
    private String pendingFileName, pendingRowKey;
    private FloatingDockConfig.Document pendingDocument;
    private String pendingDocumentName;
    private boolean pendingImportError;

    private static final class Row {
        int type;
        String key;
        String title;
        String sub;
        String[] items;
        Runnable action;
        boolean red;
        boolean divider = true;
        NativeDockPresets.Preset preset;
    }

    private final int page;
    private final ArrayList<Row> rows = new ArrayList<>();
    private RecyclerListView listView;
    private final app.exteraless.settings.utils.SettingsRowScroll.Route linkedRow
            = new app.exteraless.settings.utils.SettingsRowScroll.Route(this, () -> listView, () -> inTransitionAnimation, () -> isFinished || isFinishing());

    @Override public void onPause() { if (!isPaused()) linkedRow.cancel(); super.onPause(); }
    @Override public void clearViews() { linkedRow.cancel(); super.clearViews(); }
    @Override public void onTransitionAnimationEnd(boolean open, boolean backward) {
        super.onTransitionAnimationEnd(open, backward);
        if (open) {
            linkedRow.resume();
            openPendingImport();
        }
    }

    private Adapter adapter;

    public FloatingDockSettingsActivity() {
        this(PAGE_MAIN);
    }

    public FloatingDockSettingsActivity(int page) {
        this(page, null);
    }

    public FloatingDockSettingsActivity(int page, String key) {
        this.page = page;
        this.pendingRowKey = key;
    }

    public static int pageForStudioRoute(String route) {
        if (route == null) return PAGE_MAIN;
        return switch (route) {
            case "spacing", "shapes" -> PAGE_SIZE;
            case "search", "search_finish" -> PAGE_SEARCH;
            case "look", "finish", "color", "button_colors" -> PAGE_COLORS;
            case "motion", "menus" -> PAGE_BEHAVIOR;
            case "details", "icons", "icon" -> PAGE_LABELS;
            case "styles", "custom_style" -> PAGE_STYLES;
            default -> PAGE_MAIN;
        };
    }

    public static FloatingDockSettingsActivity forImport(File file, String name) {
        FloatingDockSettingsActivity page = new FloatingDockSettingsActivity();
        page.pendingFile = file;
        page.pendingFileName = name;
        return page;
    }

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    // ---------------------------------------------------------------- описание строк
    private Row header(String t) {
        Row r = new Row();
        r.type = T_HEADER;
        r.title = t;
        rows.add(r);
        return r;
    }

    private Row info(String t) {
        Row r = new Row();
        r.type = T_INFO;
        r.title = t;
        rows.add(r);
        return r;
    }

    private Row toggle(String key, String title, String sub) {
        Row r = new Row();
        r.type = T_SWITCH;
        r.key = key;
        r.title = title;
        r.sub = sub;
        rows.add(r);
        return r;
    }

    private Row input(String key, String title, String sub) {
        Row r = new Row();
        r.type = T_VALUE;
        r.key = key;
        r.title = title;
        r.sub = sub;
        rows.add(r);
        return r;
    }

    private Row select(String key, String title, String... items) {
        Row r = new Row();
        r.type = T_VALUE;
        r.key = key;
        r.title = title;
        r.items = items;
        rows.add(r);
        return r;
    }

    private Row action(String title, String value, Runnable run, boolean red) {
        Row r = new Row();
        r.type = T_VALUE;
        r.title = title;
        r.sub = value;
        r.action = run;
        r.red = red;
        rows.add(r);
        return r;
    }

    private void buildRows() {
        rows.clear();
        switch (page) {
            case PAGE_SIZE:
                buildSize();
                break;
            case PAGE_SEARCH:
                buildSearch();
                break;
            case PAGE_COLORS:
                buildColors();
                break;
            case PAGE_BEHAVIOR:
                buildBehavior();
                break;
            case PAGE_LABELS:
                buildLabels();
                break;
            case PAGE_STYLES:
                buildStyles();
                break;
            default:
                buildMain();
                break;
        }
    }

    public void addSearchResults(ArrayList<tw.nekomimi.nekogram.helpers.SettingsSearchResult> results,
                                 tw.nekomimi.nekogram.helpers.SettingsHelper.Callback callback) {
        buildRows();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.type != T_SWITCH && row.type != T_VALUE) continue;
            final String rowKey = row.key;
            results.add(new tw.nekomimi.nekogram.helpers.SettingsSearchResult(30000 + page * 100 + i,
                    row.title, "materialless", "Floating Dock", R.drawable.msg_home, () -> {
                FloatingDockSettingsActivity target = new FloatingDockSettingsActivity(page, rowKey);
                var fragment = org.telegram.ui.LaunchActivity.getLastFragment();
                if (fragment != null) target.setCurrentAccount(fragment.getCurrentAccount());
                callback.presentFragment(target);
                if (rowKey == null) AndroidUtilities.runOnUIThread(() -> target.linkedRow.request(() -> {
                    for (int j = 0; j < target.rows.size(); j++) {
                        Row candidate = target.rows.get(j);
                        if (candidate.type == row.type && row.title.equals(candidate.title)) return j;
                    }
                    return RecyclerView.NO_POSITION;
                }, null));
            }));
        }
    }

    private void buildMain() {
        Row preview = new Row();
        preview.type = T_PREVIEW;
        rows.add(preview);
        header(tr("Панель", "Dock"));
        action(tr("Попробовать панель", "Try the dock"), null, this::previewDock, false);
        action(tr("Найти настройку", "Find a setting"), null, this::searchRows, false);
        header(tr("Кнопки", "Buttons"));
        action(tr("Кнопки и порядок", "Buttons and order"), String.valueOf(FloatingDockConfig.enabledKeys().size()),
                () -> presentFragment(new FloatingDockEditor.ButtonsActivity()), false);
        action(tr("Названия и значки", "Labels and icons"), null,
                () -> presentFragment(new FloatingDockSettingsActivity(PAGE_LABELS)), false);
        select("search_placement", tr("Кнопка поиска", "Search button"),
                tr("Внутри капсулы", "Inside the dock"), tr("Отдельно справа", "Separate on the right"), tr("Скрыть", "Hide"));
        toggle("show_labels", tr("Подпись у выбранной вкладки", "Selected tab label"), null);
        toggle("show_badges", tr("Счётчики на вкладках", "Tab counters"),
                tr("Повторять счётчики штатного бара", "Mirror the original tab counters"));
        header(tr("Оформление", "Appearance"));
        action(tr("Галерея стилей", "Style gallery"), String.valueOf(NativeDockPresets.ALL.size()),
                () -> presentFragment(new FloatingDockSettingsActivity(PAGE_STYLES)), false);
        String[] presets = new String[FloatingDockConfig.APPEARANCE_PRESETS.length + 1];
        presets[0] = tr("Свой стиль", "Custom");
        for (int i = 0; i < FloatingDockConfig.APPEARANCE_PRESETS.length; i++) {
            FloatingDockConfig.AppearancePreset p = FloatingDockConfig.APPEARANCE_PRESETS[i];
            presets[i + 1] = tr(p.ru, p.en);
        }
        select("style_preset", tr("Готовый стиль", "Appearance preset"), presets);
        action(tr("Мои стили", "My styles"), null, () -> library(true), false);
        action(tr("Размеры и форма", "Size and shape"), null, () -> presentFragment(new FloatingDockSettingsActivity(PAGE_SIZE)), false);
        action(tr("Вид и поведение поиска", "Search appearance and behavior"), null,
                () -> presentFragment(new FloatingDockSettingsActivity(PAGE_SEARCH)), false);
        action(tr("Цвета и прозрачность", "Colors and opacity"), null,
                () -> presentFragment(new FloatingDockSettingsActivity(PAGE_COLORS)), false);
        action(tr("Нажатия и анимация", "Taps and animation"), null,
                () -> presentFragment(new FloatingDockSettingsActivity(PAGE_BEHAVIOR)), false);
        header(tr("История изменений", "Change history"));
        action(tr("Отменить изменение", "Undo change"), String.valueOf(FloatingDockConfig.historySize(false)), () -> history(false), false);
        action(tr("Повторить изменение", "Redo change"), String.valueOf(FloatingDockConfig.historySize(true)), () -> history(true), false);
        header(tr("Конфигурации", "Configurations"));
        action(tr("Мои конфигурации", "My configurations"), null, () -> library(false), false);
        action(tr("Поделиться панелью", "Share current dock"), ".fdock", () -> shareConfig(FloatingDockConfig.snapshot(false), null), false);
        action(tr("Открыть файл", "Open file"), ".fdock", this::openConfig, false);
        action(tr("Скопировать настройки", "Copy settings"), null, this::exportConfig, false);
        action(tr("Импорт из буфера обмена", "Import from clipboard"), null, this::importConfig, false);
        header(tr("Обслуживание", "Maintenance"));
        action(tr("Как настроить панель", "How to customize the dock"), null, () -> message(
                tr("Как настроить панель", "How to customize the dock"),
                tr("Выберите кнопки и порядок, примерьте стиль в галерее, затем сохраните свой вариант в «Мои конфигурации». Файл .fdock можно открыть прямо из чата. История позволяет отменить изменения.",
                        "Choose your buttons and order, try a look in the gallery, then save it in My configurations. A .fdock file can be opened from a chat. Use history to undo changes."), null, null), false);
        action(tr("Проверить панель", "Check the dock"), null, this::showDiagnostics, false);
        action(tr("Пересоздать панель", "Recreate the dock"), null, FloatingDockConfig::requestRebuild, false);
        action(tr("Сбросить настройки", "Reset settings"), null, this::confirmReset, true);
        info(tr("Изменения применяются автоматически", "Changes apply automatically"));
    }

    private void buildStyles() {
        header(tr("Новые стили", "New styles"));
        info(tr("Примерьте стиль: кнопки, названия и действия останутся Вашими.",
                "Preview a style: your buttons, labels and actions stay yours."));
        for (NativeDockPresets.Preset preset : NativeDockPresets.ALL) {
            Row row = new Row();
            row.type = T_STYLE;
            row.preset = preset;
            rows.add(row);
        }
        header(tr("Моя библиотека", "My library"));
        action(tr("Мои стили", "My styles"), null, () -> library(true), false);
    }

    private void buildSize() {
        header(tr("Размеры и форма", "Size and shape"));
        input("width_dp", tr("Ширина, dp", "Width, dp"), tr("0 — как штатный бар; 120–2000", "0 follows the stock bar; 120–2000"));
        input("height_dp", tr("Высота, dp", "Height, dp"), tr("0 — как штатный бар; 40–160", "0 follows the stock bar; 40–160"));
        input("bottom_offset", tr("Поднять над низом, dp", "Lift above the bottom, dp"), "0–120");
        input("elevation", tr("Тень, dp", "Shadow, dp"), "0–32");
        input("icon_size", tr("Размер иконок, dp", "Icon size, dp"), "18–32");
        input("label_size", tr("Размер подписей, sp", "Label size, sp"), "10–16");
        input("bar_radius", tr("Скругление панели, dp", "Dock corners, dp"), tr("0 — капсула; 1–48", "0 for a pill; 1–48"));
        input("indicator_radius", tr("Скругление выделения, dp", "Selection corners, dp"), tr("0 — капсула; 1–40", "0 for a pill; 1–40"));
        select("icon_source", tr("Иконки", "Icons"), tr("Пак приложения / штатные", "App icon pack / stock"),
                tr("Встроенные Material", "Built-in Material"), tr("Контурные", "Outline"), tr("Геометрические", "Geometric"));
        header(tr("Отступы и пропорции", "Spacing and proportions"));
        input("bar_padding", tr("Отступ от краёв, dp", "Edge padding, dp"), "0–24");
        input("button_gap", tr("Между кнопками, dp", "Button spacing, dp"), "0–16");
        input("icon_scale", tr("Размер выбранной иконки, %", "Selected icon scale, %"), "100–125");
        input("icon_lift", tr("Подъём выбранной иконки, dp", "Selected icon lift, dp"), "0–5");
        header(tr("Выделение вкладки", "Tab indicator"));
        select("indicator_style", tr("Выделение", "Selection"), tr("Подложка", "Pill"), tr("Рамка", "Outline"),
                tr("Линия снизу", "Underline"), tr("Точка", "Dot"), tr("Линия сверху", "Overline"), tr("Сбоку", "Side marker"));
        input("indicator_weight", tr("Толщина выделения, dp", "Selection weight, dp"), "1–6");
        input("indicator_inset", tr("Отступ выделения, dp", "Selection inset, dp"), "0–18");
        input("indicator_length", tr("Длина линии, dp", "Line length, dp"), "12–64");
        input("indicator_opacity", tr("Непрозрачность выделения, %", "Selection opacity, %"), "20–100");
        select("badge_style", tr("Счётчик", "Badge"), tr("Число", "Count"), tr("Точка", "Dot"));
        info(tr("Размер ограничивается доступным местом. Если кнопок много, подпись сокращается. "
                        + "При большом числе кнопок капсула прокручивается по горизонтали. Размеры задают всю строку, включая поиск.",
                "The available space limits the dock size. Labels shrink when many buttons are enabled. "
                        + "The dock scrolls horizontally when buttons need more room. Dimensions include the separate search button."));
    }

    private void buildSearch() {
        header(tr("Отдельная кнопка поиска", "Separate search button"));
        action(tr("Формы и предпросмотр", "Shape gallery and preview"), FloatingDockIcons.shapeLabel(FloatingDockConfig.num("search_shape")),
                () -> FloatingDockEditor.showShapePicker(getParentActivity(), getResourceProvider(), this::refresh), false);
        String[] shapes = new String[FloatingDockIcons.SEARCH_SHAPES.length];
        for (int i = 0; i < shapes.length; i++) {
            shapes[i] = FloatingDockIcons.shapeLabel(i);
        }
        select("search_shape", tr("Форма", "Shape"), shapes);
        input("search_radius", tr("Свой радиус, dp", "Custom corner radius, dp"),
                tr("0–40; для формы «Свой радиус»", "0–40; for the Custom corners shape"));
        input("search_size", tr("Размер, dp", "Size, dp"), "44–64");
        input("search_gap", tr("Расстояние до панели, dp", "Gap before search, dp"), "4–24");
        select("search_color_mode", tr("Цвет кнопки", "Button color"), tr("Как панель", "Match the dock"),
                tr("Акцентная", "Accent"), tr("Свои цвета", "Custom colors"));
        input("search_background", tr("Свой цвет фона", "Custom background color"),
                tr("HEX; для режима «Свои цвета». Пусто — автоматически.", "HEX; for Custom colors mode. Empty is automatic."));
        input("search_icon_color", tr("Свой цвет иконки", "Custom icon color"),
                tr("HEX; автоматическая читаемость учитывается", "HEX; automatic contrast applies"));
        input("search_icon_dp", tr("Размер лупы, dp", "Search icon size, dp"), tr("0 — как у панели, 18–32", "0 follows the dock, 18–32"));
        input("search_opacity", tr("Непрозрачность, %", "Opacity, %"), "0–100");
        input("search_elevation", tr("Тень кнопки, dp", "Button shadow, dp"), "−1–32");
        input("search_border_width", tr("Толщина обводки, dp", "Outline width, dp"), "−1–4");
        input("search_border_color", tr("Цвет обводки", "Outline color"), "HEX");
        select("search_motion", tr("Появление поиска", "Search entrance"), tr("Скольжение", "Slide"), tr("Масштаб", "Scale"), tr("Проявление", "Fade"));
        toggle("search_chats_only", tr("Показывать только в «Чатах»", "Show only in Chats"),
                tr("В других разделах отдельный поиск плавно уходит в капсулу, освобождая место.",
                        "In other sections, separate search slides into the dock and gives it more room."));
        info(tr("Эти настройки относятся к отдельной кнопке справа. Внутри капсулы поиск выглядит как остальные действия.",
                "These options affect the separate button on the right. Inside the dock, search follows the other actions."));
    }

    private void buildColors() {
        header(tr("Цвета", "Colors"));
        String hint = tr("HEX: #RGB / #RRGGBB / #AARRGGBB. Пусто — автоматически; альфа задаётся отдельно.",
                "HEX: #RGB / #RRGGBB / #AARRGGBB. Empty is automatic; set opacity separately.");
        input("bar_color", tr("Фон панели", "Dock background"), hint);
        select("bar_gradient", tr("Градиент", "Gradient"), tr("Один цвет", "Solid"), tr("Слева направо", "Left to right"),
                tr("По диагонали", "Diagonal"), tr("Сверху вниз", "Top to bottom"));
        input("bar_color_end", tr("Конец градиента", "Gradient end"), hint);
        input("badge_color", tr("Фон счётчика", "Badge background"), hint);
        input("badge_text_color", tr("Текст счётчика", "Badge text"), hint);
        input("accent_color", tr("Выбранная иконка и текст", "Selected icon and text"), hint);
        input("indicator_color", tr("Фон выбранной вкладки", "Selection background"), hint);
        input("inactive_color", tr("Невыбранные иконки", "Unselected icons"), hint);
        input("border_color", tr("Цвет обводки", "Border color"), hint);
        input("tint", tr("Примесь акцента к фону, %", "Accent tint in the background, %"), "0–60");
        input("bar_opacity", tr("Непрозрачность фона, %", "Background opacity, %"), "50–100");
        input("border_width", tr("Толщина обводки, dp", "Border width, dp"), "0–3");
        toggle("auto_contrast", tr("Автоматическая читаемость", "Automatic contrast"),
                tr("Затемнять или осветлять иконки и текст для контраста с фоном",
                        "Adjust icons and text to contrast with their background"));
    }

    private void buildBehavior() {
        header(tr("Нажатия и анимация", "Taps and animation"));
        toggle("animations", tr("Анимации панели", "Dock animations"), null);
        input("animation_ms", tr("Длительность, мс", "Duration, ms"), "0–800");
        select("animation_curve", tr("Характер анимации", "Animation curve"), "Material",
                tr("Плавное замедление", "Ease out"), tr("Линейная", "Linear"), tr("Мягкий отклик", "Soft response"), tr("Быстрый отклик", "Quick response"));
        String[] parts = {"selection", "search", "menu", "merge"};
        String[] names = {tr("Выделение", "Selection"), tr("Поиск", "Search"), tr("Меню", "Menu"), tr("Слияние", "Merge")};
        for (int i = 0; i < parts.length; i++) {
            toggle("animate_" + parts[i], names[i], null);
            input(parts[i] + "_ms", names[i] + tr(", мс", ", ms"), tr("0 — общая длительность, до 1000 мс", "0 uses the shared duration, up to 1000 ms"));
        }
        header(tr("Меню удержания", "Long-press menu"));
        input("menu_width", tr("Ширина, dp", "Width, dp"), "220–400");
        input("menu_radius", tr("Скругление, dp", "Corner radius, dp"), "0–40");
        input("menu_row_height", tr("Высота строки, dp", "Row height, dp"), "48–80");
        select("menu_icon_style", tr("Иконки меню", "Menu icons"), tr("В круге", "Circle"), tr("Обычные", "Plain"), tr("Скрыть", "Hidden"));
        input("menu_dim", tr("Затемнение под меню, %", "Menu dimming, %"), "0–60");
        toggle("menu_blur", tr("Размытие под меню", "Blur behind menu"), tr("На поддерживаемых устройствах", "On supported devices"));
        select("menu_reveal", tr("Появление меню", "Menu entrance"), tr("Масштаб", "Scale"), tr("Скольжение", "Slide"), tr("Проявление", "Fade"));
        toggle("haptic", tr("Виброотклик при нажатии", "Haptic feedback on tap"),
                tr("Учитывает системные настройки вибрации", "Respects the system haptic setting"));
        select("long_press", tr("Долгое нажатие", "Long press"), tr("Меню в стиле панели", "Dock-style menu"),
                tr("Редактор кнопок", "Button editor"), tr("Выключено", "Off"), tr("Штатное меню Telegram", "Native Telegram menu"));
    }

    private void buildLabels() {
        header(tr("Подписи", "Labels"));
        select("label_font", tr("Шрифт подписей", "Label font"), tr("Системный", "System"), tr("Округлый", "Rounded"), tr("Моноширинный", "Monospace"));
        select("label_weight", tr("Начертание", "Weight"), tr("Обычное", "Regular"), tr("Среднее", "Medium"), tr("Жирное", "Bold"));
        input("label_tracking", tr("Межбуквенный интервал", "Letter spacing"), "0–12");
        input("label_gap", tr("Отступ от иконки, dp", "Label spacing, dp"), "0–16");
        input("label_max_width", tr("Ширина подписи, dp", "Label width, dp"), "0–180");
        for (String key : FloatingDockConfig.DEFAULT_ORDER) {
            FloatingDockConfig.Button b = FloatingDockConfig.BUTTONS.get(key);
            String name = tr(b.ru, b.en);
            header(name);
            input("label_" + key, tr("Название", "Label"),
                    tr("Пусто — стандартное название; до 32 символов", "Empty uses the default; up to 32 characters"));
            input("button_color_" + key, tr("Цвет значка", "Icon color"), "HEX");
            select("icon_normal_" + key, tr("Значки кнопки", "Button icons"), iconChoices(false));
            select("icon_active_" + key, tr("Значок выбранной кнопки", "Selected button icon"), iconChoices(true));
        }
    }

    // ---------------------------------------------------------------- действия
    private static String[] iconChoices(boolean active) {
        return new String[]{active ? tr("Как обычный", "Same as regular") : tr("Из набора", "Default set"),
                tr("Контурный", "Outline"), tr("Сплошной", "Solid"), tr("Геометрический", "Geometric")};
    }

    private void editIcons(String key) {
        Context ctx = getParentActivity();
        if (ctx == null) return;
        LinearLayout box = column();
        String[] keys = {"icon_normal_" + key, "icon_active_" + key};
        int[] draft = {FloatingDockConfig.num(keys[0]), FloatingDockConfig.num(keys[1])};
        RadioButton[][] choices = new RadioButton[2][4];
        int text = getThemedColor(Theme.key_dialogTextBlack);
        Runnable draw = () -> {
            for (int state = 0; state < choices.length; state++) {
                for (int i = 0; i < choices[state].length; i++) {
                    int family = state == 1 && i == 0 ? draft[0] : i;
                    var icon = FloatingDockIcons.iconSample(ctx, key, text, state == 1, dp(24), family);
                    if (icon != null) icon.setBounds(0, 0, dp(24), dp(24));
                    choices[state][i].setCompoundDrawablesRelative(null, null, icon, null);
                }
            }
        };
        for (int state = 0; state < choices.length; state++) {
            int index = state;
            TextView heading = option(ctx, state == 0 ? tr("Обычный значок", "Regular icon") : tr("При выборе", "Selected icon"));
            heading.setBackground(null);
            heading.setTypeface(AndroidUtilities.bold());
            box.addView(heading, -1, -2);
            RadioGroup group = new RadioGroup(ctx);
            String[] labels = iconChoices(state == 1);
            for (int i = 0; i < labels.length; i++) {
                RadioButton button = choices[state][i] = new RadioButton(ctx);
                button.setId(View.generateViewId());
                button.setMinHeight(dp(48));
                button.setText(labels[i]);
                button.setTextColor(text);
                button.setCompoundDrawablePadding(dp(8));
                group.addView(button, -1, -2);
            }
            group.check(choices[state][draft[state]].getId());
            group.setOnCheckedChangeListener((g, id) -> {
                int selected = g.indexOfChild(g.findViewById(id));
                if (selected < 0) return;
                draft[index] = selected;
                draw.run();
            });
            box.addView(group, -1, -2);
        }
        draw.run();
        showDialog(new AlertDialog.Builder(ctx, getResourceProvider()).setTitle(FloatingDockConfig.label(key)).setView(box)
                .setPositiveButton(tr("Сохранить", "Save"), (dialog, which) -> {
                    Map<String, Object> values = new LinkedHashMap<>();
                    for (int i = 0; i < keys.length; i++) values.put(keys[i], draft[i]);
                    FloatingDockConfig.apply(values);
                    refresh();
                }).setNegativeButton(tr("Отмена", "Cancel"), null).create());
    }

    private void history(boolean redo) {
        try {
            if (FloatingDockConfig.historySize(redo) == 0) {
                toast(redo ? tr("Нечего повторять", "Nothing to redo") : tr("Нечего отменять", "Nothing to undo"));
                return;
            }
            FloatingDockConfig.step(redo);
            refresh();
        } catch (RuntimeException error) { libraryProblem(); }
    }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(getParentActivity());
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(16), dp(4), dp(16), dp(4));
        return v;
    }

    private TextView option(Context context, String label) {
        TextView text = new TextView(context);
        text.setText(label);
        text.setTextSize(15);
        text.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.setPadding(dp(8), dp(6), dp(8), dp(6));
        text.setMinHeight(dp(48));
        text.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector)));
        return text;
    }

    private void previewDock() {
        Context ctx = getParentActivity();
        if (ctx == null) return;
        NativeDockPreview preview = new NativeDockPreview(ctx, getResourceProvider());
        preview.showInteractiveCurrent();
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(preview, -1, -2);
        showDialog(new AlertDialog.Builder(ctx, getResourceProvider()).setTitle(tr("Предпросмотр", "Preview"))
                .setView(scroll).setPositiveButton(tr("Готово", "Done"), null).create());
    }

    private String lastQuery = "";

    private void searchRows() {
        Context ctx = getParentActivity();
        if (ctx == null) return;
        ArrayList<Row> candidates = new ArrayList<>();
        ArrayList<String> sections = new ArrayList<>();
        for (int index = PAGE_MAIN; index <= PAGE_LABELS; index++) {
            FloatingDockSettingsActivity settings = new FloatingDockSettingsActivity(index);
            settings.buildRows();
            String section = "Floating Dock";
            for (Row r : settings.rows) {
                if (r.type == T_HEADER) section = r.title;
                if (r.key == null) continue;
                candidates.add(r);
                sections.add(section);
            }
        }
        LinearLayout box = column();
        EditText field = new EditText(ctx);
        field.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        field.setHintTextColor(getThemedColor(Theme.key_dialogTextHint));
        field.setHint(tr("Цвет, тень, размер…", "Color, shadow, size…"));
        field.setSingleLine();
        box.addView(field, -1, -2);
        LinearLayout results = new LinearLayout(ctx);
        results.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(results);
        box.addView(scroll, -1, -2);
        AlertDialog dialog = new AlertDialog.Builder(ctx, getResourceProvider()).setTitle(tr("Найти настройку", "Find a setting"))
                .setView(box).setNegativeButton(tr("Закрыть", "Close"), null).create();
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                lastQuery = s.toString();
                String query = lastQuery.trim().toLowerCase(Locale.ROOT).replace('ё', 'е');
                results.removeAllViews();
                scroll.scrollTo(0, 0);
                for (int i = 0; i < candidates.size() && results.getChildCount() < (query.isEmpty() ? 6 : 24); i++) {
                    Row row = candidates.get(i);
                    String label = row.title + " · " + sections.get(i);
                    String synonyms = row.key.startsWith("icon_normal_") ? tr(" иконка значок при выборе обычная", " regular selected icon") : "";
                    String haystack = (label + " " + row.key + synonyms).toLowerCase(Locale.ROOT).replace('ё', 'е');
                    boolean match = true;
                    for (String part : query.split("\\s+")) if (!haystack.contains(part)) { match = false; break; }
                    if (!match) continue;
                    TextView item = option(ctx, label);
                    item.setOnClickListener(v -> {
                        dialog.dismiss();
                        if (row.type == T_SWITCH) {
                            FloatingDockConfig.set(row.key, !FloatingDockConfig.bool(row.key));
                            toast(row.title + " · " + (FloatingDockConfig.bool(row.key) ? tr("Вкл.", "On") : tr("Выкл.", "Off")));
                            refresh();
                        } else if (row.items != null) showSelector(row);
                        else showInput(row);
                    });
                    results.addView(item, -1, -2);
                }
                if (results.getChildCount() == 0) results.addView(option(ctx, tr("Ничего не найдено", "No results")));
            }
        });
        field.setText(lastQuery);
        field.setSelection(field.length());
        showDialog(dialog);
    }

    private void libraryProblem() {
        message(tr("Не удалось открыть библиотеку", "Could not open library"),
                tr("Сохранённые данные не изменены. Попробуйте открыть их позже или восстановить резервную копию.",
                        "Saved data has not been changed. Try again later or restore a backup."), null, null);
    }

    private void library(boolean style) {
        Context ctx = getParentActivity();
        if (ctx == null) return;
        try {
            FloatingDockConfig.Library library = new FloatingDockConfig.Library(style);
            List<String> keys = library.names();
            ArrayList<String> items = new ArrayList<>();
            items.add(style ? tr("Сохранить свой стиль", "Save current style") : tr("Сохранить панель", "Save current dock"));
            Map<String, Object> current = FloatingDockConfig.snapshot(style);
            for (String key : keys) items.add((current.equals(library.get(key)) ? "✓  " : "") + key);
            showDialog(new AlertDialog.Builder(ctx, getResourceProvider()).setTitle(style ? tr("Мои стили", "My styles") : tr("Мои конфигурации", "My configurations"))
                    .setItems(items.toArray(new String[0]), (d, i) -> {
                        if (i == 0) nameEntry(library, null, false);
                        else entryActions(library, keys.get(i - 1), style);
                    }).create());
        } catch (RuntimeException error) { libraryProblem(); }
    }

    private void nameEntry(FloatingDockConfig.Library library, String old, boolean rename) {
        if (!rename && library.full()) { toast(tr("Библиотека заполнена", "Library full")); return; }
        EditText input = new EditText(getParentActivity());
        input.setSingleLine();
        input.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        if (old != null) { input.setText(old); input.selectAll(); }
        LinearLayout box = column();
        box.addView(input, -1, -2);
        AlertDialog dialog = new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(tr("Название", "Name")).setView(box)
                .setPositiveButton(tr("Сохранить", "Save"), null).setNegativeButton(tr("Отмена", "Cancel"), null).create();
        dialog.setOnShowListener(d -> dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString();
            if (name.trim().isEmpty()) { input.setError(tr("Введите название", "Enter a name")); return; }
            try {
                if (rename && !library.rename(old, name)) { input.setError(tr("Запись больше недоступна", "Entry no longer available")); return; }
                else if (!rename && library.add(name, old) == null) { input.setError(tr("Не удалось сохранить", "Could not save")); return; }
                dialog.dismiss();
                toast(tr("Сохранено", "Saved"));
                refresh();
            } catch (RuntimeException error) {
                input.setError(tr("Не удалось сохранить название", "Could not save the name"));
            }
        }));
        showDialog(dialog);
    }

    private void entryActions(FloatingDockConfig.Library library, String name, boolean style) {
        Map<String, Object> saved;
        try { saved = library.get(name); }
        catch (RuntimeException error) { libraryProblem(); return; }
        if (saved == null || saved.isEmpty()) { toast(tr("Конфигурация больше недоступна", "Configuration no longer available")); return; }
        String[] items = {tr("Применить", "Apply"), tr("Переименовать", "Rename"), tr("Создать копию", "Duplicate"),
                tr("Обновить", "Replace"), tr("Удалить", "Delete"), tr("Скопировать настройки", "Copy settings"),
                tr("Поделиться файлом .fdock", "Share .fdock file")};
        Context ctx = getParentActivity();
        if (ctx == null) return;
        LinearLayout box = column();
        NativeDockPreview preview = new NativeDockPreview(ctx, getResourceProvider());
        preview.setDraft(saved);
        box.addView(preview, -1, -2);
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(box, -1, -2);
        AlertDialog dialog = new AlertDialog.Builder(ctx, getResourceProvider()).setTitle(name).setView(scroll)
                .setNegativeButton(tr("Закрыть", "Close"), null).create();
        for (int i = 0; i < (style ? 5 : items.length); i++) {
            int action = i;
            TextView item = option(ctx, items[i]);
            if (i == 4) item.setTextColor(getThemedColor(Theme.key_text_RedBold));
            box.addView(item, -1, -2);
            item.setOnClickListener(v -> {
                dialog.dismiss();
                try {
                    switch (action) {
                        case 0:
                            if (style) { library.apply(name); refresh(); }
                            else applySections(saved, null);
                            break;
                        case 1: nameEntry(library, name, true); break;
                        case 2: nameEntry(library, name, false); break;
                        case 3: message(name, tr("Заменить текущими настройками?", "Replace with current settings?"), items[3], () -> {
                            try { if (!library.replace(name)) toast(tr("Запись больше недоступна", "Entry no longer available")); refresh(); } catch (RuntimeException error) { libraryProblem(); }
                        }); break;
                        case 4: message(name, tr("Удалить из библиотеки?", "Remove from library?"), items[4], () -> {
                            try { if (!library.delete(name)) toast(tr("Запись больше недоступна", "Entry no longer available")); refresh(); } catch (RuntimeException error) { libraryProblem(); }
                        }); break;
                        case 5: copySettings(FloatingDockConfig.exportJson(saved, name)); break;
                        case 6: shareConfig(saved, name); break;
                    }
                } catch (RuntimeException error) { libraryProblem(); }
            });
        }
        showDialog(dialog);
    }

    private boolean applySections(Map<String, Object> values, String importName) {
        Context ctx = getParentActivity();
        if (ctx == null || values == null || values.isEmpty()) return false;
        LinearLayout box = column();
        NativeDockPreview sample = new NativeDockPreview(ctx, getResourceProvider());
        box.addView(sample, -1, -2);
        EditText title = new EditText(ctx);
        if (importName != null) {
            title.setSingleLine();
            title.setHint(tr("Название панели", "Dock name"));
            title.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
            title.setHintTextColor(getThemedColor(Theme.key_dialogTextHint));
            title.setText(importName.isEmpty() ? tr("Моя панель", "My dock") : importName);
            box.addView(title, -1, -2);
        }
        String[] names = {tr("Оформление", "Appearance"), tr("Кнопки и порядок", "Buttons and order"),
                tr("Поиск", "Search"), tr("Нажатия и анимация", "Taps and animation")};
        int[] sections = {FloatingDockConfig.ALL};
        TextView saveOnly = option(ctx, tr("Только сохранить", "Save only"));
        TextView saveAndApply = option(ctx, tr("Сохранить и применить", "Save and apply"));
        ScrollView sectionScroll = new ScrollView(ctx);
        sectionScroll.addView(box, -1, -2);
        AlertDialog dialog = new AlertDialog.Builder(ctx, getResourceProvider()).setTitle(tr("Выберите разделы", "Choose sections")).setView(sectionScroll)
                .setPositiveButton(tr("Применить", "Apply"), null).setNegativeButton(tr("Отмена", "Cancel"), null).create();
        Runnable render = () -> {
            Map<String, Object> selected = FloatingDockConfig.selectSections(values, sections[0]);
            sample.setDraft(selected);
            View apply = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            for (View button : new View[]{apply, saveAndApply}) {
                if (button == null) continue;
                button.setEnabled(!selected.isEmpty());
                button.setAlpha(selected.isEmpty() ? .45f : 1f);
            }
        };
        for (int i = 0; i < names.length; i++) {
            int bit = 1 << i;
            if (FloatingDockConfig.selectSections(values, bit).isEmpty()) continue;
            CheckBox check = new CheckBox(ctx);
            check.setText(names[i]);
            check.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
            check.setMinHeight(dp(48));
            check.setChecked(true);
            check.setOnCheckedChangeListener((v, on) -> {
                sections[0] = on ? sections[0] | bit : sections[0] & ~bit;
                render.run();
            });
            box.addView(check, -1, -2);
        }
        View.OnClickListener finish = v -> {
            Map<String, Object> selected = FloatingDockConfig.selectSections(values, sections[0]);
            if (v != saveOnly && selected.isEmpty()) return;
            if (v == saveOnly || v == saveAndApply) {
                try {
                    String saved = new FloatingDockConfig.Library(false).importDocument(title.getText().toString(), values);
                    if (saved == null) { toast(tr("Библиотека заполнена", "Library full")); return; }
                    toast(tr("Сохранено в библиотеке — ", "Saved to library — ") + saved);
                } catch (RuntimeException error) {
                    title.setError(tr("Не удалось сохранить конфигурацию", "Could not save configuration"));
                    return;
                }
            }
            if (v != saveOnly) {
                try { FloatingDockConfig.apply(selected); }
                catch (RuntimeException error) { toast(tr("Не удалось применить настройки", "Could not apply settings")); return; }
            }
            dialog.dismiss();
            refresh();
        };
        if (importName != null) {
            TextView hint = option(ctx, tr("В библиотеке сохранится вся панель. Применятся только отмеченные разделы.",
                    "The library keeps the whole dock. Only selected sections apply."));
            hint.setBackground(null);
            box.addView(hint, -1, -2);
            saveOnly.setOnClickListener(finish);
            saveAndApply.setOnClickListener(finish);
            box.addView(saveOnly, -1, -2);
            box.addView(saveAndApply, -1, -2);
        }
        dialog.setOnShowListener(d -> {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(finish);
            render.run();
        });
        return showDialog(dialog) != null;
    }

    private boolean currentFileOperation(int generation) {
        return generation == fileGeneration && getParentActivity() != null && !isFinished && !isFinishing();
    }

    private int beginFileOperation() {
        pendingDocument = null;
        pendingDocumentName = null;
        pendingImportError = false;
        pendingFile = null;
        pendingFileName = null;
        return ++fileGeneration;
    }

    private void receiveImport(int generation, FloatingDockConfig.Document doc, String fallbackName) {
        if (!currentFileOperation(generation)) return;
        pendingDocument = doc;
        pendingDocumentName = doc != null && doc.name != null && !doc.name.isEmpty() ? doc.name : fallbackName;
        pendingImportError = doc == null;
        showPendingImport();
    }

    private void showPendingImport() {
        if (getParentActivity() == null || isFinished || isFinishing() || isPaused() || inTransitionAnimation) return;
        if (pendingImportError) {
            AlertDialog error = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(tr("Не удалось открыть файл", "Could not open file"))
                    .setMessage(tr("Выберите конфигурацию Floating Dock до 16 000 байт.", "Choose a Floating Dock configuration up to 16,000 bytes."))
                    .setPositiveButton(tr("Закрыть", "Close"), null).create();
            if (showDialog(error) != null) pendingImportError = false;
        } else if (pendingDocument != null && applySections(pendingDocument.values, pendingDocumentName)) {
            pendingDocument = null;
            pendingDocumentName = null;
        }
    }

    private void shareConfig(Map<String, Object> values, String name) {
        int generation = beginFileOperation();
        Utilities.globalQueue.postRunnable(() -> {
            File file;
            try {
                file = FloatingDockConfig.shareFile(ApplicationLoader.applicationContext.getCacheDir(), values, name);
            } catch (IOException | RuntimeException error) {
                AndroidUtilities.runOnUIThread(() -> {
                    if (currentFileOperation(generation)) toast(tr("Не удалось создать файл", "Could not create file"));
                });
                return;
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (!currentFileOperation(generation) || isPaused() || inTransitionAnimation || !isLastFragment()) return;
                try {
                    Uri uri = FileProvider.getUriForFile(getParentActivity(), ApplicationLoader.getApplicationId() + ".provider", file);
                    Intent share = new Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    getParentActivity().startActivity(Intent.createChooser(share, tr("Поделиться панелью", "Share dock")));
                } catch (RuntimeException error) {
                    toast(tr("Не удалось отправить файл", "Could not share file"));
                }
            });
        });
    }

    private void openConfig() {
        beginFileOperation();
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_DOCK);
        } catch (RuntimeException error) {
            toast(tr("Не удалось открыть выбор файла", "Could not open file picker"));
        }
    }

    private void openPendingImport() {
        showPendingImport();
        if (pendingFile == null || getParentActivity() == null || isFinished || isFinishing() || isPaused() || inTransitionAnimation) return;
        File file = pendingFile;
        String name = pendingFileName;
        pendingFile = null;
        pendingFileName = null;
        int generation = beginFileOperation();
        Utilities.globalQueue.postRunnable(() -> {
            FloatingDockConfig.Document doc;
            try (InputStream in = new FileInputStream(file)) {
                doc = FloatingDockConfig.readDocument(in);
            } catch (IOException | RuntimeException error) {
                AndroidUtilities.runOnUIThread(() -> receiveImport(generation, null, ""));
                return;
            }
            String fallbackName = name == null ? "" : name.replaceFirst("(?i)\\.fdock$", "");
            AndroidUtilities.runOnUIThread(() -> receiveImport(generation, doc, fallbackName));
        });
    }

    @Override public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != PICK_DOCK) { super.onActivityResultFragment(requestCode, resultCode, data); return; }
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null || isFinished) return;
        Uri uri = data.getData();
        readConfig(() -> ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri));
    }

    private interface ConfigSource { InputStream open() throws IOException; }

    private void readConfig(ConfigSource source) {
        int generation = beginFileOperation();
        Utilities.globalQueue.postRunnable(() -> {
            FloatingDockConfig.Document doc;
            try (InputStream in = source.open()) {
                doc = FloatingDockConfig.readDocument(in);
            } catch (IOException | RuntimeException error) {
                AndroidUtilities.runOnUIThread(() -> receiveImport(generation, null, ""));
                return;
            }
            AndroidUtilities.runOnUIThread(() -> receiveImport(generation, doc, ""));
        });
    }

    @Override public void onFragmentDestroy() {
        linkedRow.cancel();
        beginFileOperation();
        pendingFile = null;
        pendingFileName = null;
        super.onFragmentDestroy();
    }

    private void exportConfig() {
        copySettings(FloatingDockConfig.exportJson());
    }

    private void copySettings(String settings) {
        try {
            ClipboardManager cm = (ClipboardManager) ApplicationLoader.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Floating Dock", settings));
            toast(tr("Настройки скопированы", "Settings copied"));
        } catch (Throwable e) {
            message(tr("Не удалось скопировать", "Could not copy"), String.valueOf(e.getMessage()), null, null);
        }
    }

    private void importConfig() {
        int generation = beginFileOperation();
        try {
            Context ctx = ApplicationLoader.applicationContext;
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) {
                throw new IllegalArgumentException(tr("Буфер обмена пуст", "The clipboard is empty"));
            }
            FloatingDockConfig.Document doc = FloatingDockConfig.parseDocument(String.valueOf(clip.getItemAt(0).getText()));
            receiveImport(generation, doc, "");
        } catch (Throwable e) {
            message(tr("Не удалось импортировать", "Could not import"), String.valueOf(e.getMessage()), null, null);
        }
    }

    private void confirmReset() {
        message(tr("Сбросить настройки?", "Reset settings?"),
                tr("Вернутся стандартные кнопки, размеры, цвета и поведение панели. Сохранённые конфигурации и стили останутся.",
                        "Restore the default buttons, dimensions, colors and behavior. Saved configurations and styles stay."),
                tr("Сбросить", "Reset"), () -> {
                    FloatingDockConfig.resetAll();
                    FloatingDockConfig.requestRebuild();
                    refresh();
                });
    }

    private void showDiagnostics() {
        final String report = "Floating Dock (native)\nbuttons=" + FloatingDockConfig.join(FloatingDockConfig.enabledKeys())
                + "\nsearch_placement=" + FloatingDockConfig.num("search_placement")
                + "\nsearch_chats_only=" + FloatingDockConfig.bool("search_chats_only")
                + "\nsize=" + FloatingDockConfig.num("width_dp") + "x" + FloatingDockConfig.num("height_dp") + " dp"
                + "\nicons=" + (FloatingDockConfig.num("icon_source") == 1 ? "material" : "pack/stock");
        message(tr("Состояние панели", "Dock status"), report, tr("Скопировать", "Copy"), () -> {
            try {
                ClipboardManager cm = (ClipboardManager) ApplicationLoader.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Floating Dock", report));
            } catch (Throwable ignore) {
            }
        });
    }

    private void toast(String s) {
        try {
            Toast.makeText(getParentActivity(), s, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignore) {
        }
    }

    private void message(String title, String text, String positive, final Runnable onPositive) {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
        b.setTitle(title);
        b.setMessage(text);
        if (positive != null) {
            b.setPositiveButton(positive, (d, w) -> {
                if (onPositive != null) {
                    onPositive.run();
                }
            });
            b.setNegativeButton(tr("Отмена", "Cancel"), null);
        } else {
            b.setPositiveButton("OK", null);
        }
        showDialog(b.create());
    }

    private void refresh() {
        buildRows();
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    // ---------------------------------------------------------------- значения строк
    private String valueOf(Row r) {
        if (r.key == null) {
            return r.sub;
        }
        if (r.items != null) {
            int v = FloatingDockConfig.num(r.key);
            return v >= 0 && v < r.items.length ? r.items[v] : String.valueOf(v);
        }
        Object def = FloatingDockConfig.defaultValue(r.key);
        if (def instanceof Integer) {
            return String.valueOf(FloatingDockConfig.num(r.key));
        }
        String s = FloatingDockConfig.str(r.key);
        return s.isEmpty() ? tr("авто", "auto") : s;
    }

    private void onRowClick(Row r, int position) {
        if (r.type == T_SWITCH) {
            FloatingDockConfig.set(r.key, !FloatingDockConfig.bool(r.key));
            refresh();
            return;
        }
        if (r.type != T_VALUE) {
            return;
        }
        if (r.action != null) {
            r.action.run();
            return;
        }
        if (r.items != null) {
            showSelector(r);
        } else {
            showInput(r);
        }
    }

    private void showSelector(final Row r) {
        if (getParentActivity() == null) {
            return;
        }
        if (r.key.startsWith("icon_normal_")) {
            editIcons(r.key.substring("icon_normal_".length()));
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
        b.setTitle(r.title);
        b.setItems(r.items, (DialogInterface d, int which) -> {
            if (r.key.equals("style_preset")) {
                if (which >= 1) {
                    FloatingDockConfig.applyAppearancePreset(which);
                } else {
                    FloatingDockConfig.set("style_preset", 0);
                }
            } else {
                FloatingDockConfig.set(r.key, which);
            }
            refresh();
        });
        showDialog(b.create());
    }

    private static boolean validNumber(String key, int value, int[] limits) {
        return limits != null && value >= limits[0] && value <= limits[1]
                && (value == 0 || !(key.equals("width_dp") && value < 120
                || key.equals("height_dp") && value < 40 || key.equals("search_icon_dp") && value < 18));
    }

    private static int sliderNumber(String key, int value) {
        if (value <= 0) return value;
        int minimum = switch (key) {
            case "width_dp" -> 120;
            case "height_dp" -> 40;
            case "search_icon_dp" -> 18;
            default -> 0;
        };
        return Math.max(minimum, value);
    }

    private static final class PreviewUpdateThrottle {
        private final View preview;
        private final Runnable task;
        private boolean pending, closed;

        PreviewUpdateThrottle(View preview, Runnable update) {
            this.preview = preview;
            task = () -> {
                pending = false;
                if (closed) return;
                if (preview.isAttachedToWindow()) {
                    update.run();
                } else {
                    // A detached View queues the retry for its next attachment.
                    request();
                }
            };
        }

        void request() {
            if (pending || closed) return;
            pending = true;
            // Keep the first deadline while the user drags; update reads the latest value.
            if (!preview.postDelayed(task, 100)) pending = false;
        }

        void cancel() {
            closed = true;
            pending = false;
            preview.removeCallbacks(task);
        }
    }

    private void showInput(final Row r) {
        Context ctx = getParentActivity();
        if (ctx == null) return;
        if (FloatingDockConfig.COLOR_KEYS.contains(r.key)) {
            editColor(r);
            return;
        }
        EditText edit = new EditText(ctx);
        boolean number = FloatingDockConfig.defaultValue(r.key) instanceof Integer;
        edit.setInputType(number ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED : InputType.TYPE_CLASS_TEXT);
        edit.setSingleLine(true);
        edit.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        edit.setHintTextColor(getThemedColor(Theme.key_dialogTextHint));
        String current = number ? String.valueOf(FloatingDockConfig.num(r.key)) : FloatingDockConfig.str(r.key);
        edit.setText(current);
        edit.setSelection(edit.length());
        LinearLayout box = column();
        NativeDockPreview preview = number ? new NativeDockPreview(ctx, getResourceProvider()) : null;
        int[] limits = number ? FloatingDockConfig.limits(r.key) : null;
        SeekBar slider = number && limits != null ? new SeekBar(ctx) : null;
        Runnable update = () -> {
            if (preview == null || slider == null) return;
            try {
                int numberValue = Integer.parseInt(edit.getText().toString().trim());
                if (validNumber(r.key, numberValue, limits)) {
                    slider.setProgress(numberValue - limits[0]);
                    preview.setDraft(Map.of(r.key, numberValue));
                }
            } catch (NumberFormatException ignored) { }
        };
        PreviewUpdateThrottle updates = slider != null ? new PreviewUpdateThrottle(preview, update) : null;
        if (slider != null) {
            slider.setMax(limits[1] - limits[0]);
            slider.setContentDescription(r.title);
            slider.setProgress(FloatingDockConfig.num(r.key) - limits[0]);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar bar) { }
                @Override public void onStopTrackingTouch(SeekBar bar) { }
                @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    edit.setText(String.valueOf(sliderNumber(r.key, progress + limits[0])));
                    edit.setSelection(edit.length());
                }
            });
            edit.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence value, int start, int before, int count) { }
                @Override public void afterTextChanged(Editable value) {
                    updates.request();
                }
            });
            box.addView(preview, -1, -2);
            box.addView(slider, -1, dp(48));
        }
        box.addView(edit, -1, -2);
        ScrollView scroll = new ScrollView(ctx);
        scroll.setFillViewport(false);
        scroll.addView(box, -1, -2);
        AlertDialog.Builder b = new AlertDialog.Builder(ctx, getResourceProvider()).setTitle(r.title).setView(scroll);
        if (r.sub != null) b.setMessage(r.sub);
        b.setPositiveButton(tr("Сохранить", "Save"), null);
        b.setNegativeButton(tr("Отмена", "Cancel"), null);
        b.setNeutralButton(tr("По умолчанию", "Default"), null);
        AlertDialog dialog = b.create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v -> {
                edit.setText(String.valueOf(FloatingDockConfig.defaultValue(r.key)));
                edit.setSelection(edit.length());
                edit.setError(null);
            });
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = edit.getText().toString().trim();
            Object typed = value;
            if (number) {
                try {
                    int n = Integer.parseInt(value);
                    if (!validNumber(r.key, n, limits)) throw new NumberFormatException();
                    typed = n;
                } catch (NumberFormatException invalid) {
                    edit.setError(r.sub != null ? r.sub : tr("Проверьте значение", "Check the value"));
                    return;
                }
            }
            String normalizedLabel = value.replaceAll("\\s+", " ");
            if (r.key.startsWith("label_") && normalizedLabel.codePointCount(0, normalizedLabel.length()) > 32) {
                edit.setError(tr("Название должно быть не длиннее 32 символов", "Keep the label to 32 characters"));
                return;
            }
            FloatingDockConfig.set(r.key, typed);
            dialog.dismiss();
            refresh();
            });
        });
        showDialog(dialog, dismissed -> { if (updates != null) updates.cancel(); });
    }

    private void editColor(Row row) {
        Context ctx = getParentActivity();
        LinearLayout box = column();
        EditText hex = new EditText(ctx);
        hex.setSingleLine();
        hex.setHint("#RRGGBB");
        hex.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        hex.setHintTextColor(getThemedColor(Theme.key_dialogTextHint));
        NativeDockPreview live = new NativeDockPreview(ctx, getResourceProvider());
        box.addView(live, -1, -2);
        View sample = new View(ctx);
        box.addView(sample, -1, dp(44));
        box.addView(hex, -1, -2);
        Runnable update = () -> {
            String value = hex.getText().toString().trim();
            if (FloatingDockConfig.parseHex(value) != null) live.setDraft(Map.of(row.key, value));
        };
        PreviewUpdateThrottle updates = new PreviewUpdateThrottle(live, update);
        String[] labels = {tr("Оттенок", "Hue"), tr("Насыщенность", "Saturation"), tr("Яркость", "Brightness")};
        SeekBar[] sliders = new SeekBar[3];
        float[] hsv = new float[3];
        boolean[] writing = {false};
        for (int i = 0; i < 3; i++) {
            int index = i;
            SeekBar slider = sliders[i] = new SeekBar(ctx);
            slider.setContentDescription(labels[i]);
            slider.setMax(i == 0 ? 359 : 100);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onStartTrackingTouch(SeekBar bar) {}
                public void onStopTrackingTouch(SeekBar bar) {}
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    hsv[index] = progress / (index == 0 ? 1f : 100f);
                    writing[0] = true;
                    hex.setText(String.format(Locale.ROOT, "#%06X", Color.HSVToColor(hsv) & 0xffffff));
                    hex.setSelection(hex.length());
                    writing[0] = false;
                }
            });
            TextView title = option(ctx, labels[i]);
            title.setMinHeight(dp(22));
            box.addView(title, -1, -2);
            box.addView(slider, -1, dp(44));
        }
        hex.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable text) {
                Integer color = FloatingDockConfig.parseHex(text.toString());
                if (color == null) return;
                sample.setBackground(FloatingDockStyle.pill(color, dp(16)));
                updates.request();
                if (writing[0]) return;
                Color.colorToHSV(color, hsv);
                for (int i = 0; i < 3; i++) sliders[i].setProgress(Math.round(hsv[i] * (i == 0 ? 1 : 100)));
            }
        });
        String current = FloatingDockConfig.str(row.key);
        hex.setText(current.isEmpty() ? String.format(Locale.ROOT, "#%06X", getThemedColor(Theme.key_windowBackgroundWhiteBlueText) & 0xffffff) : current);
        List<String> recent = FloatingDockConfig.recentColors();
        if (!recent.isEmpty()) {
            HorizontalScrollView scroll = new HorizontalScrollView(ctx);
            LinearLayout strip = new LinearLayout(ctx);
            for (String value : recent) {
                View chip = new View(ctx);
                chip.setContentDescription(value);
                chip.setBackground(FloatingDockStyle.pill(FloatingDockConfig.parseHex(value), dp(22)));
                chip.setOnClickListener(v -> hex.setText(value));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
                lp.setMarginEnd(dp(6));
                strip.addView(chip, lp);
            }
            scroll.addView(strip);
            box.addView(scroll, -1, -2);
        }
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(box, -1, -2);
        AlertDialog dialog = new AlertDialog.Builder(ctx, getResourceProvider()).setTitle(row.title).setView(scroll)
                .setPositiveButton(tr("Сохранить", "Save"), null).setNegativeButton(tr("Отмена", "Cancel"), null)
                .setNeutralButton(tr("Авто", "Auto"), (d, w) -> { FloatingDockConfig.saveColor(row.key, ""); refresh(); }).create();
        dialog.setOnShowListener(d -> dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = hex.getText().toString().trim();
            if (FloatingDockConfig.parseHex(value) == null) { hex.setError(tr("Проверьте HEX-цвет", "Check the HEX color")); return; }
            FloatingDockConfig.saveColor(row.key, value);
            dialog.dismiss();
            refresh();
        }));
        showDialog(dialog, dismissed -> updates.cancel());
    }

    // ---------------------------------------------------------------- BaseFragment
    @Override
    public boolean isSupportEdgeToEdge() { return true; }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() { return listView; }

    @Override
    protected int getSettingsHeaderGap() { return 6; }

    @Override
    public View createView(Context context) {
        String[] titles = {tr("Настройки дока", "Dock settings"), tr("Размеры и форма", "Size and shape"),
                tr("Поиск", "Search"), tr("Цвета", "Colors"), tr("Нажатия и анимация", "Taps and animation"),
                tr("Названия и значки", "Labels and icons"), tr("Галерея стилей", "Style gallery")};
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(titles[Math.max(0, Math.min(titles.length - 1, page))]);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });
        FrameLayout frame = new FrameLayout(context);
        fragmentView = frame;
        frame.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        buildRows();
        listView = new RecyclerListView(context);
        listView.setSettingsGroupTypes(T_HEADER, T_SWITCH, T_VALUE);
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listView.setVerticalScrollBarEnabled(false);
        adapter = new Adapter(context);
        listView.setAdapter(adapter);
        if (RecyclerListView.materialSettingsEnabled()) {
            listView.setSettingsSections(true);
        }
        listView.setOnItemClickListener((view, position) -> {
            if (position >= 0 && position < rows.size()) {
                onRowClick(rows.get(position), position);
            }
        });
        frame.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        applyStandaloneSettingsHeader(listView);
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (pendingRowKey != null) {
            String key = pendingRowKey;
            pendingRowKey = null;
            linkedRow.request(() -> {
                for (int i = 0; i < rows.size(); i++) if (key.equals(rows.get(i).key)) return i;
                return RecyclerView.NO_POSITION;
            }, null);
        }
        linkedRow.resume();
        openPendingImport();
        if (adapter != null) {
            refresh();
        }
    }

    private final class PreviewCard extends LinearLayout {
        final TextView title, subtitle, action;
        final NativeDockPreview preview;

        PreviewCard(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(dp(18), dp(14), dp(18), dp(14));
            setBackground(FloatingDockStyle.pill(getThemedColor(Theme.key_windowBackgroundWhite), dp(24)));
            title = new TextView(context);
            title.setTextSize(20);
            title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            addView(title, -1, -2);
            subtitle = new TextView(context);
            subtitle.setTextSize(14);
            subtitle.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
            subtitle.setPadding(0, dp(4), 0, dp(8));
            addView(subtitle, -1, -2);
            preview = new NativeDockPreview(context, getResourceProvider());
            addView(preview, -1, -2);
            action = option(context, "");
            action.setGravity(Gravity.CENTER);
            action.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueText));
            addView(action, -1, -2);
        }

        void bind(Row row) {
            if (row.type == T_PREVIEW) {
                title.setText(tr("Ваш Floating Dock", "Your Floating Dock"));
                subtitle.setText(tr("Живой вид панели • настройки вступают в силу сразу", "Current dock • changes apply immediately"));
                preview.setDraft(null);
                action.setText(tr("Открыть галерею стилей", "Explore styles"));
                action.setOnClickListener(v -> presentFragment(new FloatingDockSettingsActivity(PAGE_STYLES)));
                return;
            }
            NativeDockPresets.Preset preset = row.preset;
            title.setText(preset.title());
            subtitle.setText(preset.description());
            preview.setDraft(preset.values);
            boolean selected = preset.matches(FloatingDockConfig.snapshot(false));
            action.setText(selected ? tr("Применён", "Applied") : tr("Примерить стиль", "Use this style"));
            action.setEnabled(!selected);
            action.setOnClickListener(v -> {
                if (!preset.matches(FloatingDockConfig.snapshot(false))) {
                    applySections(preset.values, null);
                }
            });
        }
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {
        private final Context context;

        Adapter(Context context) {
            this.context = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            return type == T_SWITCH || type == T_VALUE;
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position).type;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case T_PREVIEW:
                case T_STYLE:
                    view = new PreviewCard(context);
                    break;
                case T_HEADER:
                    view = new HeaderCell(context);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                case T_SWITCH:
                    view = new TextCheckCell(context);
                    if (listView.hasMaterialSettings()) ((TextCheckCell) view).setWrapTitle(true);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                case T_VALUE:
                    view = new TextSettingsCell(context);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                default:
                    view = new TextInfoPrivacyCell(context);
                    break;
            }
            RecyclerView.LayoutParams layoutParams = new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT);
            if (viewType == T_PREVIEW || viewType == T_STYLE) layoutParams.setMargins(dp(12), dp(8), dp(12), dp(8));
            view.setLayoutParams(layoutParams);
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            Row r = rows.get(position);
            boolean divider = !listView.hasMaterialSettings() && position + 1 < rows.size() && rows.get(position + 1).type != T_INFO
                    && rows.get(position + 1).type != T_HEADER;
            switch (holder.getItemViewType()) {
                case T_PREVIEW:
                case T_STYLE:
                    ((PreviewCard) holder.itemView).bind(r);
                    break;
                case T_HEADER:
                    ((HeaderCell) holder.itemView).setText(r.title);
                    break;
                case T_SWITCH: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    if (r.sub != null) {
                        cell.setTextAndValueAndCheck(r.title, r.sub, FloatingDockConfig.bool(r.key), true, divider);
                    } else {
                        cell.setTextAndCheck(r.title, FloatingDockConfig.bool(r.key), divider);
                    }
                    break;
                }
                case T_VALUE: {
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    cell.setTextColor(Theme.getColor(r.red ? Theme.key_text_RedBold : Theme.key_windowBackgroundWhiteBlackText));
                    String value = r.action != null ? r.sub : valueOf(r);
                    if (value != null) {
                        cell.setTextAndValue(r.title, value, divider);
                    } else {
                        cell.setText(r.title, divider);
                    }
                    break;
                }
                default:
                    ((TextInfoPrivacyCell) holder.itemView).setText(r.title);
                    holder.itemView.setBackground(listView.hasMaterialSettings() ? null : Theme.getThemedDrawable(context, R.drawable.greydivider_bottom,
                            Theme.key_windowBackgroundGrayShadow));
                    break;
            }
        }
    }
}
