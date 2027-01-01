package app.exteraless.appearance;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import tw.nekomimi.nekogram.NekoConfig;

/**
 * Настройки нативной панели и обмен конфигурациями Floating Dock (схема 1).
 * Значения хранятся в NekoConfig.getPreferences() с префиксом OEFD_.
 */
public final class FloatingDockConfig {

    private FloatingDockConfig() {
    }

    private static final String PREFIX = "OEFD_";
    private static final int FILE_LIMIT = 16000;
    // Only synchronous thumbnail rendering sees this snapshot. No preference writes,
    // live dock listeners or history entries are involved in a preview.
    private static final ThreadLocal<Map<String, Object>> preview = new ThreadLocal<>();

    static void renderPreview(Map<String, Object> settings, Runnable render) {
        Map<String, Object> previous = preview.get();
        preview.set(settings);
        try {
            render.run();
        } finally {
            if (previous == null) preview.remove(); else preview.set(previous);
        }
    }

    // ---------------------------------------------------------------- кнопки
    public static final class Button {
        public final String key;
        public final String icon;
        public final String ru;
        public final String en;
        public final boolean enabledByDefault;

        Button(String key, String icon, String ru, String en, boolean enabledByDefault) {
            this.key = key;
            this.icon = icon;
            this.ru = ru;
            this.en = en;
            this.enabledByDefault = enabledByDefault;
        }
    }

    public static final LinkedHashMap<String, Button> BUTTONS = new LinkedHashMap<>();

    static {
        put("chats", FloatingDockIcons.ICON_CHATS, "Чаты", "Chats", true);
        put("compose", FloatingDockIcons.ICON_COMPOSE, "Новое сообщение", "New message", true);
        put("story", FloatingDockIcons.ICON_STORY, "Добавить историю", "Add a story", true);
        put("contacts", FloatingDockIcons.ICON_CONTACTS, "Контакты", "Contacts", true);
        put("calls", FloatingDockIcons.ICON_CALLS, "Звонки", "Calls", false);
        put("saved", FloatingDockIcons.ICON_SAVED, "Избранное", "Saved", false);
        put("archive", FloatingDockIcons.ICON_ARCHIVE, "Архив", "Archive", false);
        put("search", FloatingDockIcons.ICON_SEARCH, "Поиск", "Search", false);
        put("settings", FloatingDockIcons.ICON_SETTINGS, "Настройки", "Settings", true);
        put("profile", FloatingDockIcons.ICON_PROFILE, "Профиль", "Profile", true);
        put("plugins", FloatingDockIcons.ICON_PLUGINS, "Плагины", "Plugins", false);
        // Добавлено относительно плагина: в форке есть вкладка «Лента» (INDEX_FEED).
        put("feed", FloatingDockIcons.ICON_FEED, "Лента", "Feed", false);
    }

    private static void put(String key, String icon, String ru, String en, boolean def) {
        BUTTONS.put(key, new Button(key, icon, ru, en, def));
    }

    /** Кнопки, которые никогда не разворачиваются с подписью (просто иконка-действие). */
    public static final List<String> NO_LABEL_KEYS = Collections.unmodifiableList(
            Arrays.asList("saved", "compose", "story", "search", "plugins", "archive"));

    public static final List<String> DEFAULT_ORDER = Collections.unmodifiableList(Arrays.asList(
            "chats", "compose", "story", "contacts", "calls", "saved", "archive", "search",
            "settings", "profile", "plugins", "feed"));

    public static final List<String> DEFAULT_KEYS = Collections.unmodifiableList(
            Arrays.asList("chats", "contacts", "settings", "profile"));

    public static final class Preset {
        public final String ru;
        public final String en;
        public final List<String> keys;

        Preset(String ru, String en, String... keys) {
            this.ru = ru;
            this.en = en;
            this.keys = Collections.unmodifiableList(Arrays.asList(keys));
        }
    }

    public static final Preset[] PRESETS = {
            new Preset("Всё под рукой", "Within reach", "chats", "compose", "story", "settings", "profile"),
            new Preset("Классика", "Classic", "chats", "contacts", "settings", "profile"),
            new Preset("Минимум", "Minimal", "chats", "settings", "profile"),
            new Preset("Избранное", "Saved", "chats", "saved", "settings", "profile"),
            new Preset("Общение", "Social", "chats", "contacts", "calls", "settings", "profile"),
            new Preset("Быстрый доступ", "Quick", "chats", "search", "saved", "archive", "profile"),
            new Preset("Максимум", "Full", "chats", "compose", "story", "contacts", "calls", "saved",
                    "archive", "search", "settings", "profile"),
    };

    // ---------------------------------------------------------------- значения по умолчанию
    public static final int DEF_W = 334, DEF_H = 66, DEF_BOTTOM = 10, DEF_ELEV = 6;

    private static final LinkedHashMap<String, Object> DEFAULTS = new LinkedHashMap<>();
    private static final HashMap<String, int[]> LIMITS = new HashMap<>();
    public static final List<String> COLOR_KEYS;

    private static void number(String key, int value, int min, int max) {
        DEFAULTS.put(key, value);
        LIMITS.put(key, new int[]{min, max});
    }

