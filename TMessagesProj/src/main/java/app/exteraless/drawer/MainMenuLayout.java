package app.exteraless.drawer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.exteraless.appearance.AppearanceConfig;

import org.telegram.ui.MainTabsLayout;

/**
 * Порядок и видимость пунктов главного меню.
 *
 * exteraGram хранит два JSON-массива, {@code mainMenuLayout} и {@code mainMenuHiddenItems}
 * ({@code com/exteragram/messenger/ExteraConfig.java:1333-1380}, сохранение — {@code :1474}).
 * У нас координатор завёл один строковый ключ {@code OEAppearanceMainMenuLayout}, поэтому оба
 * списка лежат в нём: {@code "видимые;скрытые"}, id через запятую. Пустая строка — «настройку
 * не трогали», тогда берётся дефолт из {@link #getDefaultLayout()}.
 *
 * Формат намеренно текстовый: его читает и пишет ещё и экран-редактор пунктов.
 */
public final class MainMenuLayout {

    private static final String SECTION_SEPARATOR = ";";
    private static final String ID_SEPARATOR = ",";

    private MainMenuLayout() {
    }

    /**
     * Дефолтная раскладка: состав зависит от того, скрыта ли нижняя панель. Когда она
     * видна, «Профиль», «Контакты» и «Настройки» уже лежат во вкладках и в меню не
     * дублируются. Порядок пунктов — как в {@code ExteraConfig.getDefaultMainMenuLayout()}.
     */
    public static List<Integer> getDefaultLayout() {
        final boolean bottomBarHidden = isBottomNavigationBarHidden();
        final ArrayList<Integer> layout = new ArrayList<>();
        layout.add(MainMenuItem.ARCHIVE.getId());
        if (bottomBarHidden) {
            layout.add(MainMenuItem.PROFILE.getId());
        }
        layout.add(MainMenuItem.NEW_GROUP.getId());
        if (bottomBarHidden) {
            layout.add(MainMenuItem.CONTACTS.getId());
        }
        layout.add(MainMenuItem.SAVED.getId());
        layout.add(MainMenuItem.WALLET.getId());
        layout.add(MainMenuItem.FEED.getId());
        layout.add(MainMenuItem.BOTS.getId());
        if (bottomBarHidden) {
            layout.add(MainMenuItem.SETTINGS.getId());
        }
        return layout;
    }

    /** Видимые пункты в порядке показа. Разделители ({@link MainMenuItem#DIVIDER}) тоже здесь. */
    public static List<Integer> getLayout() {
        return parse()[0];
    }

    /** Спрятанные пункты — их показывает только экран-редактор. */
    public static List<Integer> getHiddenItems() {
        return parse()[1];
    }

    /** Read both canonical halves together, without changing the saved layout. */
    public static List<Integer>[] getSnapshot() {
        return parse();
    }

    /**
     * Записывает нормализованную раскладку: все известные пункты находятся ровно
     * в одном списке, а «Настройки» доступны при выключенной нижней панели.
     */
    public static void save(List<Integer> layout, List<Integer> hidden) {
        final List<Integer>[] normalized = normalize(layout, hidden);
        AppearanceConfig.mainMenuLayout.setConfigString(serialize(normalized[0], normalized[1]));
    }

    /**
     * Import an explicitly supplied half or both halves together. A null half
     * means it was absent/rejected, distinct from an explicitly empty list.
     * With both halves, the imported visible order wins contradictory entries.
     * With only hidden IDs, explicitly requested hiding takes precedence over
     * the previous visible list; other visible IDs retain their order.
     */
    public static void saveImported(List<Integer> visibleOrNull, List<Integer> hiddenOrNull) {
        if (visibleOrNull == null && hiddenOrNull == null) return;
        if (visibleOrNull != null && hiddenOrNull != null) {
            save(visibleOrNull, hiddenOrNull);
            return;
        }

        final List<Integer>[] current = parse();
        if (visibleOrNull != null) {
            save(visibleOrNull, current[1]);
        } else {
            final Set<Integer> explicitlyHidden = new HashSet<>(hiddenOrNull);
            // Dividers never belong to the hidden section.
            explicitlyHidden.remove(MainMenuItem.DIVIDER.getId());
            final ArrayList<Integer> visible = new ArrayList<>(current[0]);
            visible.removeIf(explicitlyHidden::contains);
            save(visible, hiddenOrNull);
        }
    }

    /** Сбрасывает раскладку в дефолт (пустая строка = «не настраивали»). */
    public static void reset() {
        AppearanceConfig.mainMenuLayout.setConfigString("");
    }

    /**
     * Настраивал ли пользователь раскладку. Пока нет — потребители обязаны показывать
     * ровно то, что показывали до появления настройки (правило «дефолт = как было»).
     */
    public static boolean isCustomized() {
        AppearanceConfig.ensureLoaded();
        final String raw = AppearanceConfig.mainMenuLayout.String();
        return raw != null && !raw.isEmpty();
    }

    /** Все известные пункты, кроме разделителя, — для экрана-редактора. */
    public static List<Integer> getAllItemIds() {
        final ArrayList<Integer> ids = new ArrayList<>();
        for (MainMenuItem item : MainMenuItem.values()) {
            if (item != MainMenuItem.DIVIDER) {
                ids.add(item.getId());
            }
        }
        return ids;
    }

    // ---- внутреннее ----

