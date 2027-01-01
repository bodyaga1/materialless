package app.exteraless.settingslist;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.SettingsActivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Порт логики плагина material_settings_list для главного экрана настроек:
 * «Убрать мусор», «Перегруппировать настройки», свой порядок пунктов, разделители.
 */
public final class SettingsListTweaks {

    /** «Лог изменений»: обычный пункт списка, входит в разделы и переставляется вместе с остальными. */
    public static final int ID_CHANGELOG = -10;

    /** Идентификатор пункта плагинов, сохранённый для настроек порядка. */
    public static final int ID_PLUGINS = -4;

    private static final int ID_PREMIUM = 11, ID_STARS = 12, ID_TON = 13, ID_BUSINESS = 15, ID_GIFT = 16, ID_WALLET = 25;
    private static final int[] HELP_IDS = {17, 18, 23, 19};

    /** Группы пунктов при включённом «Перегруппировать настройки» (из DEX плагина). */
    private static final int[][] GROUPS = {
            {ID_CHANGELOG, 7, -1, 100},
            {0, 1, 3, 8},
            {2, 10, 101},
            {5, 6, 9},
            {ID_PREMIUM, ID_STARS, ID_TON, ID_WALLET, ID_BUSINESS, ID_GIFT},
            {4, 17, 18, 23, 19},
            {24, 26, 20, 21, 22},
    };

    /** В Expressive-режиме materialless и плагины доступны в компактных плитках. */
    private static final int[][] GROUPS_EXPRESSIVE = {
            {0, 1, 3, 8},
            {2, 101, 5, 6, 7},
            {10, 9},
            {ID_CHANGELOG, -1, ID_PLUGINS, 100},
            {ID_PREMIUM, ID_STARS, ID_TON, ID_WALLET, ID_BUSINESS, ID_GIFT},
            {4, 17, 18, 23, 19},
            {24, 26, 20, 21, 22},
    };

    private static boolean expressiveOn() {
        return app.exteraless.features.BuiltInFeatures.expressiveSettings();
    }

    private static int[][] groups() {
        return expressiveOn() ? GROUPS_EXPRESSIVE : GROUPS;
    }

    private SettingsListTweaks() {
    }

    // ------------------------------------------------------------------ предикаты
    private static boolean isOption(UItem item) {
        return item != null && item.instanceOf(SettingsActivity.SettingCell.Factory.class);
    }

    private static boolean isPureShadow(UItem item) {
        return item != null && item.viewType == UniversalAdapter.VIEW_TYPE_SHADOW;
    }

    private static boolean isVersionShadow(UItem item) {
        return item != null && item.viewType == UniversalAdapter.VIEW_TYPE_CUSTOM_SHADOW;
    }

    private static boolean isHeader(UItem item) {
        return item != null && item.viewType == UniversalAdapter.VIEW_TYPE_HEADER;
    }

    // ------------------------------------------------------------------ главный вход
    public static void apply(ArrayList<UItem> items) {
        if (!MslConfig.enabled() && !expressiveOn()) {
            return;
        }
        try {
            applyInternal(items);
        } catch (Throwable ignore) {
            // список остаётся как был: лучше стоковые настройки, чем падение
        }
    }

    private static void applyInternal(ArrayList<UItem> items) {
        List<UItem> list = new ArrayList<>(items);
        moveChangelogBeforeOptions(list);
        boolean listCustomization = MslConfig.enabled();
        if (listCustomization && MslConfig.anyDebloat()) {
            list = applyDebloat(list);
        }
        if (expressiveOn() && app.exteraless.features.BuiltInFeatures.hideUnusedSettings()) {
            list.removeIf(item -> isOption(item) && (item.id == ID_PREMIUM || item.id == ID_STARS
                    || item.id == ID_TON || item.id == ID_BUSINESS || item.id == ID_GIFT || item.id == ID_WALLET));
        }
        if (!expressiveOn() && MslConfig.useDefaultSections()) {
            list = applyDefaultSections(list);
            rememberKnown(list);
            items.clear();
            items.addAll(cleanShadows(list));
            return;
        }
        rememberKnown(list);
        if (expressiveOn()) {
            list.removeIf(item -> isOption(item) && MslConfig.isItemHidden(item.id));
        }
        boolean regroup = expressiveOn() || MslConfig.regroup();
        if (regroup) {
            list = applyRegroup(list);
        }
        if (!expressiveOn() || !regroup) applyCustomOrder(list);
        list = app.exteraless.features.BuiltInFeatures.expressiveSettings()
                ? applyExpressiveSections(list) : applySectionsOfThree(list);
        list = cleanShadows(list);
        items.clear();
        items.addAll(list);
    }