    static {
        DEFAULTS.put("width_dp", DEF_W);
        DEFAULTS.put("height_dp", DEF_H);
        DEFAULTS.put("bottom_offset", DEF_BOTTOM);
        DEFAULTS.put("elevation", DEF_ELEV);
        DEFAULTS.put("bar_color", "");
        DEFAULTS.put("accent_color", "");
        DEFAULTS.put("tint", 0);
        DEFAULTS.put("show_labels", true);
        DEFAULTS.put("order", "chats,contacts,settings,profile,compose,story");
        DEFAULTS.put("icon_size", 24);
        DEFAULTS.put("label_size", 12);
        DEFAULTS.put("bar_radius", 0);
        DEFAULTS.put("indicator_radius", 0);
        DEFAULTS.put("bar_opacity", 100);
        DEFAULTS.put("border_width", 0);
        DEFAULTS.put("border_color", "");
        DEFAULTS.put("indicator_color", "");
        DEFAULTS.put("inactive_color", "");
        DEFAULTS.put("auto_contrast", true);
        DEFAULTS.put("icon_source", 0);
        DEFAULTS.put("show_badges", true);
        DEFAULTS.put("animations", true);
        DEFAULTS.put("animation_ms", 320);
        DEFAULTS.put("animation_curve", 0);
        DEFAULTS.put("haptic", false);
        DEFAULTS.put("long_press", 0);
        DEFAULTS.put("style_preset", 0);
        DEFAULTS.put("search_placement", 1);
        DEFAULTS.put("search_size", 52);
        DEFAULTS.put("search_gap", 10);
        DEFAULTS.put("search_shape", 0);
        DEFAULTS.put("search_radius", 16);
        DEFAULTS.put("search_color_mode", 0);
        DEFAULTS.put("search_background", "");
        DEFAULTS.put("search_icon_color", "");
        DEFAULTS.put("search_chats_only", false);
        ArrayList<String> colors = new ArrayList<>(Arrays.asList("bar_color", "accent_color", "indicator_color",
                "inactive_color", "border_color", "search_background", "search_icon_color", "bar_color_end",
                "badge_color", "badge_text_color", "search_border_color"));
        number("bar_gradient", 0, 0, 3);
        number("indicator_style", 0, 0, 5);
        number("indicator_inset", 8, 0, 18);
        number("indicator_weight", 3, 1, 6);
        number("indicator_opacity", 100, 20, 100);
        number("indicator_length", 22, 12, 64);
        number("icon_scale", 100, 100, 125);
        number("icon_lift", 0, 0, 5);
        number("label_weight", 1, 0, 2);
        number("label_font", 0, 0, 2);
        number("label_tracking", 0, 0, 12);
        number("label_gap", 6, 0, 16);
        number("label_max_width", 0, 0, 180);
        number("bar_padding", 6, 0, 24);
        number("button_gap", 0, 0, 16);
        number("badge_style", 0, 0, 1);
        number("search_icon_dp", 0, 0, 32);
        number("search_opacity", 0, 0, 100);
        number("search_elevation", -1, -1, 32);
        number("search_border_width", -1, -1, 4);
        number("search_motion", 0, 0, 2);
        number("menu_width", 320, 220, 400);
        number("menu_radius", 26, 0, 40);
        number("menu_row_height", 56, 48, 80);
        number("menu_icon_style", 0, 0, 2);
        number("menu_dim", 22, 0, 60);
        DEFAULTS.put("menu_blur", true);
        number("menu_reveal", 0, 0, 2);
        for (String part : Arrays.asList("selection", "search", "menu", "merge")) {
            number(part + "_ms", 0, 0, 1000);
            DEFAULTS.put("animate_" + part, true);
        }
        for (Button b : BUTTONS.values()) {
            DEFAULTS.put("btn_" + b.key, b.enabledByDefault);
            DEFAULTS.put("label_" + b.key, "");
            colors.add("button_color_" + b.key);
            number("icon_normal_" + b.key, 0, 0, 3);
            number("icon_active_" + b.key, 0, 0, 3);
        }
        COLOR_KEYS = Collections.unmodifiableList(colors);
        for (String key : colors) DEFAULTS.put(key, "");

        LIMITS.put("width_dp", new int[]{0, 2000});
        LIMITS.put("height_dp", new int[]{0, 160});
        LIMITS.put("bottom_offset", new int[]{0, 120});
        LIMITS.put("elevation", new int[]{0, 32});
        LIMITS.put("icon_size", new int[]{18, 32});
        LIMITS.put("label_size", new int[]{10, 16});
        LIMITS.put("bar_radius", new int[]{0, 48});
        LIMITS.put("indicator_radius", new int[]{0, 40});
        LIMITS.put("bar_opacity", new int[]{50, 100});
        LIMITS.put("border_width", new int[]{0, 3});
        LIMITS.put("tint", new int[]{0, 60});
        LIMITS.put("animation_ms", new int[]{0, 800});
        LIMITS.put("icon_source", new int[]{0, 3});
        LIMITS.put("animation_curve", new int[]{0, 4});
        LIMITS.put("long_press", new int[]{0, 3});
        LIMITS.put("style_preset", new int[]{0, FloatingDockCatalog.PRESETS.length});
        LIMITS.put("search_placement", new int[]{0, 2});
        LIMITS.put("search_size", new int[]{44, 64});
        LIMITS.put("search_gap", new int[]{4, 24});
        LIMITS.put("search_shape", new int[]{0, FloatingDockIcons.SEARCH_SHAPES.length - 1});
        LIMITS.put("search_radius", new int[]{0, 40});
        LIMITS.put("search_color_mode", new int[]{0, 2});
    }