    private static boolean isBottomNavigationBarHidden() {
        try {
            // Тот же смысл, что у BottomNavigationBar.hidden().
            return MainTabsLayout.isBottomNavigationHidden();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Возвращает {@code [видимые, скрытые]}. Неизвестные id выкидываются, новые
     * (появившиеся с обновлением) дописываются в скрытые — как в exteraGram при миграции.
     */
    private static List<Integer>[] parse() {
        AppearanceConfig.ensureLoaded();
        final String raw = AppearanceConfig.mainMenuLayout.String();

        final ArrayList<Integer> visible = new ArrayList<>();
        final ArrayList<Integer> hidden = new ArrayList<>();

        if (raw == null || raw.isEmpty()) {
            visible.addAll(getDefaultLayout());
        } else {
            final String[] sections = raw.split(SECTION_SEPARATOR, -1);
            readIds(sections.length > 0 ? sections[0] : "", visible, true);
            readIds(sections.length > 1 ? sections[1] : "", hidden, false);
        }

        return normalize(visible, hidden);
    }

    /** Read-only canonical partition for stored text, editor saves, imports and plugin drafts. */
    public static List<Integer>[] normalize(List<Integer> layout, List<Integer> hiddenItems) {
        return normalize(layout, hiddenItems, isBottomNavigationBarHidden());
    }

    /** Compare two drafts under one navigation-policy snapshot, without writing either. */
    public static boolean sameNormalizedLayout(List<Integer> firstVisible, List<Integer> firstHidden,
            List<Integer> secondVisible, List<Integer> secondHidden) {
        final boolean bottomBarHidden = isBottomNavigationBarHidden();
        final List<Integer>[] first = normalize(firstVisible, firstHidden, bottomBarHidden);
        final List<Integer>[] second = normalize(secondVisible, secondHidden, bottomBarHidden);
        return first[0].equals(second[0]) && first[1].equals(second[1]);
    }

    private static List<Integer>[] normalize(List<Integer> layout, List<Integer> hiddenItems,
            boolean bottomBarHidden) {
        final ArrayList<Integer> visible = new ArrayList<>();
        final ArrayList<Integer> hidden = new ArrayList<>();
        final Set<Integer> seen = new HashSet<>();

        // The plugin facade exposes mutable erased Java lists. Ignore wrong
        // boxed types just as unknown IDs, instead of throwing on a cast.
        for (Object value : layout) {
            if (!(value instanceof Integer)) continue;
            final Integer id = (Integer) value;
            final MainMenuItem item = MainMenuItem.getById(id);
            if (item == MainMenuItem.DIVIDER) {
                visible.add(id);
            } else if (item != null && seen.add(id)) {
                visible.add(id);
            }
        }
        // Visible wins if old or imported data contains an ordinary ID in
        // both lists. Hidden items retain their first valid occurrence/order.
        for (Object value : hiddenItems) {
            if (!(value instanceof Integer)) continue;
            final Integer id = (Integer) value;
            final MainMenuItem item = MainMenuItem.getById(id);
            if (item != null && item != MainMenuItem.DIVIDER && seen.add(id)) {
                hidden.add(id);
            }
        }
        // Missing/new ordinary items are hidden, in the stable registry order.
        for (Integer id : getAllItemIds()) {
            if (seen.add(id)) {
                hidden.add(id);
            }
        }
        ensureSettingsVisibility(visible, hidden, bottomBarHidden);

        @SuppressWarnings("unchecked") final List<Integer>[] result = new List[]{
                Collections.unmodifiableList(visible),
                Collections.unmodifiableList(hidden)
        };
        return result;
    }

    private static void readIds(String section, ArrayList<Integer> out, boolean allowDivider) {
        if (section == null || section.isEmpty()) {
            return;
        }
        for (String part : section.split(ID_SEPARATOR)) {
            final String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            final int id;
            try {
                id = Integer.parseInt(trimmed);
            } catch (NumberFormatException e) {
                continue;
            }
            if (id == MainMenuItem.DIVIDER.getId()) {
                if (allowDivider) {
                    out.add(id);
                }
                continue;
            }
            if (MainMenuItem.getById(id) != null && !out.contains(id)) {
                out.add(id);
            }
        }
    }

    private static void ensureSettingsVisibility(List<Integer> visible, List<Integer> hidden,
            boolean bottomBarHidden) {
        if (!bottomBarHidden) {
            return;
        }
        final Integer settings = MainMenuItem.SETTINGS.getId();
        if (visible.contains(settings)) {
            return;
        }
        hidden.remove(settings);
        visible.add(settings);
    }

    private static String serialize(List<Integer> visible, List<Integer> hidden) {
        return join(visible) + SECTION_SEPARATOR + join(hidden);
    }

    private static String join(List<Integer> ids) {
        final StringBuilder sb = new StringBuilder();
        for (Integer id : ids) {
            if (sb.length() > 0) {
                sb.append(ID_SEPARATOR);
            }
            sb.append(id);
        }
        return sb.toString();
    }

    /** Утилита для редактора: раскладка «как сейчас», но уже изменяемая. */
    public static ArrayList<Integer> getLayoutMutable() {
        return new ArrayList<>(getLayout());
    }

    /** Утилита для редактора: скрытые пункты, но уже изменяемые. */
    public static ArrayList<Integer> getHiddenItemsMutable() {
        return new ArrayList<>(getHiddenItems());
    }

    /** Для тестов и отладки: разбор произвольной строки в том же формате. */
    static List<Integer> parseIds(String section) {
        final ArrayList<Integer> out = new ArrayList<>();
        readIds(section, out, true);
        return out;
    }
}