    /**
     * В стоковой раскладке «Лог изменений» стоит над аккаунтами. В карточке порядка аккаунты
     * закреплены сверху, а перетаскиваются только пункты, поэтому ставим «Лог изменений»
     * первым пунктом сразу после аккаунтов: дальше он ведёт себя как любой другой пункт.
     */
    private static void moveChangelogBeforeOptions(List<UItem> list) {
        int at = -1;
        for (int i = 0; i < list.size(); i++) {
            UItem it = list.get(i);
            if (isOption(it) && it.id == ID_CHANGELOG) {
                at = i;
                break;
            }
        }
        if (at < 0) {
            return;
        }
        UItem changelog = list.remove(at);
        if (at < list.size() && isPureShadow(list.get(at))) {
            list.remove(at);
        }
        int target = -1;
        for (int i = 0; i < list.size(); i++) {
            if (isOption(list.get(i))) {
                target = i;
                break;
            }
        }
        if (target < 0) {
            list.add(Math.min(at, list.size()), changelog);
        } else {
            list.add(target, changelog);
        }
    }

    // ------------------------------------------------------------------ убрать мусор
    private static List<UItem> applyDebloat(List<UItem> source) {
        List<Integer> hide = new ArrayList<>();
        if (MslConfig.debloat(MslConfig.DEBLOAT_PREMIUM)) hide.add(ID_PREMIUM);
        if (MslConfig.debloat(MslConfig.DEBLOAT_STARS)) hide.add(ID_STARS);
        if (MslConfig.debloat(MslConfig.DEBLOAT_TON)) hide.add(ID_TON);
        if (MslConfig.debloat(MslConfig.DEBLOAT_BUSINESS)) hide.add(ID_BUSINESS);
        if (MslConfig.debloat(MslConfig.DEBLOAT_GIFT)) hide.add(ID_GIFT);
        if (MslConfig.debloat(MslConfig.DEBLOAT_WALLET)) hide.add(ID_WALLET);
        final boolean help = MslConfig.debloat(MslConfig.DEBLOAT_HELP);
        if (help) {
            for (int id : HELP_IDS) hide.add(id);
        }
        final String helpTitle = LocaleController.getString(R.string.SettingsHelp);
        List<UItem> out = new ArrayList<>();
        for (UItem item : source) {
            if (isOption(item) && hide.contains(item.id)) {
                continue;
            }
            if (help && isHeader(item) && item.text != null && helpTitle.contentEquals(item.text)) {
                continue;
            }
            out.add(item);
        }
        return out;
    }

    // ------------------------------------------------------------------ список пунктов для карточки порядка
    private static void rememberKnown(List<UItem> list) {
        StringBuilder sb = new StringBuilder();
        for (UItem item : list) {
            if (!isOption(item) || item.id == 0 || item.text == null) {
                continue;
            }
            String title = item.text.toString().replace("|", " ").replace("\n", " ").trim();
            if (title.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) sb.append('|');
            sb.append(item.id).append(':').append(title);
        }
        String known = sb.toString();
        if (!known.equals(MslConfig.str(MslConfig.KEY_KNOWN))) {
            MslConfig.setStr(MslConfig.KEY_KNOWN, known);
        }
    }