    /** Ноль соответствует своему стилю, готовые варианты нумеруются с единицы. */
    public static final class AppearancePreset {
        public final String ru;
        public final String en;
        public final Map<String, Object> values;

        AppearancePreset(String ru, String en, Object... kv) {
            this.ru = ru;
            this.en = en;
            LinkedHashMap<String, Object> m = new LinkedHashMap<>();
            for (int i = 0; i < kv.length; i += 2) {
                m.put((String) kv[i], kv[i + 1]);
            }
            this.values = m;
        }
    }

    public static final AppearancePreset[] APPEARANCE_PRESETS = FloatingDockCatalog.PRESETS;

    // ---------------------------------------------------------------- язык
    public static boolean isRu() {
        try {
            return "ru".equals(LocaleController.getInstance().currentLocale.getLanguage());
        } catch (Throwable ignore) {
            return "ru".equals(Locale.getDefault().getLanguage());
        }
    }

    public static String tr(String ru, String en) {
        return isRu() ? ru : en;
    }

    // ---------------------------------------------------------------- хранилище
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    public static void addChangeListener(Runnable r) {
        if (r != null && !LISTENERS.contains(r)) {
            LISTENERS.add(r);
        }
    }

    public static void removeChangeListener(Runnable r) {
        LISTENERS.remove(r);
    }

