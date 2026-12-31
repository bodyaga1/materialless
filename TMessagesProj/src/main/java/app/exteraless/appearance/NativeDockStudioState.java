package app.exteraless.appearance;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.text.SimpleDateFormat;
import java.util.Date;

/** Native owner of the persisted Studio v1 state, shared by every dock editor. */
public final class NativeDockStudioState {
    private NativeDockStudioState() { }

    static final Object LOCK = new Object();
    static final String PROFILES = "_dock_profiles_v1", STYLES = "_dock_styles_v1",
            HISTORY = "_dock_history_v1", CHECKPOINT = "_dock_undo_v1", COLORS = "_dock_recent_colors_v1";
    static final int HISTORY_LIMIT = 20, PROFILE_LIMIT = 40, STYLE_LIMIT = 24;
    static final int MAX_STATE = 1_000_000, MAX_STYLES = 300_000;

    // Immutable parsed state is reused until its exact stored representation changes.
    // The Settings library reads each row separately; avoid parsing forty full presets per row.
    private static String cachedProfilesRaw, cachedStylesRaw, cachedHistoryRaw;
    private static List<Entry> cachedProfiles, cachedStyles;
    private static History cachedHistory;

    public static final class Entry {
        public final String id, name, created;
        public final Map<String, Object> settings;

        Entry(String id, String name, String created, Map<String, Object> settings) {
            this.id = id;
            this.name = name;
            this.created = created;
            this.settings = immutable(settings);
        }

        JSONObject json() {
            return new JSONObject(Map.of("id", id, "name", name, "created", created, "settings", new JSONObject(settings)));
        }
    }

    public static final class HistoryEntry {
        public final String label;
        public final Map<String, Object> settings;

        HistoryEntry(String label, Map<String, Object> settings) {
            this.label = label;
            this.settings = immutable(settings);
        }

        JSONObject json() {
            return new JSONObject(Map.of("label", label, "settings", new JSONObject(settings)));
        }
    }

    public static final class History {
        public final List<HistoryEntry> undo, redo;

        History(List<HistoryEntry> undo, List<HistoryEntry> redo) {
            this.undo = List.copyOf(undo);
            this.redo = List.copyOf(redo);
        }
    }

    private static Map<String, Object> immutable(Map<String, Object> values) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    private static String tr(String ru, String en) { return FloatingDockConfig.tr(ru, en); }