    /** The initial compact menu: real section headings, without changing user-defined layouts. */
    private static List<UItem> applyDefaultSections(List<UItem> list) {
        int first = -1;
        int versionIndex = list.size();
        for (int i = 0; i < list.size(); i++) {
            if (first < 0 && isOption(list.get(i))) first = i;
            if (isVersionShadow(list.get(i))) versionIndex = i;
        }
        if (first < 0 || first >= versionIndex) return list;
        List<UItem> pending = new ArrayList<>();
        for (int i = first; i < versionIndex; i++) {
            UItem item = list.get(i);
            if (isOption(item)) pending.add(item);
            else if (!isHeader(item) && !isPureShadow(item)) return list;
        }
        // Profile, suggestions and other-account rows remain exactly where they were.
        int headerStart = first > 0 && isHeader(list.get(first - 1)) ? first - 1 : first;
        List<UItem> out = new ArrayList<>(list.subList(0, headerStart));
        appendDefaultSection(out, pending, new int[]{-1, ID_PLUGINS, 100, -2, -3, ID_CHANGELOG},
                app.exteraless.appearance.FloatingDockConfig.tr("Настройки клиента", "Client settings"));
        appendDefaultSection(out, pending, new int[]{0, 1, 3, 8},
                app.exteraless.appearance.FloatingDockConfig.tr("Аккаунт и безопасность", "Account and security"));
        appendDefaultSection(out, pending, new int[]{2, 7, 101, 27},
                app.exteraless.appearance.FloatingDockConfig.tr("Оформление и чаты", "Appearance and chats"));
        appendDefaultSection(out, pending, new int[]{5, 6, 26},
                app.exteraless.appearance.FloatingDockConfig.tr("Уведомления и данные", "Notifications and data"));
        appendDefaultSection(out, pending, new int[]{10, 9},
                app.exteraless.appearance.FloatingDockConfig.tr("Язык и производительность", "Language and performance"));
        appendDefaultSection(out, pending, new int[]{ID_PREMIUM, ID_STARS, ID_TON, ID_WALLET, ID_BUSINESS, ID_GIFT},
                app.exteraless.appearance.FloatingDockConfig.tr("Подписки и кошелёк", "Subscriptions and wallet"));
        appendDefaultSection(out, pending, new int[]{4, 17, 18, 23, 19}, LocaleController.getString(R.string.SettingsHelp));
        appendDefaultSection(out, pending, new int[]{24, 20, 21, 22}, LocaleController.getString(R.string.SettingsDebug));
        if (!pending.isEmpty()) appendDefaultSection(out, pending, null,
                app.exteraless.appearance.FloatingDockConfig.tr("Другие настройки", "Other settings"));
        out.addAll(list.subList(versionIndex, list.size()));
        return out;
    }

    private static void appendDefaultSection(List<UItem> out, List<UItem> pending, int[] ids, String title) {
        List<UItem> part = new ArrayList<>();
        if (ids == null) {
            part.addAll(pending);
            pending.clear();
        } else {
            for (int id : ids) {
                java.util.Iterator<UItem> iterator = pending.iterator();
                while (iterator.hasNext()) {
                    UItem item = iterator.next();
                    if (item.id == id) {
                        part.add(item);
                        iterator.remove();
                    }
                }
            }
        }
        if (part.isEmpty()) return;
        if (!out.isEmpty() && !isPureShadow(out.get(out.size() - 1)) && !isVersionShadow(out.get(out.size() - 1))) {
            out.add(UItem.asShadow(null));
        }
        out.add(UItem.asHeader(title));
        out.addAll(part);
    }

    // ------------------------------------------------------------------ перегруппировка
    private static List<UItem> applyRegroup(List<UItem> list) {
        int first = -1;
        int versionIdx = list.size();
        for (int i = 0; i < list.size(); i++) {
            UItem it = list.get(i);
            if (first < 0 && isOption(it)) {
                first = i;
            }
            if (isVersionShadow(it)) {
                versionIdx = i;
            }
        }
        if (first < 0 || first >= versionIdx) {
            return list;
        }
        List<UItem> head = new ArrayList<>(list.subList(0, first));
        List<UItem> tail = new ArrayList<>(list.subList(versionIdx, list.size()));
        Map<Integer, UItem> options = new LinkedHashMap<>();
        for (int i = first; i < versionIdx; i++) {
            UItem it = list.get(i);
            if (isOption(it)) {
                options.put(it.id, it);
            }
        }
        List<UItem> out = new ArrayList<>(head);
        boolean wroteGroup = false;
        int[][] sectionGroups = groups();
        for (int groupIndex = 0; groupIndex < sectionGroups.length; groupIndex++) {
            int[] group = sectionGroups[groupIndex];
            List<UItem> part = new ArrayList<>();
            for (int id : group) {
                if (expressiveOn() && groupOf(id) != groupIndex) continue;
                UItem it = options.remove(id);
                if (it != null) part.add(it);
            }
            if (expressiveOn()) {
                final int currentGroup = groupIndex;
                java.util.Iterator<Map.Entry<Integer, UItem>> iterator = options.entrySet().iterator();
                while (iterator.hasNext()) {
                    Map.Entry<Integer, UItem> entry = iterator.next();
                    if (groupOf(entry.getKey()) == currentGroup) {
                        part.add(entry.getValue());
                        iterator.remove();
                    }
                }
            }
            if (part.isEmpty()) {
                continue;
            }
            if (wroteGroup) {
                out.add(UItem.asShadow(null));
            }
            if (group[0] == 4 && containsId(part, 17)) {
                out.add(UItem.asHeader(LocaleController.getString(R.string.SettingsHelp)));
            } else if (group[0] == 24 && containsId(part, 20)) {
                out.add(UItem.asHeader(LocaleController.getString(R.string.SettingsDebug)));
            }
            if (expressiveOn()) applyCustomOrder(part);
            out.addAll(part);
            wroteGroup = true;
        }
        if (!options.isEmpty()) {
            if (wroteGroup) {
                out.add(UItem.asShadow(null));
            }
            out.addAll(options.values());
        }
        out.addAll(tail);
        return out;
    }

