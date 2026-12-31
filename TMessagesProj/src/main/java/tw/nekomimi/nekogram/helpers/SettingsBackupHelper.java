package tw.nekomimi.nekogram.helpers;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.SystemClock;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.radolyn.ayugram.messages.AyuSavePreferences;
import com.radolyn.ayugram.utils.AyuGhostPreferences;

import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.PushListenerController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RadialProgressView;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.lang.ref.WeakReference;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

import app.exteraless.backup.EtgBackup;
import kotlin.text.StringsKt;
import tw.nekomimi.nekogram.DialogConfig;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import tw.nekomimi.nekogram.utils.AlertUtil;
import tw.nekomimi.nekogram.utils.FileUtil;
import tw.nekomimi.nekogram.utils.ShareUtil;
import xyz.nextalone.nagram.NaConfig;
import xyz.nextalone.nagram.helper.BookmarksHelper;
import xyz.nextalone.nagram.helper.LocalPeerColorHelper;
import xyz.nextalone.nagram.helper.LocalPremiumStatusHelper;

public final class SettingsBackupHelper {
    public static String backupSettingsJson(boolean isCloud, int indentSpaces) throws JSONException {
        return backupSettingsJson(isCloud, indentSpaces, !isCloud);
    }

    public static String backupSettingsJson(boolean isCloud, int indentSpaces, boolean includeApiKeys) throws JSONException {
        if (isCloud) return serializeCloudBackup(captureCloudBackup(includeApiKeys), indentSpaces);

        JSONObject configJson = new JSONObject();

        spToJSON("userconfing", configJson, key -> SettingsBackupPolicy.allowsKey("userconfing", key, false));
        spToJSON("mainconfig", configJson, key -> SettingsBackupPolicy.allowsKey("mainconfig", key, false));
        spToJSON("themeconfig", configJson, null);
        spToJSON("nkmrcfg", configJson, key -> SettingsBackupPolicy.allowsKey("nkmrcfg", key, false), includeApiKeys);
        if (includeApiKeys) {
            spToJSON("aiConfig", configJson, key -> SettingsBackupPolicy.allowsKey("aiConfig", key, false));
        }
        exportPortableAppearance(configJson);
        JSONObject faveStickers = app.exteraless.utils.FaveStickersBackup.export();
        if (faveStickers != null) {
            configJson.put(app.exteraless.utils.FaveStickersBackup.KEY, faveStickers);
        }

        return configJson.toString(indentSpaces);
    }

    private static SharedPreferences preferences(String section) {
        return ApplicationLoader.applicationContext.getSharedPreferences(section, Context.MODE_PRIVATE);
    }

    private static boolean validCloudValue(String section, String key, Object value, boolean includeApiKeys) {
        SettingsBackupPolicy.Kind kind = SettingsBackupPolicy.cloudKind(section, key, includeApiKeys);
        if (kind == null) return false;
        return switch (kind) {
            case BOOL -> value instanceof Boolean;
            case INT -> value instanceof Integer && SettingsBackupPolicy.validCloudInt(key, (Integer) value)
                    && SettingsBackupPolicy.inNumericDomain(section, key, BigDecimal.valueOf((Integer) value));
            case STRING -> value instanceof String && SettingsBackupPolicy.validCloudString((String) value);
            default -> false;
        };
    }

    private static boolean validCloudFont(Object family, String key, Object value) {
        if (!(family instanceof Integer) || !portableFont((Integer) family)) return false;
        return "family".equals(key) || ("weight_" + family).equals(key) && value instanceof Integer
                && (Integer) value >= app.exteraless.appearance.InterfaceFonts.REGULAR
                && (Integer) value <= app.exteraless.appearance.InterfaceFonts.BOLD;
    }

    /** Read raw JSON so repeated names cannot be silently collapsed by a JSON tree parser. */
    public static void importCloudSettings(String json, boolean includeApiKeys) throws JSONException {
        applyCloudSettings(parseCloudSettings(json, includeApiKeys), includeApiKeys);
    }