    private static Map<String, Object> rawSettings(JSONObject object) throws JSONException {
        if (object == null) throw new IllegalArgumentException("settings must be an object");
        Map<String, Object> raw = new LinkedHashMap<>();
        java.util.Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            raw.put(key, object.get(key));
        }
        return raw;
    }

    private static JSONArray parseArray(String raw, int sizeLimit, int countLimit) throws JSONException {
        if (raw == null) return new JSONArray();
        if (raw.length() > sizeLimit) throw new IllegalArgumentException("Studio library too large");
        JSONTokener input = new JSONTokener(raw);
        JSONArray array = new JSONArray(input);
        if (input.nextClean() != 0 || array.length() > countLimit) {
            throw new IllegalArgumentException("invalid Studio library");
        }
        return array;
    }

    static String truncate(String value, int count) {
        int length = value.codePointCount(0, value.length());
        return length <= count ? value : value.substring(0, value.offsetByCodePoints(0, count));
    }

    static String name(String input) {
        if (input == null) throw new IllegalArgumentException("invalid configuration name");
        StringBuilder text = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < input.length(); ) {
            int c = input.codePointAt(i);
            i += Character.charCount(c);
            int category = Character.getType(c);
            if (category == Character.CONTROL || category == Character.FORMAT || category == Character.SURROGATE
                    || category == Character.PRIVATE_USE || category == Character.UNASSIGNED) continue;
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                space = text.length() != 0;
                continue;
            }
            if (space) text.append(' ');
            space = false;
            text.appendCodePoint(c);
        }
        String result = truncate(text.toString(), 40);
        if (result.isEmpty()) throw new IllegalArgumentException("configuration name is empty");
        return result;
    }

    private static String metadata(JSONObject item, String key, int limit) {
        return truncate(item.optString(key, ""), limit);
    }

    static String fold(String name) {
        return name.toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
    }

    static String uniqueName(String base, Set<String> used) {
        String candidate = name(base);
        String stem = candidate;
        for (int i = 2; used.contains(fold(candidate)); i++) {
            String suffix = " (" + i + ")";
            candidate = truncate(stem, 40 - suffix.length()) + suffix;
        }
        return candidate;
    }

    /** Project saved values through the current native schema; retain the explicit button order. */
    private static Map<String, Object> complete(Map<String, Object> values) {
        Map<String, Object> full = FloatingDockConfig.studioDefaults();
        if (values != null && !values.isEmpty()) full.putAll(FloatingDockConfig.clean(values));
        full = FloatingDockConfig.clean(full);
        List<String> keys = FloatingDockConfig.splitKeys((String) full.get("order"));
        if (((Integer) full.get("search_placement")) != 0) keys.remove("search");
        else if (!keys.contains("search")) keys.add("search");
        keys = FloatingDockConfig.normalizeKeys(keys);
        full.put("order", FloatingDockConfig.join(keys));
        for (String key : FloatingDockConfig.DEFAULT_ORDER) full.put("btn_" + key, keys.contains(key));
        return full;
    }

    public static Map<String, Object> defaults() { return complete(null); }

    public static Map<String, Object> current() {
        synchronized (LOCK) {
            return FloatingDockConfig.snapshot(false);
        }
    }

    private static Map<String, Object> styleSettings(Map<String, Object> values, boolean requireAppearance) {
        if (values == null || values.isEmpty()) throw new IllegalArgumentException("style contains no appearance settings");
        Map<String, Object> clean = FloatingDockConfig.clean(values);
        if (requireAppearance && clean.keySet().stream().noneMatch(FloatingDockConfig::styleKey)) {
            throw new IllegalArgumentException("style contains no appearance settings");
        }
        Map<String, Object> settings = FloatingDockConfig.studioDefaults();
        settings.putAll(clean);
        settings.keySet().removeIf(k -> !FloatingDockConfig.styleKey(k));
        return settings;
    }

    static List<Entry> library(boolean styles) {
        synchronized (LOCK) {
            try {
                String rawLibrary = FloatingDockConfig.readStudioState(styles ? STYLES : PROFILES);
                List<Entry> cached = styles ? cachedStyles : cachedProfiles;
                if (cached != null && rawLibrary != null && rawLibrary.equals(styles ? cachedStylesRaw : cachedProfilesRaw)) return cached;
                JSONArray array = parseArray(rawLibrary, styles ? MAX_STYLES : MAX_STATE, styles ? STYLE_LIMIT : PROFILE_LIMIT);
                List<Entry> entries = new ArrayList<>();
                Set<String> ids = new HashSet<>(), names = new HashSet<>();
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.getJSONObject(i);
                    if (!(item.opt("id") instanceof String) || !(item.opt("name") instanceof String)) {
                        throw new IllegalArgumentException("invalid entry identifier or name");
                    }
                    String id = item.getString("id"), name = name(item.getString("name"));
                    if (!ids.add(id) || id.isEmpty() || (styles && !id.matches("[0-9a-f]{16}"))) {
                        throw new IllegalArgumentException("invalid entry identifier");
                    }
                    if (styles && !names.add(fold(name))) throw new IllegalArgumentException("duplicate style names");
                    Map<String, Object> raw = rawSettings(item.optJSONObject("settings"));
                    Map<String, Object> settings = styles ? styleSettings(raw, true) : complete(FloatingDockConfig.clean(raw));
                    entries.add(new Entry(id, name, metadata(item, "created", 32), settings));
                }
                List<Entry> immutableEntries = List.copyOf(entries);
                if (styles) { cachedStylesRaw = rawLibrary; cachedStyles = immutableEntries; }
                else { cachedProfilesRaw = rawLibrary; cachedProfiles = immutableEntries; }
                return immutableEntries;
            } catch (JSONException | ClassCastException e) {
                throw new IllegalArgumentException(tr("Библиотека повреждена. Она не изменена.", "The library is damaged. It was not changed."), e);
            }
        }
    }

    public static List<Entry> profiles() { return library(false); }
    public static List<Entry> styles() { return library(true); }

    private static void writeLibrary(boolean styles, List<Entry> entries) {
        JSONArray array = new JSONArray();
        for (Entry entry : entries) array.put(entry.json());
        String value = array.toString();
        if (value.length() > (styles ? MAX_STYLES : MAX_STATE)) throw new IllegalArgumentException("Studio library too large");
        FloatingDockConfig.writeStudioState(styles ? STYLES : PROFILES, value);
    }

    private static int find(List<Entry> entries, String id) {
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).id.equals(id)) return i;
        return -1;
    }

    static Entry entry(boolean styles, String id) {
        List<Entry> entries = library(styles);
        int index = find(entries, id);
        if (index < 0) throw new IllegalArgumentException(tr("Запись уже удалена", "This entry has been deleted"));
        return entries.get(index);
    }

    public static Entry profile(String id) { return entry(false, id); }
    public static Entry style(String id) { return entry(true, id); }

    static Entry save(boolean styles, String title, Map<String, Object> values) {
        synchronized (LOCK) {
            List<Entry> entries = new ArrayList<>(library(styles));
            if (entries.size() >= (styles ? STYLE_LIMIT : PROFILE_LIMIT)) {
                throw new IllegalArgumentException(tr("Библиотека заполнена", "Library full"));
            }
            Set<String> used = new HashSet<>(), ids = new HashSet<>();
            for (Entry entry : entries) {
                used.add(fold(entry.name));
                ids.add(entry.id);
            }
            String titleUnique = uniqueName(title, used);
            String id;
            do { id = UUID.randomUUID().toString().replace("-", "").substring(0, 16); } while (ids.contains(id));
            Map<String, Object> data = values == null ? current() : values;
            Map<String, Object> settings = styles ? styleSettings(data, true) : complete(data);
            Entry entry = new Entry(id, titleUnique, new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()), settings);
            entries.add(0, entry);
            writeLibrary(styles, entries);
            return entry;
        }
    }

    public static Entry saveProfile(String name, Map<String, Object> values) { return save(false, name, values); }
    public static Entry saveStyle(String name, Map<String, Object> values) { return save(true, name, values); }

    static boolean rename(boolean styles, String id, String title) {
        synchronized (LOCK) {
            List<Entry> entries = new ArrayList<>(library(styles));
            int index = find(entries, id);
            if (index < 0) return false;
            String next = name(title);
            for (Entry entry : entries) {
                if (!entry.id.equals(id) && fold(entry.name).equals(fold(next))) {
                    throw new IllegalArgumentException(tr("Такое название уже есть", "This name is already in use"));
                }
            }
            Entry old = entries.get(index);
            if (!old.name.equals(next)) {
                entries.set(index, new Entry(old.id, next, old.created, old.settings));
                writeLibrary(styles, entries);
            }
            return true;
        }
    }

    public static void renameProfile(String id, String name) { if (!rename(false, id, name)) throw missing(); }
    public static void renameStyle(String id, String name) { if (!rename(true, id, name)) throw missing(); }

    static boolean update(boolean styles, String id, Map<String, Object> values) {
        synchronized (LOCK) {
            List<Entry> entries = new ArrayList<>(library(styles));
            int index = find(entries, id);
            if (index < 0) return false;
            Entry old = entries.get(index);
            Map<String, Object> data = values == null ? current() : values;
            Map<String, Object> settings = styles ? styleSettings(data, true) : complete(data);
            if (!old.settings.equals(settings)) {
                entries.set(index, new Entry(old.id, old.name, old.created, settings));
                writeLibrary(styles, entries);
            }
            return true;
        }
    }

    public static void updateProfile(String id, Map<String, Object> values) { if (!update(false, id, values)) throw missing(); }
    public static void updateStyle(String id, Map<String, Object> values) { if (!update(true, id, values)) throw missing(); }

    static boolean delete(boolean styles, String id) {
        synchronized (LOCK) {
            List<Entry> entries = new ArrayList<>(library(styles));
            int index = find(entries, id);
            if (index < 0) return false;
            entries.remove(index);
            writeLibrary(styles, entries);
            return true;
        }
    }

    public static void deleteProfile(String id) { if (!delete(false, id)) throw missing(); }
    public static void deleteStyle(String id) { if (!delete(true, id)) throw missing(); }

    private static IllegalArgumentException missing() {
        return new IllegalArgumentException(tr("Запись уже удалена", "This entry has been deleted"));
    }

    public static boolean applyProfile(String id) { synchronized (LOCK) { return apply(profile(id).settings); } }
    public static boolean applyStyle(String id) {
        synchronized (LOCK) {
            Map<String, Object> settings = new LinkedHashMap<>(style(id).settings);
            settings.put("style_preset", 0);
            return apply(settings);
        }
    }

    public static Entry matchingStyle() {
        synchronized (LOCK) {
            if (FloatingDockConfig.num("style_preset") != 0) return null;
            Map<String, Object> current = styleSettings(current(), false);
            for (Entry entry : styles()) if (entry.settings.equals(current)) return entry;
            return null;
        }
    }

    public static boolean apply(Map<String, Object> values) { return FloatingDockConfig.applyWithHistory(values); }
    public static void reset() { FloatingDockConfig.resetAll(); }

    public static Map<String, Object> selectSections(Map<String, Object> values, int sections) {
        return FloatingDockConfig.selectSections(FloatingDockConfig.clean(values), sections);
    }

    public static boolean applySections(Map<String, Object> values, int sections) {
        Map<String, Object> selected = selectSections(values, sections);
        return !selected.isEmpty() && apply(selected);
    }

    public static String exportJson(Map<String, Object> values, String name) {
        return FloatingDockConfig.exportJson(values == null ? current() : FloatingDockConfig.clean(values), name);
    }
    public static FloatingDockConfig.Document parseDocument(String text) { return FloatingDockConfig.parseDocument(text); }
    public static FloatingDockConfig.Document readDocument(InputStream stream) throws IOException { return FloatingDockConfig.readDocument(stream); }

    private static List<HistoryEntry> decodeHistory(JSONArray entries) throws JSONException {
        if (entries == null) return Collections.emptyList();
        if (entries.length() > HISTORY_LIMIT) throw new IllegalArgumentException("invalid history size");
        List<HistoryEntry> history = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject row = entries.getJSONObject(i);
            history.add(new HistoryEntry(metadata(row, "label", 80), complete(FloatingDockConfig.clean(rawSettings(row.optJSONObject("settings"))))));
        }
        return history;
    }

    public static History history() {
        synchronized (LOCK) {
            try {
                String raw = FloatingDockConfig.readStudioState(HISTORY);
                if (raw != null && !raw.isEmpty() && raw.length() <= MAX_STATE) {
                    if (cachedHistory != null && raw.equals(cachedHistoryRaw)) return cachedHistory;
                    JSONTokener in = new JSONTokener(raw);
                    JSONObject value = new JSONObject(in);
                    if (in.nextClean() != 0 || !Integer.valueOf(1).equals(value.opt("schema"))) {
                        throw new IllegalArgumentException("invalid history schema");
                    }
                    if ((value.has("undo") && value.optJSONArray("undo") == null)
                            || (value.has("redo") && value.optJSONArray("redo") == null)) {
                        throw new IllegalArgumentException("invalid history branches");
                    }
                    History decoded = new History(decodeHistory(value.optJSONArray("undo")), decodeHistory(value.optJSONArray("redo")));
                    cachedHistoryRaw = raw;
                    cachedHistory = decoded;
                    return decoded;
                }
            } catch (JSONException | IllegalArgumentException | ClassCastException ignored) {
                // The old single checkpoint remains available on older installations.
            }
            try {
                String checkpoint = FloatingDockConfig.readStudioState(CHECKPOINT);
                if (checkpoint != null && !checkpoint.isEmpty()) {
                    return new History(List.of(new HistoryEntry(tr("Предыдущий вид", "Previous look"),
                            complete(FloatingDockConfig.parseJson(checkpoint)))), Collections.emptyList());
                }
            } catch (IllegalArgumentException | ClassCastException ignored) { }
            return new History(Collections.emptyList(), Collections.emptyList());
        }
    }

    static History afterApply() {
        History history = history();
        List<HistoryEntry> undo = new ArrayList<>(history.undo);
        Map<String, Object> before = current();
        if (undo.isEmpty() || !undo.get(undo.size() - 1).settings.equals(before)) {
            undo.add(new HistoryEntry(tr("До изменения", "Before the change"), before));
        }
        return new History(trimHistory(undo), Collections.emptyList());
    }

    private static List<HistoryEntry> trimHistory(List<HistoryEntry> history) {
        return history.subList(Math.max(0, history.size() - HISTORY_LIMIT), history.size());
    }

    private static JSONArray historyArray(List<HistoryEntry> entries) {
        JSONArray array = new JSONArray();
        for (HistoryEntry entry : entries) array.put(entry.json());
        return array;
    }

    static Map<String, String> historyState(History history) {
        String value = new JSONObject(Map.of("schema", 1, "undo", historyArray(history.undo), "redo", historyArray(history.redo))).toString();
        if (value.length() > MAX_STATE) throw new IllegalArgumentException("Studio history too large");
        HistoryEntry latest = history.undo.isEmpty() ? null : history.undo.get(history.undo.size() - 1);
        String checkpoint = latest == null ? "" : FloatingDockConfig.exportJson(latest.settings);
        return Map.of(HISTORY, value, CHECKPOINT, checkpoint);
    }

    private static boolean step(boolean redo) {
        synchronized (LOCK) {
            History history = history();
            List<HistoryEntry> source = new ArrayList<>(redo ? history.redo : history.undo);
            List<HistoryEntry> target = new ArrayList<>(redo ? history.undo : history.redo);
            Map<String, Object> current = current();
            while (!source.isEmpty()) {
                HistoryEntry entry = source.remove(source.size() - 1);
                if (entry.settings.equals(current)) continue;
                target.add(new HistoryEntry(tr("После изменения", "After the change"), current));
                History next = redo ? new History(trimHistory(target), source) : new History(source, trimHistory(target));
                if (FloatingDockConfig.commitHistory(entry.settings, next)) return true;
                target.remove(target.size() - 1);
            }
            return false;
        }
    }

    public static boolean undo() { return step(false); }
    public static boolean redo() { return step(true); }

    static List<String> normalizeColors(JSONArray array) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < Math.min(array.length(), 32) && result.size() < 12; i++) {
            if (!(array.opt(i) instanceof String)) continue;
            String hex = canonicalColor(array.optString(i));
            if (hex != null && !result.contains(hex)) result.add(hex);
        }
        return result;
    }

    private static String canonicalColor(String value) {
        Integer color = FloatingDockConfig.parseHex(value);
        return color == null ? null : String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF);
    }

    public static List<String> recentColors() {
        synchronized (LOCK) {
            try {
                String raw = FloatingDockConfig.readStudioState(COLORS);
                if (raw != null && raw.length() <= 2048) return normalizeColors(new JSONArray(raw));
            } catch (JSONException | ClassCastException | IllegalArgumentException ignored) { }
            return new ArrayList<>();
        }
    }

    public static void rememberColor(String value) {
        synchronized (LOCK) {
            String hex = canonicalColor(value);
            if (hex == null) return;
            List<String> colors = recentColors();
            colors.remove(hex);
            colors.add(0, hex);
            FloatingDockConfig.writeStudioState(COLORS, new JSONArray(colors.subList(0, Math.min(12, colors.size()))).toString());
        }
    }
}