    private static void notifyChanged() {
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (Throwable ignore) {
            }
        }
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext == null ? null : NekoConfig.getPreferences();
    }

    public static Object defaultValue(String key) {
        return DEFAULTS.get(key);
    }

    public static boolean has(String key) {
        return DEFAULTS.containsKey(key);
    }

    public static boolean bool(String key) {
        if (preview.get() != null && preview.get().get(key) instanceof Boolean value) return value;
        boolean def = (Boolean) DEFAULTS.get(key);
        SharedPreferences p = prefs();
        if (p == null) {
            return def;
        }
        try {
            return p.getBoolean(PREFIX + key, def);
        } catch (ClassCastException e) {
            return def;
        }
    }

    public static String str(String key) {
        if (preview.get() != null && preview.get().get(key) instanceof String value) return value;
        String def = (String) DEFAULTS.get(key);
        SharedPreferences p = prefs();
        if (p == null) {
            return def;
        }
        try {
            String v = p.getString(PREFIX + key, def);
            return v == null ? def : v;
        } catch (ClassCastException e) {
            return def;
        }
    }

    /** Число, всегда зажатое в допустимые пределы (как number() в плагине). */
    public static int num(String key) {
        if (preview.get() != null && preview.get().get(key) instanceof Integer value) return value;
        int[] lim = LIMITS.get(key);
        int def = (Integer) DEFAULTS.get(key);
        SharedPreferences p = prefs();
        int v = def;
        if (p != null) {
            try {
                v = p.getInt(PREFIX + key, def);
            } catch (ClassCastException e) {
                try {
                    v = (int) Float.parseFloat(p.getString(PREFIX + key, String.valueOf(def)).trim().replace(',', '.'));
                } catch (Throwable ignore) {
                    v = def;
                }
            }
        }
        return lim == null ? v : Math.max(lim[0], Math.min(lim[1], v));
    }

    public static int[] limits(String key) {
        return LIMITS.get(key);
    }

    public static void set(String key, Object value) {
        if (has(key)) apply(Collections.singletonMap(key, value));
    }

    private static Object read(String key) {
        Object def = DEFAULTS.get(key);
        if (def instanceof Boolean) return bool(key);
        if (def instanceof Integer) return num(key);
        return str(key);
    }

    private static void write(SharedPreferences.Editor edit, String key, Object value) {
        if (value instanceof Boolean) edit.putBoolean(PREFIX + key, (Boolean) value);
        else if (value instanceof Integer) edit.putInt(PREFIX + key, (Integer) value);
        else edit.putString(PREFIX + key, (String) value);
    }

    private static String limitLabel(String s) {
        String t = s.trim().replaceAll("\\s+", " ");
        return NativeDockStudioState.truncate(t, 32);
    }

    public static int toInt(Object value, int def) {
        try {
            String text = String.valueOf(value).trim().replace(',', '.');
            if (text.isEmpty()) {
                return def;
            }
            return (int) Double.parseDouble(text);
        } catch (Throwable e) {
            return def;
        }
    }

    public static boolean toBool(Object value, boolean def) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value == null) {
            return def;
        }
        String t = String.valueOf(value).trim().toLowerCase(Locale.ROOT);
        switch (t) {
            case "1": case "true": case "yes": case "on": case "да": case "вкл":
                return true;
            case "0": case "false": case "no": case "off": case "нет": case "выкл":
                return false;
            default:
                return def;
        }
    }

    /** Подпись кнопки: своя, иначе стандартная на языке интерфейса. */
    public static String label(String key) {
        String custom = limitLabel(str("label_" + key));
        if (!custom.isEmpty()) {
            return custom;
        }
        Button b = BUTTONS.get(key);
        return b == null ? key : (isRu() ? b.ru : b.en);
    }

    // ---------------------------------------------------------------- порядок кнопок
    public static List<String> normalizeKeys(List<String> keys) {
        ArrayList<String> result = new ArrayList<>();
        if (keys != null) {
            for (String k : keys) {
                if (BUTTONS.containsKey(k) && !result.contains(k)) {
                    result.add(k);
                }
            }
        }
        if (result.isEmpty()) {
            return new ArrayList<>(DEFAULT_KEYS);
        }
        for (String k : DEFAULT_KEYS) {
            if (result.size() >= 2) {
                break;
            }
            if (!result.contains(k)) {
                result.add(k);
            }
        }
        return result;
    }

    public static List<String> splitKeys(String raw) {
        ArrayList<String> out = new ArrayList<>();
        for (String t : raw.toLowerCase(Locale.ROOT).split("[,\\s]+")) {
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    private static List<String> orderedKeys(String raw) {
        List<String> order = new ArrayList<>();
        for (String key : splitKeys(raw)) {
            if (BUTTONS.containsKey(key) && !order.contains(key)) order.add(key);
        }
        for (String key : DEFAULT_ORDER) if (!order.contains(key)) order.add(key);
        return order;
    }

    private static List<String> withSearchPlacement(List<String> keys, int placement) {
        if (placement != 0) keys.remove("search");
        else if (!keys.contains("search")) keys.add("search");
        return normalizeKeys(keys);
    }

    public static List<String> enabledKeys() {
        List<String> keys = orderedKeys(str("order"));
        keys.removeIf(key -> !bool("btn_" + key));
        return withSearchPlacement(keys, num("search_placement"));
    }

    /** Keep partial button flags, order and search placement consistent before previewing or saving. */
    static void reconcileButtonGroup(Map<String, Object> changes, String baseOrder,
                                     Predicate<String> baseEnabled, int basePlacement) {
        List<String> keys;
        if (changes.containsKey("order")) {
            keys = splitKeys((String) changes.get("order"));
        } else {
            keys = orderedKeys(baseOrder);
            keys.removeIf(key -> {
                Object flag = changes.get("btn_" + key);
                return !(flag instanceof Boolean ? (Boolean) flag : baseEnabled.test(key));
            });
        }
        int placement = (Integer) changes.getOrDefault("search_placement", basePlacement);
        keys = withSearchPlacement(keys, placement);
        changes.put("order", join(keys));
        for (String key : DEFAULT_ORDER) changes.put("btn_" + key, keys.contains(key));
    }

    /** Сохраняет выбранные кнопки и их порядок. */
    public static List<String> saveButtons(List<String> keys) {
        List<String> norm = normalizeKeys(keys);
        Map<String, Object> changes = new LinkedHashMap<>();
        int placement = num("search_placement");
        changes.put("search_placement", norm.contains("search") ? 0 : placement == 0 ? 1 : placement);
        changes.put("order", join(norm));
        apply(changes);
        return norm;
    }

    public static String join(List<String> keys) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(keys.get(i));
        }
        return sb.toString();
    }

    private static int forceToken;

    /** Принудительно пересобрать панель («Пересоздать панель»). */
    public static void requestRebuild() {
        forceToken++;
        notifyChanged();
    }

    /** Подпись всех настроек: меняется — панель надо пересобрать. */
    public static String signature() {
        StringBuilder sb = new StringBuilder().append(forceToken).append('#');
        for (Map.Entry<String, Object> e : DEFAULTS.entrySet()) {
            String k = e.getKey();
            Object def = e.getValue();
            sb.append(def instanceof Boolean ? String.valueOf(bool(k))
                    : def instanceof Integer ? String.valueOf(num(k)) : str(k).trim()).append('|');
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- цвета
    private static final Pattern HEX = Pattern.compile("[0-9a-f]{6}|[0-9a-f]{8}");

    /** HEX (#RGB / #RRGGBB / #AARRGGBB, альфа отбрасывается) -> 0xFFRRGGBB или null. */
    public static Integer parseHex(String s) {
        String t = s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
        if (t.startsWith("0x")) {
            t = t.substring(2);
        }
        if (t.startsWith("#")) {
            t = t.substring(1);
        }
        if (t.length() == 3) {
            StringBuilder sb = new StringBuilder();
            for (char c : t.toCharArray()) {
                sb.append(c).append(c);
            }
            t = sb.toString();
        }
        if (!HEX.matcher(t).matches()) {
            return null;
        }
        if (t.length() == 8) {
            t = t.substring(2);
        }
        try {
            return 0xFF000000 | Integer.parseInt(t, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- импорт / экспорт
    public static String exportJson() {
        return exportJson(snapshot(false));
    }

    public static String exportJson(Map<String, Object> settings) {
        return exportJson(settings, null);
    }

    public static String exportJson(Map<String, Object> settings, String name) {
        try {
            JSONObject root = new JSONObject();
            root.put("plugin", "floatingdock");
            root.put("schema", 1);
            if (name != null && !name.isEmpty()) root.put("name", NativeDockStudioState.name(name));
            root.put("settings", new JSONObject(settings));
            return root.toString(2);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public static File shareFile(File cache, Map<String, Object> values, String name) throws IOException {
        byte[] bytes = exportJson(clean(values), name).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > FILE_LIMIT) throw new IOException("Configuration too large");
        File dir = new File(cache, "floating-dock");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Could not create export directory");
        File[] files = dir.listFiles();
        long cutoff = System.currentTimeMillis() - 86400000L;
        if (files != null) for (File old : files) {
            if (old.getName().endsWith(".fdock") && old.lastModified() < cutoff) old.delete();
        }
        File file = File.createTempFile("FloatingDock-", ".fdock", dir);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        } catch (IOException error) {
            file.delete();
            throw error;
        }
        return file;
    }

    public static final class Document {
        public final String name;
        public final Map<String, Object> values;

        private Document(String name, Map<String, Object> values) {
            this.name = name;
            this.values = values;
        }
    }

    public static Document readDocument(InputStream stream) throws IOException {
        if (stream == null) throw new IOException("File unavailable");
        byte[] data = new byte[FILE_LIMIT + 1];
        int size = 0;
        while (size < data.length) {
            int count = stream.read(data, size, data.length - size);
            if (count < 0) break;
            if (count == 0) throw new IOException("Incomplete file");
            size += count;
        }
        if (size > FILE_LIMIT) throw new IOException("Configuration too large");
        return parseDocument(StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data, 0, size)).toString());
    }

    public static Map<String, Object> parseJson(String text) {
        return parseDocument(text).values;
    }

    public static Document parseDocument(String text) {
        if (text == null || text.length() > FILE_LIMIT || text.getBytes(StandardCharsets.UTF_8).length > FILE_LIMIT) {
            throw new IllegalArgumentException("configuration is too large");
        }
        text = text.trim();
        if (text.startsWith("\ufeff")) text = text.substring(1).trim();
        if (text.startsWith("```") && text.endsWith("```")) {
            int start = text.indexOf('\n');
            if (start < 0 || start >= text.length() - 3) throw new IllegalArgumentException("empty code block");
            text = text.substring(start + 1, text.length() - 3).trim();
        }
        try {
            org.json.JSONTokener input = new org.json.JSONTokener(text);
            JSONObject root = new JSONObject(input);
            if (input.nextClean() != 0) throw new IllegalArgumentException("unexpected trailing text");
            String plugin = root.optString("plugin");
            if (!("floatingdock".equals(plugin) || "floating_dock".equals(plugin)) || !Integer.valueOf(1).equals(root.opt("schema"))) {
                throw new IllegalArgumentException("not a Floating Dock configuration (schema 1)");
            }
            if (root.has("name") && !(root.opt("name") instanceof String)) throw new IllegalArgumentException("invalid name");
            JSONObject settings = root.optJSONObject("settings");
            if (settings == null) {
                throw new IllegalArgumentException("settings must be an object");
            }
            LinkedHashMap<String, Object> raw = new LinkedHashMap<>();
            java.util.Iterator<String> it = settings.keys();
            while (it.hasNext()) {
                String k = it.next();
                raw.put(k, settings.get(k));
            }
            String name = root.optString("name", "");
            return new Document(name.isEmpty() ? "" : NativeDockStudioState.name(name), clean(raw));
        } catch (JSONException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    public static Map<String, Object> clean(Map<String, Object> values) {
        LinkedHashMap<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : values.entrySet()) {
            String key = e.getKey();
            Object value = e.getValue();
            Object def = DEFAULTS.get(key);
            if (def == null) {
                continue;
            }
            if (def instanceof Boolean) {
                String t = String.valueOf(value).trim().toLowerCase(Locale.ROOT);
                if (!Arrays.asList("true", "false", "1", "0", "yes", "no", "on", "off", "да", "нет", "вкл", "выкл").contains(t)) {
                    throw new IllegalArgumentException("invalid switch: " + key);
                }
                result.put(key, toBool(value, (Boolean) def));
            } else if (LIMITS.containsKey(key)) {
                double numeric;
                try {
                    numeric = Double.parseDouble(String.valueOf(value).trim().replace(',', '.'));
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("invalid number: " + key);
                }
                if (Double.isNaN(numeric) || Double.isInfinite(numeric)) {
                    throw new IllegalArgumentException("invalid number: " + key);
                }
                int[] lim = LIMITS.get(key);
                int n = Math.max(lim[0], Math.min(lim[1], (int) numeric));
                result.put(key, key.equals("search_icon_dp") && n != 0 ? Math.max(18, n) : n);
            } else if (COLOR_KEYS.contains(key)) {
                if (!(value instanceof String) || (!((String) value).trim().isEmpty() && parseHex((String) value) == null)) {
                    throw new IllegalArgumentException("invalid HEX: " + key);
                }
                result.put(key, ((String) value).trim());
            } else if (value instanceof String) {
                String s = (String) value;
                result.put(key, key.startsWith("label_") ? limitLabel(s) : (s.length() > 256 ? s.substring(0, 256) : s));
            } else {
                throw new IllegalArgumentException("invalid text: " + key);
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("no supported settings");
        }
        if (result.containsKey("order")) {
            List<String> keys = normalizeKeys(splitKeys((String) result.get("order")));
            ArrayList<String> filtered = new ArrayList<>();
            for (String k : keys) {
                Object flag = result.get("btn_" + k);
                if (flag == null || (Boolean) flag) {
                    filtered.add(k);
                }
            }
            keys = normalizeKeys(filtered);
            result.put("order", join(keys));
            for (String k : DEFAULT_ORDER) {
                result.put("btn_" + k, keys.contains(k));
            }
        }
        return result;
    }

    private static boolean labelKey(String key) {
        return key.startsWith("label_") && DEFAULTS.get(key) instanceof String;
    }

    private static boolean appearanceKey(String key) {
        return !key.startsWith("btn_") && !labelKey(key) && !key.startsWith("search_")
                && !key.startsWith("menu_") && !key.startsWith("animate_") && !key.startsWith("button_color_")
                && !key.startsWith("icon_normal_") && !key.startsWith("icon_active_") && !key.equals("style_preset")
                && !key.equals("order") && !key.equals("long_press") && !key.equals("haptic") && !key.equals("show_badges");
    }

    static boolean styleKey(String key) {
        return appearanceKey(key) || key.startsWith("button_color_") || key.startsWith("icon_normal_") || key.startsWith("icon_active_");
    }

    static Map<String, Object> studioDefaults() {
        return new LinkedHashMap<>(DEFAULTS);
    }

    public static Map<String, Object> snapshot(boolean style) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String key : DEFAULTS.keySet()) if (!style || styleKey(key)) out.put(key, read(key));
        if (!style) {
            List<String> enabled = enabledKeys();
            out.put("order", join(enabled));
            for (String key : DEFAULT_ORDER) out.put("btn_" + key, enabled.contains(key));
        }
        // Old preferences may contain invalid text. Project it to a safe snapshot
        // without changing preferences or discarding other valid customizations.
        try {
            return clean(out);
        } catch (IllegalArgumentException ignored) {
            for (Map.Entry<String, Object> entry : out.entrySet()) {
                String key = entry.getKey();
                try {
                    entry.setValue(clean(Collections.singletonMap(key, entry.getValue())).get(key));
                } catch (IllegalArgumentException invalid) {
                    entry.setValue(defaultValue(key));
                }
            }
            return clean(out);
        }
    }

    public static final int APPEARANCE = 1, BUTTONS_GROUP = 2, SEARCH = 4, MOTION = 8, ALL = 15;

    private static int section(String k) {
        if (k.startsWith("animate_") || k.endsWith("_ms") || k.equals("animations") || k.equals("animation_curve")
                || k.equals("search_motion") || k.equals("menu_reveal") || k.equals("haptic") || k.equals("long_press")) return MOTION;
        if (k.startsWith("search_")) return SEARCH;
        if (k.startsWith("btn_") || k.startsWith("icon_normal_") || k.startsWith("icon_active_") || labelKey(k)
                || k.equals("order") || k.equals("show_labels") || k.equals("show_badges")) return BUTTONS_GROUP;
        return APPEARANCE;
    }

    public static Map<String, Object> selectSections(Map<String, Object> values, int sections) {
        Map<String, Object> filtered = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : values.entrySet()) {
            if ((section(e.getKey()) & sections) != 0) filtered.put(e.getKey(), e.getValue());
        }
        if (sections != ALL) filtered.remove("style_preset");
        return filtered;
    }

    // Legacy native arrays are read only for migration. Studio v1 state is authoritative.
    private static final String UNDO = PREFIX + "undo", REDO = PREFIX + "redo", RECENT = PREFIX + "colors";

    private static JSONArray legacyArray(String key) {
        SharedPreferences p = prefs();
        if (p == null) return new JSONArray();
        try {
            String raw = p.getString(key, "[]");
            if (raw.length() > NativeDockStudioState.MAX_STATE) throw new IllegalArgumentException("legacy state too large");
            org.json.JSONTokener input = new org.json.JSONTokener(raw);
            JSONArray array = new JSONArray(input);
            if (input.nextClean() != 0) throw new IllegalArgumentException("invalid legacy state");
            return array;
        } catch (JSONException | ClassCastException error) {
            throw new IllegalArgumentException("invalid legacy state", error);
        }
    }

    public static int historySize(boolean redo) {
        NativeDockStudioState.History history = NativeDockStudioState.history();
        return (redo ? history.redo : history.undo).size();
    }

    public static void step(boolean redo) {
        if (redo) NativeDockStudioState.redo(); else NativeDockStudioState.undo();
    }

    public static Map<String, Object> merged(Map<String, Object> values) {
        Map<String, Object> all = snapshot(false);
        if (!values.isEmpty()) all.putAll(changesFor(values));
        return all;
    }

    private static Map<String, Object> changesFor(Map<String, Object> values) {
        Map<String, Object> changes = clean(values);
        if (changes.containsKey("order") || changes.containsKey("search_placement")
                || changes.keySet().stream().anyMatch(key -> key.startsWith("btn_"))) {
            List<String> enabled = enabledKeys();
            reconcileButtonGroup(changes, str("order"), enabled::contains, num("search_placement"));
        }
        if (!changes.containsKey("style_preset")) {
            boolean custom = false;
            for (String key : changes.keySet()) {
                if (appearanceKey(key) && !read(key).equals(changes.get(key))) { custom = true; break; }
            }
            if (custom) changes.put("style_preset", 0);
        }
        return changes;
    }

    public static void apply(Map<String, Object> values) {
        applyWithHistory(values);
    }

    static boolean applyWithHistory(Map<String, Object> values) {
        synchronized (NativeDockStudioState.LOCK) {
            return commit(changesFor(values), null);
        }
    }

    static boolean commitHistory(Map<String, Object> values, NativeDockStudioState.History history) {
        synchronized (NativeDockStudioState.LOCK) {
            return commit(changesFor(values), history);
        }
    }

    private static boolean commit(Map<String, Object> values, NativeDockStudioState.History history) {
        SharedPreferences p = prefs();
        if (p == null) return false;
        SharedPreferences.Editor edit = p.edit();
        boolean changed = false;
        for (Map.Entry<String, Object> e : values.entrySet()) {
            String key = e.getKey();
            if (read(key).equals(e.getValue())) continue;
            write(edit, key, e.getValue());
            changed = true;
        }
        if (!changed) return false;
        if (history == null) history = NativeDockStudioState.afterApply();
        // Stage the live settings and both compatible Studio history representations
        // in one SharedPreferences transaction before notifying the dock.
        for (Map.Entry<String, String> entry : NativeDockStudioState.historyState(history).entrySet()) {
            edit.putString(STUDIO_PREFIX + entry.getKey(), entry.getValue());
        }
        edit.apply();
        notifyChanged();
        return true;
    }

    public static List<String> recentColors() { return NativeDockStudioState.recentColors(); }

    public static void saveColor(String key, String hex) {
        if (!COLOR_KEYS.contains(key) || prefs() == null) return;
        if (hex.isEmpty()) { set(key, ""); return; }
        Integer color = parseHex(hex);
        if (color == null) throw new IllegalArgumentException("invalid HEX");
        String canonical = String.format(Locale.ROOT, "#%06X", color & 0xffffff);
        set(key, canonical);
        NativeDockStudioState.rememberColor(canonical);
    }

    /** Settings UI adapter keyed by a stable entry id rather than a mutable display name. */
    public static final class Library {
        private final boolean style;
        private final Map<String, String> ids = new LinkedHashMap<>();

        public Library(boolean style) {
            this.style = style;
            refresh();
        }

        private List<NativeDockStudioState.Entry> entries() {
            return style ? NativeDockStudioState.styles() : NativeDockStudioState.profiles();
        }

        private void refresh() {
            ids.clear();
            java.util.Set<String> used = new java.util.HashSet<>();
            for (NativeDockStudioState.Entry entry : entries()) {
                String display = NativeDockStudioState.uniqueName(entry.name, used);
                ids.put(display, entry.id);
                used.add(NativeDockStudioState.fold(display));
            }
        }

        public List<String> names() { return new ArrayList<>(ids.keySet()); }

        public Map<String, Object> get(String name) {
            String id = ids.get(name);
            if (id == null) return null;
            for (NativeDockStudioState.Entry entry : entries()) if (id.equals(entry.id)) return entry.settings;
            return null;
        }

        public boolean full() {
            return entries().size() >= (style ? NativeDockStudioState.STYLE_LIMIT : NativeDockStudioState.PROFILE_LIMIT);
        }

        public String add(String name, String copyOf) {
            synchronized (NativeDockStudioState.LOCK) {
                if (full()) return null;
                Map<String, Object> data = copyOf == null ? NativeDockStudioState.current() : get(copyOf);
                if (data == null) return null;
                return store(name, data);
            }
        }

        public String importDocument(String name, Map<String, Object> values) {
            if (style) throw new IllegalArgumentException("configuration library required");
            synchronized (NativeDockStudioState.LOCK) {
                if (full()) return null;
                return store(name, merged(values));
            }
        }

        private String store(String title, Map<String, Object> settings) {
            String name = title == null || title.trim().isEmpty() ? style ? tr("Мой стиль", "My style") : tr("Моя панель", "My dock") : title;
            NativeDockStudioState.Entry saved = NativeDockStudioState.save(style, name, settings);
            refresh();
            for (Map.Entry<String, String> item : ids.entrySet()) if (saved.id.equals(item.getValue())) return item.getKey();
            return saved.name;
        }

        public boolean apply(String name) {
            synchronized (NativeDockStudioState.LOCK) {
                String id = ids.get(name);
                if (get(name) == null) return false;
                return style ? NativeDockStudioState.applyStyle(id) : NativeDockStudioState.applyProfile(id);
            }
        }

        public boolean rename(String oldName, String name) {
            synchronized (NativeDockStudioState.LOCK) {
                if (!NativeDockStudioState.rename(style, ids.get(oldName), name)) return false;
                refresh();
                return true;
            }
        }

        public boolean replace(String name) {
            synchronized (NativeDockStudioState.LOCK) {
                if (!NativeDockStudioState.update(style, ids.get(name), null)) return false;
                refresh();
                return true;
            }
        }

        public boolean delete(String name) {
            synchronized (NativeDockStudioState.LOCK) {
                if (!NativeDockStudioState.delete(style, ids.get(name))) return false;
                refresh();
                return true;
            }
        }
    }

    private static final String STUDIO_PREFIX = PREFIX + "studio:";

    private static boolean isStudioState(String key) {
        return "_dock_profiles_v1".equals(key) || "_dock_styles_v1".equals(key)
                || "_dock_undo_v1".equals(key) || "_dock_history_v1".equals(key)
                || "_dock_recent_colors_v1".equals(key);
    }

    private static String nativeV2Key(String key) {
        return NativeDockStudioState.PROFILES.equals(key) ? PREFIX + "profiles:native_v2"
                : NativeDockStudioState.STYLES.equals(key) ? PREFIX + "styles:native_v2" : null;
    }

    private static String studioStorageKey(SharedPreferences preferences, String key) {
        String base = STUDIO_PREFIX + key;
        String nativeV2 = nativeV2Key(key);
        if (nativeV2 != null && (preferences.getString(base + ":native_v3", null) != null
                || preferences.getString(nativeV2, null) != null)) return base + ":native_v3";
        return base;
    }

    static String readStudioState(String key) {
        synchronized (NativeDockStudioState.LOCK) {
            SharedPreferences p = prefs();
            if (p == null || !isStudioState(key)) return null;
            String storage = studioStorageKey(p, key);
            String stored = p.getString(storage, null);
            if (stored != null) return stored;
            String v2 = nativeV2Key(key);
            if (v2 != null && p.getString(v2, null) != null) {
                // Preserve both old library formats; the native Beta may have
                // added/removed entries after migrating from Python.
                String migratedV2 = studioLibrary(NativeDockStudioState.STYLES.equals(key), v2);
                writeStudioState(key, migratedV2);
                return migratedV2;
            }
            // If Studio already stored a single checkpoint, keep it available for
            // the history reader before falling back to an older native delta stack.
            if (NativeDockStudioState.HISTORY.equals(key)) {
                String checkpoint = p.getString(STUDIO_PREFIX + NativeDockStudioState.CHECKPOINT, null);
                if (checkpoint != null && !checkpoint.isEmpty()) return null;
            }
            String migrated = switch (key) {
                case NativeDockStudioState.PROFILES -> studioLibrary(false);
                case NativeDockStudioState.STYLES -> studioLibrary(true);
                case NativeDockStudioState.COLORS -> new JSONArray(NativeDockStudioState.normalizeColors(legacyArray(RECENT))).toString();
                case NativeDockStudioState.HISTORY -> new JSONObject(Map.of("schema", 1, "undo", studioHistory(UNDO), "redo", studioHistory(REDO))).toString();
                default -> "";
            };
            writeStudioState(key, migrated);
            return migrated;
        }
    }

    static void writeStudioState(String key, String value) {
        synchronized (NativeDockStudioState.LOCK) {
            SharedPreferences p = prefs();
            if (p == null || !isStudioState(key) || value.length() > NativeDockStudioState.MAX_STATE) {
                throw new IllegalArgumentException("Studio state unavailable or too large");
            }
            p.edit().putString(studioStorageKey(p, key), value).apply();
        }
    }

    private static String studioLibrary(boolean styles) {
        return studioLibrary(styles, PREFIX + (styles ? "styles" : "profiles"));
    }

    private static String studioLibrary(boolean styles, String sourceKey) {
        JSONArray old = legacyArray(sourceKey);
        int limit = styles ? NativeDockStudioState.STYLE_LIMIT : NativeDockStudioState.PROFILE_LIMIT;
        if (old.length() > limit) throw new IllegalArgumentException("invalid legacy library size");
        JSONArray data = new JSONArray();
        java.util.Set<String> used = new java.util.HashSet<>();
        try {
            for (int i = 0; i < old.length(); i++) {
                JSONObject row = old.getJSONObject(i);
                String name = NativeDockStudioState.uniqueName(row.getString("name"), used);
                used.add(NativeDockStudioState.fold(name));
                Map<String, Object> settings = parseJson(row.getJSONObject("data").toString());
                if (styles) settings.keySet().removeIf(k -> !styleKey(k));
                if (settings.isEmpty()) throw new IllegalArgumentException("invalid legacy library entry");
                data.put(new JSONObject(Map.of("id", String.format(Locale.ROOT, "%016x", i + 1),
                        "name", name, "settings", new JSONObject(settings))));
            }
        } catch (JSONException e) {
            throw new IllegalArgumentException("invalid legacy library", e);
        }
        return data.toString();
    }

    private static JSONArray studioHistory(String key) {
        JSONArray old = legacyArray(key);
        Map<String, Object> values = snapshot(false);
        List<JSONObject> entries = new ArrayList<>();
        for (int i = old.length() - 1; i >= Math.max(0, old.length() - NativeDockStudioState.HISTORY_LIMIT); i--) {
            JSONObject changes = old.optJSONObject(i);
            if (changes == null) continue;
            java.util.Iterator<String> settings = changes.keys();
            while (settings.hasNext()) {
                String setting = settings.next();
                if (has(setting)) values.put(setting, changes.opt(setting));
            }
            entries.add(0, new JSONObject(Map.of("settings", new JSONObject(values))));
        }
        return new JSONArray(entries);
    }

    public static void resetAll() {
        apply(DEFAULTS);
    }

    /** Применяет готовый стиль (1..N): сбрасывает внешний вид, не трогая кнопки, поиск, жесты. */
    public static void applyAppearancePreset(int index) {
        if (index < 1 || index > APPEARANCE_PRESETS.length) {
            return;
        }
        LinkedHashMap<String, Object> settings = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : DEFAULTS.entrySet()) {
            if (appearanceKey(e.getKey())) settings.put(e.getKey(), e.getValue());
        }
        settings.putAll(APPEARANCE_PRESETS[index - 1].values);
        settings.put("style_preset", index);
        apply(settings);
    }

    // ---------------------------------------------------------------- режим
    /** Док включён, если включён режим в «Оформлении» и панель не скрыта. */
    public static boolean isEnabled() {
        return MainTabsUiHelper.isFloatingDock();
    }

    /** Высота капсулы в dp (0 в настройке — как у штатного бара). */
    public static int heightDp(int stockHeightDp) {
        int h = num("height_dp");
        return h < 40 ? stockHeightDp : h;
    }
}