    /** Parse and filter wire data off the main thread; never read or write preferences here. */
    static JsonObject parseCloudSettings(String json, boolean includeApiKeys) throws JSONException {
        if (json == null || json.length() > 32 * 1024 * 1024) throw new JSONException("Invalid cloud settings backup");
        JsonObject backup = new JsonObject();
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.setStrictness(Strictness.STRICT);
            Set<String> sections = new HashSet<>();
            reader.beginObject();
            while (reader.hasNext()) {
                String section = reader.nextName();
                if (!SettingsBackupPolicy.allowsSection(section, true)) {
                    reader.skipValue();
                    continue;
                }
                if (!sections.add(section)) throw new IllegalArgumentException();
                JsonObject values = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (SettingsBackupPolicy.cloudKind(section, key, includeApiKeys) == null) {
                        reader.skipValue();
                        continue;
                    }
                    if (values.has(key)) throw new IllegalArgumentException();
                    JsonToken token = reader.peek();
                    switch (token) {
                        case BOOLEAN -> values.addProperty(key, reader.nextBoolean());
                        case STRING -> values.addProperty(key, reader.nextString());
                        case NUMBER -> {
                            String number = reader.nextString();
                            if (number.length() > 32) throw new IllegalArgumentException();
                            values.addProperty(key, new BigDecimal(number));
                        }
                        default -> throw new IllegalArgumentException();
                    }
                }
                reader.endObject();
                backup.add(section, values);
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException();
        } catch (IOException | RuntimeException error) {
            throw new JSONException("Invalid cloud settings backup");
        }
        return backup;
    }

    public static void importCloudSettings(JsonObject configJson) throws JSONException {
        applyCloudSettings(configJson, false);
    }

    /** The backup was valid but contains no settings allowed on this client. */
    static final class CloudNoSupportedSettingsException extends JSONException {
        private CloudNoSupportedSettingsException() {
            super(getString(R.string.CloudConfigNoSupportedSettings));
        }
    }

    /** A local persistence failure, not a malformed or damaged cloud payload. */
    public static final class CloudRestoreException extends JSONException {
        public final boolean rollbackIncomplete;

        private CloudRestoreException(boolean rollbackIncomplete) {
            super(rollbackIncomplete ? "Could not save cloud settings; rollback incomplete"
                    : "Could not save cloud settings; changes rolled back");
            this.rollbackIncomplete = rollbackIncomplete;
        }
    }

    private record CloudChange(SharedPreferences preferences, Map<String, Object> values, Map<String, Object> original) {}

    @SuppressLint("ApplySharedPref")
    static synchronized void applyCloudSettings(JsonObject backup, boolean includeApiKeys) throws JSONException {
        if (backup == null) throw new JSONException("Invalid cloud settings backup");
        Map<String, Map<String, Object>> staged = new LinkedHashMap<>();
        try {
            for (Map.Entry<String, JsonElement> section : backup.entrySet()) {
                String name = section.getKey();
                if (!SettingsBackupPolicy.allowsSection(name, true)) continue;
                if (!section.getValue().isJsonObject()) throw new IllegalArgumentException();
                Map<String, Object> values = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> item : section.getValue().getAsJsonObject().entrySet()) {
                    String key = item.getKey();
                    if (SettingsBackupPolicy.cloudKind(name, key, includeApiKeys) == null) continue;
                    JsonPrimitive primitive = item.getValue().getAsJsonPrimitive();
                    Object value = primitive.isBoolean() ? primitive.getAsBoolean()
                            : primitive.isNumber() ? primitive.getAsBigDecimal().intValueExact()
                            : primitive.getAsString();
                    if (!validCloudValue(name, key, value, includeApiKeys)) throw new IllegalArgumentException();
                    values.put(key, value);
                }
                if ("materialless_features".equals(name)) {
                    // Older backups only carried centered_profile. Restore that layout even
                    // if a newer position had previously been saved on this device.
                    if (values.get("profile_avatar_position") instanceof Integer) {
                        values.put("centered_profile", ((Integer) values.get("profile_avatar_position")) == 1);
                    } else if (values.get("centered_profile") instanceof Boolean) {
                        // Absence retains legacy START semantics if the device's language later changes.
                        values.put("profile_avatar_position", null);
                    }
                }
                if ("materialless_fonts".equals(name)) {
                    Object family = values.get("family");
                    // Local/custom font payloads in older backups are not portable.
                    values.entrySet().removeIf(item -> !validCloudFont(family, item.getKey(), item.getValue()));
                }
                if (!values.isEmpty()) staged.put(name, values);
            }
        } catch (RuntimeException error) {
            throw new JSONException("Invalid cloud settings backup");
        }
        if (staged.isEmpty()) throw new CloudNoSupportedSettingsException();

        List<CloudChange> changes = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> entry : staged.entrySet()) {
            SharedPreferences prefs = preferences(entry.getKey());
            Map<String, ?> existing = prefs.getAll();
            Map<String, Object> original = new HashMap<>();
            Map<String, Object> values = entry.getValue();
            values.entrySet().removeIf(item -> Objects.equals(existing.get(item.getKey()), item.getValue()));
            for (String key : values.keySet()) {
                Object value = existing.get(key);
                original.put(key, value instanceof Set<?> ? new HashSet<>((Set<?>) value) : value);
            }
            if (!values.isEmpty()) changes.add(new CloudChange(prefs, values, original));
        }

        List<CloudChange> attempted = new ArrayList<>();
        try {
            for (CloudChange change : changes) {
                SharedPreferences.Editor editor = change.preferences().edit();
                change.values().forEach((key, value) -> putPreference(editor, key, value));
                // commit() can update in-memory values even if disk persistence returns false.
                attempted.add(change);
                if (!editor.commit()) throw new IllegalStateException();
            }
        } catch (RuntimeException failure) {
            boolean rolledBack = true;
            for (int i = attempted.size() - 1; i >= 0; i--) {
                CloudChange change = attempted.get(i);
                try {
                    Map<String, ?> current = change.preferences().getAll();
                    SharedPreferences.Editor editor = change.preferences().edit();
                    for (String key : change.values().keySet()) {
                        Object before = change.original().get(key);
                        Object now = current.get(key);
                        if (Objects.equals(now, change.values().get(key)) || Objects.equals(now, before)) {
                            putPreference(editor, key, before);
                        } else {
                            // Do not overwrite another writer's change.
                            rolledBack = false;
                        }
                    }
                    if (!editor.commit()) rolledBack = false;
                } catch (RuntimeException rollbackFailure) {
                    rolledBack = false;
                }
            }
            throw new CloudRestoreException(!rolledBack);
        }
    }

    @SuppressWarnings("unchecked")
    private static void putPreference(SharedPreferences.Editor editor, String key, Object value) {
        if (value == null) editor.remove(key);
        else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) editor.putInt(key, (Integer) value);
        else if (value instanceof String) editor.putString(key, (String) value);
        else if (value instanceof Long) editor.putLong(key, (Long) value);
        else if (value instanceof Float) editor.putFloat(key, (Float) value);
        else if (value instanceof Set<?>) editor.putStringSet(key, (Set<String>) value);
        else throw new IllegalArgumentException("Invalid preference value");
    }

    private static boolean portableFont(int family) {
        return SettingsBackupPolicy.portableFont(family, app.exteraless.appearance.InterfaceFonts.CUSTOM,
                app.exteraless.appearance.InterfaceFonts.LAST_CUSTOM, app.exteraless.appearance.InterfaceFonts.LAST_FAMILY);
    }

    /** A cloud-only, already filtered copy of preference values at admission. */
    static final class CloudBackupSnapshot {
        private final Map<String, Map<String, Object>> sections;

        private CloudBackupSnapshot(Map<String, Map<String, Object>> sections) {
            this.sections = Collections.unmodifiableMap(new LinkedHashMap<>(sections));
        }
    }

    /** Capture on the owner thread; the background serializer does not read live preferences. */
    static CloudBackupSnapshot captureCloudBackup(boolean includeApiKeys) {
        Map<String, Map<String, Object>> sections = new LinkedHashMap<>();
        for (String section : SettingsBackupPolicy.CLOUD_SECTIONS) {
            sections.put(section, captureSection(section, includeApiKeys));
        }
        return new CloudBackupSnapshot(sections);
    }

    static String serializeCloudBackup(CloudBackupSnapshot snapshot) throws JSONException {
        return serializeCloudBackup(snapshot, 0);
    }

    private static String serializeCloudBackup(CloudBackupSnapshot snapshot, int indentSpaces) throws JSONException {
        JSONObject target = new JSONObject();
        boolean hasSettings = false;
        for (Map.Entry<String, Map<String, Object>> section : snapshot.sections.entrySet()) {
            JSONObject result = new JSONObject();
            for (Map.Entry<String, Object> entry : section.getValue().entrySet()) {
                result.put(entry.getKey(), entry.getValue());
            }
            if (!section.getValue().isEmpty()) hasSettings = true;
            target.put(section.getKey(), result);
        }
        // Never replace an existing remote backup with an empty set from a fresh install.
        if (!hasSettings) throw new JSONException("No portable settings to back up");
        return target.toString(indentSpaces);
    }

    private static Map<String, Object> captureSection(String section, boolean includeApiKeys) {
        Map<String, ?> values = preferences(section).getAll();
        Map<String, Object> captured = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (validCloudValue(section, key, value, includeApiKeys)
                    && (!"materialless_fonts".equals(section) || validCloudFont(values.get("family"), key, value))) {
                // The exact cloud policy permits immutable scalars only.
                captured.put(key, value);
            }
        }
        return Collections.unmodifiableMap(captured);
    }

    private static Map<String, Map<String, Object>> capturePortableAppearance() {
        Context context = ApplicationLoader.applicationContext;
        Map<String, Map<String, Object>> sections = new LinkedHashMap<>();
        Map<String, Object> features = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entry : context.getSharedPreferences("materialless_features", Context.MODE_PRIVATE).getAll().entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (!SettingsBackupPolicy.allowsKey("materialless_features", key, false)) continue;
            boolean allowed = SettingsBackupPolicy.avatarStyleInt(key)
                    ? validCloudValue("materialless_features", key, value, false) : value instanceof Boolean;
            if (allowed) features.put(key, value);
        }
        sections.put("materialless_features", Collections.unmodifiableMap(features));
        Map<String, ?> fonts = context.getSharedPreferences("materialless_fonts", Context.MODE_PRIVATE).getAll();
        Object family = fonts.get("family");
        if (family instanceof Integer && portableFont((Integer) family)) {
            Map<String, Object> font = new LinkedHashMap<>();
            font.put("family", family);
            String weightKey = "weight_" + family;
            Object weight = fonts.get(weightKey);
            if (weight instanceof Integer && (Integer) weight >= app.exteraless.appearance.InterfaceFonts.REGULAR
                    && (Integer) weight <= app.exteraless.appearance.InterfaceFonts.BOLD) {
                font.put(weightKey, weight);
            }
            sections.put("materialless_fonts", Collections.unmodifiableMap(font));
        }
        // Local font file names/paths and file payloads are intentionally never included.
        return sections;
    }

    private static void exportPortableAppearance(JSONObject target) throws JSONException {
        for (Map.Entry<String, Map<String, Object>> section : capturePortableAppearance().entrySet()) {
            writeSnapshotSection(section.getKey(), target, section.getValue());
        }
    }

    private static void writeSnapshotSection(String sp, JSONObject target, Map<String, ?> entries) throws JSONException {
        JSONObject jsonConfig = new JSONObject();
        for (Map.Entry<String, ?> entry : entries.entrySet()) {
            jsonConfig.put(encodedBackupKey(entry.getKey(), entry.getValue()), entry.getValue());
        }
        target.put(sp, jsonConfig);
    }

    private static boolean isPortableFontEntry(JsonObject section, String key, JsonPrimitive value) {
        try {
            JsonElement family = section.get("family");
            if (family == null || !family.isJsonPrimitive() || !family.getAsJsonPrimitive().isNumber()) return false;
            int id = family.getAsBigDecimal().intValueExact();
            if (!portableFont(id) || !value.isNumber()) return false;
            int number = value.getAsBigDecimal().intValueExact();
            return "family".equals(key) || ("weight_" + id).equals(key)
                    && number >= app.exteraless.appearance.InterfaceFonts.REGULAR && number <= app.exteraless.appearance.InterfaceFonts.BOLD;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static boolean isCompatibleRestoredValue(String section, String key, JsonPrimitive value) {
        SettingsBackupPolicy.Kind kind = SettingsBackupPolicy.expectedKind(section, key);
        boolean encodedLong = key.endsWith("_long"), encodedFloat = key.endsWith("_float");
        switch (kind) {
            case BOOL: if (!value.isBoolean() || encodedLong || encodedFloat) return false; break;
            case INT: if (!value.isNumber() || encodedLong || encodedFloat) return false; break;
            case LONG: if (!value.isNumber() || !encodedLong) return false; break;
            case FLOAT: if (!value.isNumber() || !encodedFloat) return false; break;
            case STRING: if (!value.isString() || encodedLong || encodedFloat) return false; break;
            default: if (!value.isNumber() && (encodedLong || encodedFloat)) return false;
        }
        try {
            if (value.isNumber()) {
                if (encodedLong) value.getAsBigDecimal().longValueExact();
                else if (encodedFloat) return Float.isFinite(value.getAsFloat());
                else {
                    int number = value.getAsBigDecimal().intValueExact();
                    if (("mainconfig".equals(section) && SettingsBackupPolicy.CHAT_BACKDROP.equals(key))
                            || ("materialless_features".equals(section) && SettingsBackupPolicy.avatarStyleInt(key))) {
                        return SettingsBackupPolicy.validCloudInt(key, number);
                    }
                }
            }
            return true;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static void spToJSON(String sp, JSONObject object, Function<String, Boolean> filter) throws JSONException {
        spToJSON(sp, object, filter, true);
    }

    private static boolean allowsExportEntry(String sp, String key, Object value, Function<String, Boolean> filter, boolean includeApiKeys) {
        if ("nkmrcfg".equals(sp) && isDeviceSpecificPushKey(key)) return false;
        if (!includeApiKeys && (key.endsWith("Key") || key.contains("Token") || key.contains("AccountID"))) return false;
        if (filter != null && !filter.apply(key)) return false;
        return !"mainconfig".equals(sp) || !SettingsBackupPolicy.CHAT_BACKDROP.equals(SettingsBackupPolicy.baseKey(key))
                || validCloudValue(sp, key, value, false);
    }

    private static String encodedBackupKey(String key, Object value) {
        if (value instanceof Long) return key + "_long";
        if (value instanceof Float) return key + "_float";
        return key;
    }

    private static void spToJSON(String sp, JSONObject object, Function<String, Boolean> filter, boolean includeApiKeys) throws JSONException {
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences(sp, Activity.MODE_PRIVATE);
        JSONObject jsonConfig = new JSONObject();
        for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            if (!allowsExportEntry(sp, entry.getKey(), entry.getValue(), filter, includeApiKeys)) continue;
            jsonConfig.put(encodedBackupKey(entry.getKey(), entry.getValue()), entry.getValue());
        }
        object.put(sp, jsonConfig);
    }

    // Accessed only on the UI thread. Pure reading can be canceled; once
    // settings/stickers are admitted, keep the gate until their actual result.
    private static LocalRestoreUi activeLocalRestore;
    private static long localRestoreGeneration;
    private static final CloudPayloadWorker localSettingsReader = new CloudPayloadWorker("local-settings-read");
    private static final long LOCAL_READ_TIMEOUT_MS = 45_000L;
    private static final long LOCAL_READ_PROGRESS_DELAY_MS = 150L;

    private static final class LocalRestoreUi {
        final WeakReference<Activity> source;
        final int account = UserConfig.selectedAccount;
        final UserConfig.AccountSession accountSession = UserConfig.getInstance(account).getAccountSession();
        final long accountGeneration = MediaDataController.getInstance(account).getFaveStickerImportGeneration();
        long generation, readDeadline;
        boolean reading, hidden;
        BooleanSupplier readGuard;
        Runnable readWatchdog, readProgressTask, cancelRead;
        WeakReference<AlertDialog> progress;

        LocalRestoreUi(Activity activity) {
            source = new WeakReference<>(activity);
        }

        boolean matchesSession() {
            if (account != UserConfig.selectedAccount || accountSession == null) return false;
            UserConfig config = UserConfig.getInstance(account);
            // Device-only settings are legitimate before login, but a recycled
            // inactive slot must not be interchangeable with the original one.
            boolean same = accountSession.userId == 0L
                    ? config.getAccountSession() == accountSession && config.getClientUserId() == 0L
                    : config.matchesAccountSession(accountSession);
            return same && accountGeneration == MediaDataController.getInstance(account).getFaveStickerImportGeneration();
        }

        Activity currentActivity() {
            Activity activity = source.get();
            return isLocalRestoreActivityAlive(activity) && matchesSession() ? activity : null;
        }
    }

    private static boolean isLocalRestoreActivityAlive(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    public static void importSettings(Context context, File settingsFile) {
        if (settingsFile == null) return;
        AndroidUtilities.executeOnUIThread(() -> {
            Activity activity = AndroidUtilities.findActivity(context);
            if (!isLocalRestoreActivityAlive(activity)) return;
            if (activeLocalRestore != null) {
                showLocalRestoreMessage(activity, R.string.LocalConfigRestoreBusy);
                return;
            }
            confirmLocalRestore(new LocalRestoreUi(activity), () -> LocalSettingsBackupReader.read(settingsFile), null);
        });
    }

    /** Known JSON selected through the system picker. Open only after consent. */
    public static void importSettingsFromUri(Context context, Uri uri) {
        importSettingsFromUri(context, uri, null);
    }

    /** Retain the picker owner until its deferred overwrite confirmation is accepted. */
    public static void importSettingsFromUri(Context context, Uri uri, BooleanSupplier stillCurrent) {
        if (uri == null) return;
        AndroidUtilities.executeOnUIThread(() -> {
            Activity activity = AndroidUtilities.findActivity(context);
            if (!isLocalRestoreActivityAlive(activity) || !checkLocalRoute(stillCurrent)) return;
            if (activeLocalRestore != null) {
                showLocalRestoreMessage(activity, R.string.LocalConfigRestoreBusy);
                return;
            }
            LocalRestoreUi origin = new LocalRestoreUi(activity);
            ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
            confirmLocalRestore(origin, () -> LocalSettingsBackupReader.read(resolver, uri), stillCurrent);
        });
    }

    /**
     * A mixed-format picker needs only provider display-name metadata to route
     * the selected URI. Query it on the bounded read worker without opening
     * the backup bytes, then ask for consent if this is a JSON backup.
     */
    public static void routeSettingsFromUri(Context context, Uri uri, BooleanSupplier stillCurrent,
            Consumer<Uri> otherFormat) {
        if (uri == null || stillCurrent == null || otherFormat == null) return;
        AndroidUtilities.executeOnUIThread(() -> {
            Activity activity = AndroidUtilities.findActivity(context);
            if (!isLocalRestoreActivityAlive(activity) || !checkLocalRoute(stillCurrent)) return;
            if (activeLocalRestore != null) {
                showLocalRestoreMessage(activity, R.string.LocalConfigRestoreBusy);
                return;
            }
            LocalRestoreUi origin = new LocalRestoreUi(activity);
            ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
            startLocalRead(origin, () -> LocalSettingsBackupReader.isJsonUri(resolver, uri), stillCurrent, json -> {
                // Metadata lookup has settled, and no preference apply was
                // admitted. Release its pure gate before prompting or routing.
                finishLocalRestore(origin, null, 0);
                if (origin.currentActivity() == null || !checkLocalRoute(stillCurrent)) return;
                if (json) {
                    confirmLocalRestore(origin, () -> LocalSettingsBackupReader.read(resolver, uri), stillCurrent);
                } else {
                    otherFormat.accept(uri);
                }
            });
        });
    }

    /** Read a selected legacy .extera file before showing its known-key consent. */
    public static void prepareEtgImport(Context context, File file, BooleanSupplier stillCurrent,
            Consumer<EtgImportPreview> callback) {
        if (file == null || stillCurrent == null || callback == null) return;
        AndroidUtilities.executeOnUIThread(() -> startEtgPreview(AndroidUtilities.findActivity(context),
                () -> EtgBackup.readBackupForImport(file), stillCurrent, callback));
    }

    /** Already-decoded compatibility input: consent must refer to the values presented, not a mutable caller tree. */
    public static void prepareEtgImport(Context context, JsonObject backup, BooleanSupplier stillCurrent,
            Consumer<EtgImportPreview> callback) {
        if (backup == null || stillCurrent == null || callback == null
                || Looper.myLooper() != Looper.getMainLooper() || !checkLocalRoute(stillCurrent)) return;
        JsonObject snapshot = backup.deepCopy();
        startEtgPreview(AndroidUtilities.findActivity(context), () -> snapshot, stillCurrent, callback);
    }

    /** Read the original granted URI directly; never create a temporary backup copy. */
    public static void prepareEtgImport(Context context, Uri uri, BooleanSupplier stillCurrent,
            Consumer<EtgImportPreview> callback) {
        if (uri == null || stillCurrent == null || callback == null) return;
        AndroidUtilities.executeOnUIThread(() -> {
            Activity activity = AndroidUtilities.findActivity(context);
            if (!isLocalRestoreActivityAlive(activity) || !checkLocalRoute(stillCurrent)) return;
            ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
            startEtgPreview(activity, () -> EtgBackup.readBackupForImport(resolver, uri), stillCurrent, callback);
        });
    }

    private static void startEtgPreview(Activity activity, Callable<JsonObject> read, BooleanSupplier stillCurrent,
            Consumer<EtgImportPreview> callback) {
        if (!isLocalRestoreActivityAlive(activity) || !checkLocalRoute(stillCurrent)) return;
        if (activeLocalRestore != null) {
            showLocalRestoreMessage(activity, R.string.LocalConfigRestoreBusy);
            return;
        }
        LocalRestoreUi origin = new LocalRestoreUi(activity);
        final EtgBackup.ImportValidation validation;
        try {
            // Capture the table on main: lazy construction can initialize live
            // config bindings. Only its pure validation runs on the read worker.
            validation = EtgBackup.captureImportValidation();
        } catch (RuntimeException | Error failure) {
            if (origin.currentActivity() == activity && checkLocalRoute(stillCurrent)) {
                showLocalRestoreMessage(activity, R.string.LocalConfigRestoreReadFailed);
            }
            return;
        }
        startLocalRead(origin, () -> validation.prepare(read.call()), stillCurrent, prepared -> {
            // Preview is read-only. Do not retain the shared gate while the
            // user weighs consent, but keep the exact authenticated owner.
            finishLocalRestore(origin, null, 0);
            if (origin.currentActivity() == null || !checkLocalRoute(stillCurrent)) return;
            callback.accept(new EtgImportPreview(origin, stillCurrent, prepared));
        });
    }

    /** One-shot accepted-value preview, scoped to the original .extera import owner. */
    public static final class EtgImportPreview {
        private final LocalRestoreUi origin;
        private final BooleanSupplier stillCurrent;
        private final EtgBackup.PreparedImport prepared;
        private boolean decided;
        private long appliedGeneration;

        private EtgImportPreview(LocalRestoreUi origin, BooleanSupplier stillCurrent, EtgBackup.PreparedImport prepared) {
            this.origin = origin;
            this.stillCurrent = stillCurrent;
            this.prepared = prepared;
        }

        public int countKnownKeys() {
            return prepared.countKnownKeys();
        }

        public boolean isCurrent() {
            return Looper.myLooper() == Looper.getMainLooper() && !decided
                    && origin.currentActivity() != null && checkLocalRoute(stillCurrent);
        }

        /**
         * Execute only the previously validated values on main. -1 means no
         * successful apply receipt (stale, busy, duplicate, or actual failure).
         */
        public int apply() {
            if (Looper.myLooper() != Looper.getMainLooper() || decided) return -1;
            decided = true;
            Activity activity = origin.currentActivity();
            if (activity == null || !checkLocalRoute(stillCurrent) || countKnownKeys() == 0) return -1;
            if (activeLocalRestore != null) {
                showLocalRestoreMessage(activity, R.string.LocalConfigRestoreBusy);
                return -1;
            }

            final long applyTicket = origin.generation = ++localRestoreGeneration;
            origin.reading = false;
            activeLocalRestore = origin;
            int applied = -1;
            try {
                applied = EtgBackup.applyPreparedImport(prepared);
                if (applied > 0) appliedGeneration = applyTicket;
            } catch (RuntimeException failure) {
                // Earlier entries may have committed; do not claim a clean no-op.
            } finally {
                if (activeLocalRestore == origin && origin.generation == applyTicket) {
                    activeLocalRestore = null;
                }
            }
            if (applied < 0 && origin.currentActivity() == activity && checkLocalRoute(stillCurrent)) {
                showLocalRestoreMessage(activity, R.string.LocalConfigRestoreFailed);
            }
            return applied;
        }

        /** A restart button must never kill a newer local restore or another session. */
        public boolean canRestart() {
            return Looper.myLooper() == Looper.getMainLooper() && appliedGeneration != 0
                    && origin.generation == appliedGeneration && localRestoreGeneration == appliedGeneration
                    && activeLocalRestore == null && origin.currentActivity() != null && checkLocalRoute(stillCurrent);
        }
    }

    // All route guards are evaluated only on main. A disappeared picker
    // owner must not be rescued by capturing the currently selected account.
    private static boolean checkLocalRoute(BooleanSupplier stillCurrent) {
        try {
            return stillCurrent == null || stillCurrent.getAsBoolean();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static void confirmLocalRestore(LocalRestoreUi origin, Callable<JsonObject> read,
            BooleanSupplier stillCurrent) {
        Activity activity = origin.currentActivity();
        if (activity == null || !checkLocalRoute(stillCurrent)) return;
        if (activeLocalRestore != null) {
            showLocalRestoreMessage(activity, R.string.LocalConfigRestoreBusy);
            return;
        }
        boolean[] decided = {false};
        AlertUtil.showConfirmIf(activity,
                getString(R.string.ImportSettingsAlert),
                R.drawable.msg_photo_settings_solar,
                getString(R.string.Import),
                true,
                () -> origin.currentActivity() == activity && checkLocalRoute(stillCurrent),
                () -> {
                    if (decided[0]) return;
                    decided[0] = true;
                    if (origin.currentActivity() != null && checkLocalRoute(stillCurrent)) {
                        importSettingsConfirmed(origin, read);
                    }
                });
    }

    public static void importSettingsConfirmed(Context context, File settingsFile) {
        AndroidUtilities.executeOnUIThread(() -> {
            Activity activity = AndroidUtilities.findActivity(context);
            if (isLocalRestoreActivityAlive(activity) && settingsFile != null) {
                importSettingsConfirmed(new LocalRestoreUi(activity), settingsFile);
            }
        });
    }

    private static void importSettingsConfirmed(LocalRestoreUi origin, File settingsFile) {
        if (settingsFile == null) return;
        importSettingsConfirmed(origin, () -> LocalSettingsBackupReader.read(settingsFile));
    }

    private static void importSettingsConfirmed(LocalRestoreUi origin, Callable<JsonObject> read) {
        // After the user confirms, the original Activity/session owns the
        // import, independent of subsequent picker navigation.
        startLocalRead(origin, read, null, config -> applyLocalRead(origin, config));
    }

    private static <T> void startLocalRead(LocalRestoreUi origin, Callable<T> read,
            BooleanSupplier stillCurrent, Consumer<T> success) {
        Activity activity = origin.currentActivity();
        if (activity == null || !checkLocalRoute(stillCurrent)) return;
        if (activeLocalRestore != null) {
            showLocalRestoreMessage(activity, R.string.LocalConfigRestoreBusy);
            return;
        }
        final long readTicket = origin.generation = ++localRestoreGeneration;
        origin.reading = true;
        origin.readGuard = stillCurrent;
        activeLocalRestore = origin;
        origin.readDeadline = SystemClock.elapsedRealtime() + LOCAL_READ_TIMEOUT_MS;
        origin.readWatchdog = () -> {
            if (ownsLocalRead(origin, readTicket)) cancelLocalRead(origin, R.string.LocalConfigRestoreReadTimeout);
        };
        origin.readProgressTask = () -> {
            if (ownsLocalRead(origin, readTicket)) showLocalRestoreProgress(origin, true);
        };
        AndroidUtilities.runOnUIThread(origin.readWatchdog, LOCAL_READ_TIMEOUT_MS);
        AndroidUtilities.runOnUIThread(origin.readProgressTask, LOCAL_READ_PROGRESS_DELAY_MS);
        try {
            // No preference, account, Activity or gate access from this worker.
            // Always enqueue the result on main, including a very fast read.
            Runnable cancel = localSettingsReader.submit(read,
                    (value, failure) -> AndroidUtilities.runOnUIThread(() ->
                            receiveLocalRead(origin, readTicket, value, failure, success)));
            if (ownsLocalRead(origin, readTicket)) origin.cancelRead = cancel;
            else cancel.run();
        } catch (java.util.concurrent.RejectedExecutionException busy) {
            if (ownsLocalRead(origin, readTicket)) cancelLocalRead(origin, R.string.LocalConfigRestoreReadBusy);
        } catch (RuntimeException | Error failure) {
            if (ownsLocalRead(origin, readTicket)) cancelLocalRead(origin, R.string.LocalConfigRestoreReadFailed);
        }
    }

    /** The mixed picker reuses its origin for the later confirmed JSON read.
     * Each pure stage therefore needs its own ticket, not just owner identity. */
    private static boolean ownsLocalRead(LocalRestoreUi origin, long readTicket) {
        return activeLocalRestore == origin && origin.reading && origin.generation == readTicket;
    }

    private static <T> void receiveLocalRead(LocalRestoreUi origin, long readTicket, T value,
            Throwable failure, Consumer<T> success) {
        if (!ownsLocalRead(origin, readTicket)) return;
        if (SystemClock.elapsedRealtime() >= origin.readDeadline) {
            cancelLocalRead(origin, R.string.LocalConfigRestoreReadTimeout);
            return;
        }
        Activity activity = origin.currentActivity();
        BooleanSupplier stillCurrent = origin.readGuard;
        if (activity == null || !checkLocalRoute(stillCurrent)) {
            cancelLocalRead(origin, 0);
            return;
        }
        if (failure != null || value == null) {
            // Do not log or display a parser exception or a path: a settings
            // backup can contain API keys and other private values.
            int message = failure == null || failure instanceof java.io.IOException || failure instanceof JsonParseException
                    ? R.string.LocalConfigRestoreInvalidFile : R.string.LocalConfigRestoreReadFailed;
            cancelLocalRead(origin, message);
            return;
        }

        // Retire the read UI before the main continuation so dismiss is not
        // interpreted as user cancellation or a request to hide a later dialog.
        origin.reading = false;
        clearLocalReadWork(origin, false);
        dismissLocalRestoreProgress(origin);
        if (activeLocalRestore != origin || origin.generation != readTicket) return;
        if (origin.currentActivity() != activity || !checkLocalRoute(stillCurrent)) {
            finishLocalRestore(origin, null, 0);
            return;
        }
        success.accept(value);
    }

    private static void applyLocalRead(LocalRestoreUi origin, JsonObject configJson) {
        Activity activity = origin.currentActivity();
        if (activeLocalRestore != origin || origin.reading || activity == null) {
            finishLocalRestore(origin, null, 0);
            return;
        }
        // From here cancellation/timeout can no longer abandon admitted writes.
        final long applyTicket = origin.generation;
        try {
            importLocalSettings(configJson, result -> AndroidUtilities.executeOnUIThread(() -> {
                if (activeLocalRestore == origin && !origin.reading && origin.generation == applyTicket) {
                    finishLocalRestore(origin, result, 0);
                }
            }));
        } catch (Exception e) {
            FileLog.e(e);
            // Preference writes span multiple sections, so earlier commits may
            // have succeeded before an exception from a later section.
            finishLocalRestore(origin, null, R.string.LocalConfigRestoreFailed);
        }
        // Preference-only restores settle synchronously. Only admitted
        // asynchronous sticker work needs the noncancelable Hide progress UI.
        if (activeLocalRestore == origin && origin.currentActivity() == activity) {
            showLocalRestoreProgress(origin, false);
        }
    }

    private static void clearLocalReadWork(LocalRestoreUi origin, boolean cancelWork) {
        Runnable watchdog = origin.readWatchdog;
        Runnable progressTask = origin.readProgressTask;
        Runnable cancel = origin.cancelRead;
        origin.readWatchdog = origin.readProgressTask = origin.cancelRead = null;
        origin.readGuard = null;
        if (watchdog != null) AndroidUtilities.cancelRunOnUIThread(watchdog);
        if (progressTask != null) AndroidUtilities.cancelRunOnUIThread(progressTask);
        if (cancelWork && cancel != null) {
            // Cancellation only drops the result/removes queued pure work; an
            // in-flight reader may still finish without touching preferences.
            try { cancel.run(); } catch (RuntimeException ignored) {}
        }
    }

    private static void cancelLocalRead(LocalRestoreUi origin, int failureMessage) {
        if (activeLocalRestore != origin || !origin.reading) return;
        if (!checkLocalRoute(origin.readGuard)) failureMessage = 0;
        finishLocalRestore(origin, null, failureMessage);
    }

    private static void dismissLocalRestoreProgress(LocalRestoreUi origin) {
        AlertDialog progress = origin.progress == null ? null : origin.progress.get();
        origin.progress = null;
        try {
            if (progress != null) progress.dismiss();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static void showLocalRestoreProgress(LocalRestoreUi origin, boolean reading) {
        if (activeLocalRestore != origin || origin.reading != reading) return;
        Activity activity = origin.currentActivity();
        if (activity == null || reading && !checkLocalRoute(origin.readGuard)) {
            if (reading) cancelLocalRead(origin, 0);
            return;
        }
        final long dialogTicket = origin.generation;
        try {
            RadialProgressView spinner = new RadialProgressView(activity);
            spinner.setSize(dp(32));
            AlertDialog progress = new AlertDialog.Builder(activity)
                    .setTitle(getString(R.string.ImportSettings))
                    .setMessage(getString(reading ? R.string.LocalConfigRestoreReading : R.string.LocalConfigRestorePending))
                    .setView(spinner, 48)
                    .setPositiveButton(getString(reading ? R.string.Cancel : R.string.Hide), null)
                    .setOnPreDismissListener(dialog -> {
                        if (activeLocalRestore != origin || origin.generation != dialogTicket || origin.reading != reading
                                || origin.progress == null || origin.progress.get() != dialog) return;
                        origin.progress = null;
                        if (reading) {
                            // Cancel/Back in the read-only phase really cancels.
                            cancelLocalRead(origin, 0);
                        } else {
                            // Hide after admission never cancels pending writes.
                            origin.hidden = true;
                        }
                    })
                    .create();
            origin.progress = new WeakReference<>(progress);
            progress.setCanceledOnTouchOutside(false);
            progress.show();
            if (!progress.isShowing()) {
                origin.progress = null;
                if (!reading) origin.hidden = true;
            }
        } catch (Exception e) {
            // A disappearing window is not permission to abandon queued writes.
            // The read phase will still recheck the original Activity before applying.
            dismissLocalRestoreProgress(origin);
            if (!reading) origin.hidden = true;
            FileLog.e(e);
        }
    }

    private static void finishLocalRestore(LocalRestoreUi origin, LocalRestoreResult result, int failureMessage) {
        if (activeLocalRestore != origin) return;
        boolean wasReading = origin.reading;
        origin.reading = false;
        activeLocalRestore = null;
        clearLocalReadWork(origin, wasReading);
        dismissLocalRestoreProgress(origin);
        // Explicit pre-apply cancel or stale Activity/session: quiet release.
        if (result == null && failureMessage == 0) return;
        try {
            Activity activity = origin.currentActivity();
            if (activity == null || ApplicationLoader.mainInterfacePaused) return;

            if (result == LocalRestoreResult.SUCCESS) {
                if (origin.hidden) {
                    Toast.makeText(activity, getString(R.string.LocalConfigRestoreCompleted), Toast.LENGTH_LONG).show();
                    return;
                }
                AlertDialog restart = new AlertDialog(activity, 0);
                restart.setTitle(getString(R.string.NagramX));
                restart.setMessage(getString(R.string.RestartAppToTakeEffect));
                restart.setPositiveButton(getString(R.string.OK), (__, ___) -> {
                    Activity source = origin.currentActivity();
                    // An older restart prompt must never kill a newer pending import.
                    if (source != null && !ApplicationLoader.mainInterfacePaused && activeLocalRestore == null
                            && localRestoreGeneration == origin.generation) {
                        try {
                            AppRestartHelper.triggerRebirth(source, new Intent(source, LaunchActivity.class));
                        } catch (Exception e) {
                            FileLog.e(e);
                        }
                    }
                });
                restart.show();
                return;
            }

            int message = failureMessage != 0 ? failureMessage : R.string.LocalConfigRestoreFailed;
            if (result == LocalRestoreResult.NO_COMPATIBLE) {
                message = R.string.CloudConfigNoSupportedSettings;
            } else if (result == LocalRestoreResult.STICKERS_FAILED) {
                message = R.string.LocalConfigRestoreStickersFailed;
            } else if (result == LocalRestoreResult.SETTINGS_RESTORED_STICKERS_FAILED) {
                message = R.string.LocalConfigRestorePartiallyCompleted;
            }
            if (origin.hidden) {
                Toast.makeText(activity, getString(message), Toast.LENGTH_LONG).show();
            } else {
                showLocalRestoreMessage(activity, message);
            }
        } catch (Exception e) {
            // The window token can disappear after the lifecycle check. The
            // operation has settled and the gate is already released.
            FileLog.e(e);
        }
    }

    private static void showLocalRestoreMessage(Activity activity, int message) {
        if (!isLocalRestoreActivityAlive(activity)) return;
        try {
            new AlertDialog.Builder(activity)
                    .setTitle(getString(R.string.ImportSettings))
                    .setMessage(getString(message))
                    .setPositiveButton(getString(R.string.OK), null)
                    .show();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static void importSettings(JsonObject configJson) throws JSONException {
        int acceptedEntries = importPreferenceSections(configJson);
        // Keep the existing void API for callers that submit a local restore.
        // This legacy signature can validate admission, but cannot await storage
        // without blocking; local UI uses importLocalSettings with completion.
        if (acceptedEntries > 0) PushListenerController.reconcilePushRegistration();
        int admitted = app.exteraless.utils.FaveStickersBackup.restore(
                configJson.get(app.exteraless.utils.FaveStickersBackup.KEY), ignored -> {});
        if (acceptedEntries == 0 && admitted == 0) {
            throw new JSONException(getString(R.string.CloudConfigNoSupportedSettings));
        }
    }

    public enum LocalRestoreResult {
        SUCCESS,
        NO_COMPATIBLE,
        STICKERS_FAILED,
        SETTINGS_RESTORED_STICKERS_FAILED
    }

    /**
     * Report a local restore only after admitted favorite-sticker storage tasks settle.
     * Preference-only outcomes are immediate on the calling thread; favorite outcomes
     * are delivered once by FaveStickersBackup on the main thread.
     */
    public static void importLocalSettings(JsonObject configJson, Consumer<LocalRestoreResult> completion) throws JSONException {
        if (completion == null) throw new IllegalArgumentException("Missing restore completion");
        final int acceptedEntries = importPreferenceSections(configJson);
        // Favorites do not affect push-registration settings. Reconcile only if
        // actual supported preferences were committed, before any async import.
        if (acceptedEntries > 0) PushListenerController.reconcilePushRegistration();
        int admitted = app.exteraless.utils.FaveStickersBackup.restore(
                configJson.get(app.exteraless.utils.FaveStickersBackup.KEY), saved -> {
                    if (Boolean.TRUE.equals(saved)) {
                        completion.accept(LocalRestoreResult.SUCCESS);
                    } else {
                        completion.accept(acceptedEntries > 0
                                ? LocalRestoreResult.SETTINGS_RESTORED_STICKERS_FAILED
                                : LocalRestoreResult.STICKERS_FAILED);
                    }
                });
        // The favorite-import callback is invoked only when at least one batch
        // was admitted; otherwise this synchronous branch is the sole result.
        if (admitted == 0) {
            completion.accept(acceptedEntries > 0 ? LocalRestoreResult.SUCCESS : LocalRestoreResult.NO_COMPATIBLE);
        }
    }

    @SuppressLint("ApplySharedPref")
    private static int importPreferenceSections(JsonObject configJson) throws JSONException {
        if (configJson == null) throw new JSONException("Invalid settings backup");
        Map<String, Integer> configTypes = new HashMap<>();
        try {
            configTypes.putAll(NekoConfig.getConfigTypes());
            configTypes.putAll(NaConfig.INSTANCE.getConfigTypes());
        } catch (Throwable ignore) {
        }
        try {
            configTypes.putAll(app.exteraless.OpenExteraConfig.getConfigTypes());
            configTypes.putAll(app.exteraless.chats.ChatsConfig.getConfigTypes());
            configTypes.putAll(app.exteraless.icons.IconPacksConfig.getConfigTypes());
            configTypes.putAll(app.exteraless.glyph.GlyphConfig.getConfigTypes());
            configTypes.putAll(app.exteraless.pillstack.PillStackConfig.getConfigTypes());
            configTypes.putAll(app.exteraless.utils.UtilsConfig.getConfigTypes());
            configTypes.putAll(app.exteraless.appearance.AppearanceConfig.getConfigTypes());
            configTypes.putAll(app.exteraless.general.GeneralConfig.getConfigTypes());
        } catch (Throwable ignore) {
        }
        String[] preservePrefixes = {
                AyuGhostPreferences.ghostReadExclusionPrefix,
                AyuGhostPreferences.ghostTypingExclusionPrefix,
                AyuSavePreferences.saveExclusionPrefix,
                LocalNameHelper.chatNameOverridePrefix,
                LocalNameHelper.userNameOverridePrefix,
                DialogConfig.customForumTabPrefix,
                LocalPeerColorHelper.KEY_PREFIX,
                LocalPremiumStatusHelper.KEY_PREFIX,
                BookmarksHelper.KEY_PREFIX
        };

        int acceptedEntries = 0;
        for (Map.Entry<String, JsonElement> element : configJson.entrySet()) {
            String spName = element.getKey();
            if (!SettingsBackupPolicy.allowsSection(spName, false) || !element.getValue().isJsonObject()) {
                continue;
            }
            SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences(spName, Activity.MODE_PRIVATE);
            SharedPreferences.Editor editor = preferences.edit();
            int acceptedInSection = 0;
            for (Map.Entry<String, JsonElement> config : ((JsonObject) element.getValue()).entrySet()) {
                String key = config.getKey();
                if (!SettingsBackupPolicy.allowsKey(spName, key, false)) continue;
                if ("nkmrcfg".equals(spName) && isDeviceSpecificPushKey(SettingsBackupPolicy.baseKey(key))) {
                    continue;
                }
                if (!config.getValue().isJsonPrimitive()) {
                    continue;
                }
                JsonPrimitive value = config.getValue().getAsJsonPrimitive();
                if (!isCompatibleRestoredValue(spName, key, value)) continue;
                if ("materialless_fonts".equals(spName)
                        && !isPortableFontEntry(element.getValue().getAsJsonObject(), key, value)) continue;
                if ("nkmrcfg".equals(spName)) {
                    boolean shouldSkip = true;
                    for (String prefix : preservePrefixes) {
                        if (key.startsWith(prefix)) {
                            shouldSkip = false;
                            break;
                        }
                    }
                    if (shouldSkip) {
                        String actualKey = key;
                        if (key.endsWith("_long")) {
                            actualKey = StringsKt.substringBeforeLast(key, "_long", key);
                        } else if (key.endsWith("_float")) {
                            actualKey = StringsKt.substringBeforeLast(key, "_float", key);
                        }
                        Integer type = configTypes.get(actualKey);
                        shouldSkip = type == null || !isCompatibleConfigValue(key, value, type);
                    }
                    if (shouldSkip) {
                        continue;
                    }
                }
                if (value.isBoolean()) {
                    editor.putBoolean(key, value.getAsBoolean());
                } else if (value.isNumber()) {
                    boolean isLong = false;
                    boolean isFloat = false;
                    if (key.endsWith("_long")) {
                        key = StringsKt.substringBeforeLast(key, "_long", key);
                        isLong = true;
                    } else if (key.endsWith("_float")) {
                        key = StringsKt.substringBeforeLast(key, "_float", key);
                        isFloat = true;
                    }
                    if (isLong) {
                        editor.putLong(key, value.getAsLong());
                    } else if (isFloat) {
                        editor.putFloat(key, value.getAsFloat());
                    } else {
                        editor.putInt(key, value.getAsInt());
                    }
                } else {
                    editor.putString(key, value.getAsString());
                }
                // A supported entry already equal to the current value is still a valid restore.
                acceptedInSection++;
            }
            if (acceptedInSection == 0) continue;
            if (!editor.commit()) throw new JSONException("Could not save settings");
            acceptedEntries += acceptedInSection;
        }
        return acceptedEntries;
    }

    private static boolean isCompatibleConfigValue(String key, JsonPrimitive value, int type) {
        if (key.equals(NaConfig.INSTANCE.getPushServiceType().getKey())) {
            return value.isNumber() && value.getAsInt() >= 0 && value.getAsInt() <= 3;
        }
        if (type == ConfigItem.configTypeBool || type == ConfigItem.configTypeBoolLinkInt) {
            return value.isBoolean();
        }
        if (type == ConfigItem.configTypeInt) {
            return value.isNumber() && !key.endsWith("_long") && !key.endsWith("_float");
        }
        if (type == ConfigItem.configTypeLong) {
            return value.isNumber() && key.endsWith("_long");
        }
        if (type == ConfigItem.configTypeFloat) {
            return value.isNumber() && key.endsWith("_float");
        }
        return value.isString();
    }

    public static void backupSettings(Context context, Theme.ResourcesProvider resourceProvider) {
        if (context == null) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(getString(R.string.BackupSettings));

        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(LinearLayout.VERTICAL);

        CheckBoxCell checkBoxCell = new CheckBoxCell(context, CheckBoxCell.TYPE_CHECK_BOX_DEFAULT, resourceProvider);
        checkBoxCell.setBackground(Theme.getSelectorDrawable(false));
        checkBoxCell.setText(getString(R.string.ExportSettingsIncludeApiKeys), "", true, false);
        checkBoxCell.setPadding(LocaleController.isRTL ? dp(16) : dp(8), 0, LocaleController.isRTL ? dp(8) : dp(16), 0);
        checkBoxCell.setChecked(true, false);
        checkBoxCell.setOnClickListener(v -> {
            CheckBoxCell cell = (CheckBoxCell) v;
            cell.setChecked(!cell.isChecked(), true);
        });
        linearLayout.addView(checkBoxCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));

        builder.setView(linearLayout);
        builder.setPositiveButton(getString(R.string.ExportTheme), (dialog, which) -> {
            boolean includeApiKeys = checkBoxCell.isChecked();
            try {
                File cacheFile = new File(AndroidUtilities.getCacheDir(), new Date() + ".nekox-settings.json");
                FileUtil.writeUtf8String(SettingsBackupHelper.backupSettingsJson(false, 4, includeApiKeys), cacheFile);
                ShareUtil.shareFile(context, cacheFile);
            } catch (Exception e) {
                AlertUtil.showSimpleAlert(context, e);
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        builder.show();
    }

    private static boolean isDeviceSpecificPushKey(String key) {
        return key.equals(NaConfig.INSTANCE.getPushServiceTypeUnifiedSimple().getKey())
                || key.equals(NaConfig.INSTANCE.getPushServiceTypeUnifiedWebPushPrivateKey().getKey())
                || key.equals(NaConfig.INSTANCE.getPushServiceTypeUnifiedWebPushPublicKey().getKey())
                || key.equals(NaConfig.INSTANCE.getPushServiceTypeUnifiedWebPushAuthSecret().getKey());
    }
}