    private static boolean containsId(List<UItem> part, int id) {
        for (UItem it : part) {
            if (it.id == id) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ свой порядок
    public static int[] readOrder() {
        String raw = MslConfig.str(MslConfig.KEY_ORDER);
        if (raw.isEmpty()) {
            return new int[0];
        }
        List<Integer> ids = new ArrayList<>();
        for (String p : raw.split(",")) {
            p = p.trim();
            try {
                ids.add(Integer.parseInt(p));
            } catch (NumberFormatException ignore) {
            }
        }
        int[] out = new int[ids.size()];
        for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
        return out;
    }

    private static void applyCustomOrder(List<UItem> list) {
        int[] order = readOrder();
        if (order.length == 0) {
            return;
        }
        Map<Integer, Integer> pos = new LinkedHashMap<>();
        for (int i = 0; i < order.length; i++) pos.put(order[i], i);
        List<Integer> slots = new ArrayList<>();
        List<UItem> objs = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            UItem it = list.get(i);
            if (isOption(it) && it.id != 0 && it.text != null && pos.containsKey(it.id)) {
                slots.add(i);
                objs.add(it);
            }
        }
        List<UItem> sorted = new ArrayList<>(objs);
        sorted.sort((a, b) -> Integer.compare(pos.get(a.id), pos.get(b.id)));
        for (int i = 0; i < slots.size(); i++) {
            list.set(slots.get(i), sorted.get(i));
        }
    }

    // ------------------------------------------------------------------ разделы по 3 пункта
    /** Как в «Списке настроек»: другие аккаунты и пункты подряд, блоками по 3 (аккаунт + 2 пункта и т.д.). */
    public static final int PER_SECTION = 3;

    private static boolean isAccount(UItem item) {
        return item != null && item.instanceOf(SettingsActivity.AccountCell.Factory.class);
    }

    private static List<UItem> applySectionsOfThree(List<UItem> list) {
        // Шапка профиля сверху тоже кастомная тень, поэтому версию ищем с конца (последняя такая тень).
        int versionIdx = list.size();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (isVersionShadow(list.get(i))) {
                versionIdx = i;
                break;
            }
        }
        int start = -1;
        for (int i = 0; i < versionIdx; i++) {
            UItem it = list.get(i);
            if (isAccount(it) || isOption(it)) {
                start = i;
                // заголовок «Аккаунты» остаётся над первым блоком
                if (i > 0 && isHeader(list.get(i - 1))) {
                    start = i - 1;
                }
                break;
            }
        }
        if (start < 0) {
            return list;
        }
        List<UItem> out = new ArrayList<>(list.subList(0, start));
        UItem lead = list.get(start);
        int from = start;
        if (isHeader(lead)) {
            out.add(lead);
            from++;
        }
        List<UItem> cells = new ArrayList<>();
        for (int i = from; i < versionIdx; i++) {
            UItem it = list.get(i);
            if (isAccount(it) || isOption(it)) {
                cells.add(it);
            }
            // тени и заголовки внутри (Помощь, Отладка) заменяются разбиением по 3
        }
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0 && i % PER_SECTION == 0) {
                out.add(UItem.asShadow(null));
            }
            out.add(cells.get(i));
        }
        out.addAll(list.subList(versionIdx, list.size()));
        return out;
    }

    // ------------------------------------------------------------------ Expressive: карточка на пункт
    public static String groupTitle(int group) {
        if (expressiveOn()) {
            switch (group) {
                case 0: return app.exteraless.appearance.FloatingDockConfig.tr("Аккаунт и безопасность", "Account and security");
                case 1: return app.exteraless.appearance.FloatingDockConfig.tr("Чаты, уведомления и данные", "Chats, notifications and data");
                case 2: return app.exteraless.appearance.FloatingDockConfig.tr("Язык и энергопотребление", "Language and power");
                case 3: return app.exteraless.appearance.FloatingDockConfig.tr("Клиент", "Client");
                case 4: return app.exteraless.appearance.FloatingDockConfig.tr("Подписки и кошелёк", "Subscriptions and wallet");
                case 5: return LocaleController.getString(R.string.SettingsHelp);
                default: return LocaleController.getString(R.string.SettingsDebug);
            }
        }
        switch (group) {
            case 0: return app.exteraless.appearance.FloatingDockConfig.tr("Клиент", "Client");
            case 1: return app.exteraless.appearance.FloatingDockConfig.tr("Аккаунт и защита", "Account and security");
            case 2: return app.exteraless.appearance.FloatingDockConfig.tr("Чаты", "Chats");
            case 3: return app.exteraless.appearance.FloatingDockConfig.tr("Уведомления и данные", "Notifications and data");
            case 4: return "Telegram";
            case 5: return LocaleController.getString(R.string.SettingsHelp);
            default: return LocaleController.getString(R.string.SettingsDebug);
        }
    }

    public static int groupCount() {
        return groups().length;
    }

    /** Тонкий зазор между карточками одной группы (вместо стандартной тени высотой ~12dp). */
    private static UItem gap() {
        return UItem.asCustomShadow(new View(ApplicationLoader.applicationContext), 2);
    }

    public static int groupOf(int id) {
        final int[][] groups = groups();
        if (expressiveOn()) {
            int custom = MslConfig.itemGroup(id, -1);
            if (custom >= 0 && custom < groups.length) return custom;
        }
        for (int g = 0; g < groups.length; g++) {
            for (int v : groups[g]) {
                if (v == id) return g;
            }
        }
        return -1;
    }

    // Stable theme-relative seeds shared by all rows within each displayed section.
    // Zero in UItem.intValue means no group styling; encode the seed as seed + 1.
    private static int expressiveSectionStyle(int group) {
        return 1 + switch (group) {
            case 0 -> 0;  // circle / theme accent (as in materialless root)
            case 1 -> 5;  // flower
            case 2 -> 10; // clover
            case 3 -> 3;  // hexagon
            case 4 -> 2;  // diamond
            case 5 -> 7;  // cookie
            case 6 -> 9;  // asymmetric square
            default -> 1;
        };
    }

    /**
     * Стиль Material 3 Expressive: каждый пункт отдельной карточкой, группы подписаны акцентными заголовками.
     * Порядок пунктов остаётся прежним (стоковый, «перегруппировка» или свой порядок).
     */
    private static List<UItem> applyExpressiveSections(List<UItem> list) {
        int versionIdx = list.size();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (isVersionShadow(list.get(i))) {
                versionIdx = i;
                break;
            }
        }
        int start = -1;
        for (int i = 0; i < versionIdx; i++) {
            if (isAccount(list.get(i)) || isOption(list.get(i))) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            return list;
        }
        List<UItem> out = new ArrayList<>(list.subList(0, start));
        int lastGroup = Integer.MIN_VALUE;
        boolean first = true;
        for (int i = start; i < versionIdx; i++) {
            UItem it = list.get(i);
            if (!isAccount(it) && !isOption(it)) {
                continue;
            }
            final int group = groupOf(it.id);
            if (group >= 0 && group != lastGroup) {
                if (!first) {
                    out.add(UItem.asShadow(null));
                }
                out.add(UItem.asHeader(groupTitle(group)));
                lastGroup = group;
            }
            // Apply after hiding, moving and ordering rows, so the visual style
            // follows the actual section, including custom group assignment.
            if (isOption(it)) it.intValue = expressiveSectionStyle(lastGroup);
            out.add(it);
            first = false;
        }
        out.addAll(list.subList(versionIdx, list.size()));
        return out;
    }

    // ------------------------------------------------------------------ чистка разделителей-теней
    private static List<UItem> cleanShadows(List<UItem> list) {
        List<UItem> out = new ArrayList<>();
        for (UItem it : list) {
            if (isPureShadow(it) && !out.isEmpty() && isPureShadow(out.get(out.size() - 1))) {
                continue;
            }
            if (isVersionShadow(it) && !out.isEmpty() && isPureShadow(out.get(out.size() - 1))) {
                out.remove(out.size() - 1);
            }
            out.add(it);
        }
        return out;
    }

    // ------------------------------------------------------------------ названия скрытых пунктов
    public static List<String> hiddenTitles() {
        List<String> titles = new ArrayList<>();
        addIf(titles, MslConfig.DEBLOAT_PREMIUM, R.string.TelegramPremium);
        addIf(titles, MslConfig.DEBLOAT_STARS, R.string.TelegramStars);
        addIf(titles, MslConfig.DEBLOAT_TON, R.string.GramEarnings);
        addIf(titles, MslConfig.DEBLOAT_WALLET, R.string.WalletAttachMoney);
        addIf(titles, MslConfig.DEBLOAT_BUSINESS, R.string.TelegramBusiness);
        addIf(titles, MslConfig.DEBLOAT_GIFT, R.string.SendAGift);
        if (MslConfig.debloat(MslConfig.DEBLOAT_HELP)) {
            for (int res : new int[]{R.string.AskAQuestion, R.string.TelegramFAQ, R.string.TelegramFeatures, R.string.PrivacyPolicy}) {
                titles.add(LocaleController.getString(res));
            }
        }
        return titles;
    }

    private static void addIf(List<String> titles, String key, int res) {
        if (MslConfig.debloat(key)) {
            titles.add(LocaleController.getString(res));
        }
    }

    // ------------------------------------------------------------------ разделители между пунктами
    public static RecyclerView.ItemDecoration dividers() {
        return new RecyclerView.ItemDecoration() {
            private final Paint paint = new Paint();

            @Override
            public void onDrawOver(Canvas canvas, RecyclerView parent, RecyclerView.State state) {
                // Material rows already own their individual surfaces and gaps.
                // Keep the user's legacy divider preference for compact lists only.
                if (parent instanceof RecyclerListView list && list.hasMaterialSettings()) {
                    return;
                }
                if (!MslConfig.enabled() || !MslConfig.dividers()) {
                    return;
                }
                final int n = parent.getChildCount();
                if (n < 2) {
                    return;
                }
                final float d = AndroidUtilities.density;
                paint.setColor(Theme.getColor(Theme.key_divider));
                paint.setStrokeWidth(Math.max(1f, d * 0.75f));
                for (int i = 0; i < n - 1; i++) {
                    View a = parent.getChildAt(i);
                    View b = parent.getChildAt(i + 1);
                    final boolean aOk = a instanceof SettingsActivity.SettingCell || a instanceof SettingsActivity.AccountCell;
                    final boolean bOk = b instanceof SettingsActivity.SettingCell || b instanceof SettingsActivity.AccountCell;
                    if (!aOk || !bOk) {
                        continue;
                    }
                    float bottom = a.getBottom() + a.getTranslationY();
                    float gap = (b.getTop() + b.getTranslationY()) - bottom;
                    if (gap > 4 * d) {
                        continue;
                    }
                    float left = a.getLeft() + 24 * d;
                    float right = a.getRight() - 24 * d;
                    if (MslConfig.dividersFromText()) {
                        // у строки аккаунта нет getTextStart: берём отступ текста соседнего пункта
                        final View textRow = a instanceof SettingsActivity.SettingCell ? a : b;
                        if (!(textRow instanceof SettingsActivity.SettingCell)) {
                            canvas.drawLine(left, bottom, right, bottom, paint);
                            continue;
                        }
                        final SettingsActivity.SettingCell cell = (SettingsActivity.SettingCell) textRow;
                        if (LocaleController.isRTL) {
                            right = a.getLeft() + cell.getTextEnd();
                        } else {
                            left = a.getLeft() + cell.getTextStart();
                        }
                    }
                    canvas.drawLine(left, bottom, right, bottom, paint);
                }
            }
        };
    }
}
