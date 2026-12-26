package tw.nekomimi.nekogram.helpers;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.LinearLayout;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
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
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.PushListenerController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import kotlin.text.StringsKt;
import tw.nekomimi.nekogram.DialogConfig;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import tw.nekomimi.nekogram.utils.AlertUtil;
import tw.nekomimi.nekogram.utils.FileUtil;
import tw.nekomimi.nekogram.utils.GsonUtil;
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

        JSONObject configJson = new JSONObject();

        if (isCloud) {
            exportCloudSettings(configJson, includeApiKeys);
        } else {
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
        }

        return configJson.toString(indentSpaces);
    }

    private static SharedPreferences preferences(String section) {
        return ApplicationLoader.applicationContext.getSharedPreferences(section, Context.MODE_PRIVATE);
    }

    private static void exportCloudSettings(JSONObject target, boolean includeApiKeys) throws JSONException {
        boolean hasSettings = false;
        for (String section : SettingsBackupPolicy.CLOUD_SECTIONS) {
            Map<String, ?> values = preferences(section).getAll();
            JSONObject result = new JSONObject();
            for (Map.Entry<String, ?> entry : values.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (validCloudValue(section, key, value, includeApiKeys)
                        && (!"materialless_fonts".equals(section) || validCloudFont(values.get("family"), key, value))) {
                    result.put(key, value);
                }
            }
            if (result.length() > 0) hasSettings = true;
            target.put(section, result);
        }
        // Never replace an existing remote backup with an empty set from a fresh install.
        if (!hasSettings) throw new JSONException("No portable settings to back up");
    }

    private static boolean validCloudValue(String section, String key, Object value, boolean includeApiKeys) {
        SettingsBackupPolicy.Kind kind = SettingsBackupPolicy.cloudKind(section, key, includeApiKeys);
        if (kind == null) return false;
        return switch (kind) {
            case BOOL -> value instanceof Boolean;
            case INT -> value instanceof Integer && SettingsBackupPolicy.validCloudInt(key, (Integer) value);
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
        applyCloudSettings(backup, includeApiKeys);
    }

    public static void importCloudSettings(JsonObject configJson) throws JSONException {
        applyCloudSettings(configJson, false);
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
    private static synchronized void applyCloudSettings(JsonObject backup, boolean includeApiKeys) throws JSONException {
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
        if (staged.isEmpty()) throw new JSONException("No portable settings in cloud backup");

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

    private static void exportPortableAppearance(JSONObject target) throws JSONException {
        Context context = ApplicationLoader.applicationContext;
        JSONObject features = new JSONObject();
        for (Map.Entry<String, ?> entry : context.getSharedPreferences("materialless_features", Context.MODE_PRIVATE).getAll().entrySet()) {
            if (SettingsBackupPolicy.allowsKey("materialless_features", entry.getKey(), false) && entry.getValue() instanceof Boolean) {
                features.put(entry.getKey(), entry.getValue());
            }
        }
        target.put("materialless_features", features);
        Map<String, ?> fonts = context.getSharedPreferences("materialless_fonts", Context.MODE_PRIVATE).getAll();
        Object family = fonts.get("family");
        if (family instanceof Integer && portableFont((Integer) family)) {
            JSONObject font = new JSONObject();
            font.put("family", family);
            String weightKey = "weight_" + family;
            Object weight = fonts.get(weightKey);
            if (weight instanceof Integer && (Integer) weight >= app.exteraless.appearance.InterfaceFonts.REGULAR
                    && (Integer) weight <= app.exteraless.appearance.InterfaceFonts.BOLD) {
                font.put(weightKey, weight);
            }
            target.put("materialless_fonts", font);
        }
        // Local font file names/paths and file payloads are intentionally never included.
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
                    if ("mainconfig".equals(section) && SettingsBackupPolicy.CHAT_BACKDROP.equals(key)) {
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

    private static void spToJSON(String sp, JSONObject object, Function<String, Boolean> filter, boolean includeApiKeys) throws JSONException {
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences(sp, Activity.MODE_PRIVATE);
        JSONObject jsonConfig = new JSONObject();
        for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            String key = entry.getKey();
            if ("nkmrcfg".equals(sp) && isDeviceSpecificPushKey(key)) {
                continue;
            }
            if (!includeApiKeys && (key.endsWith("Key") || key.contains("Token") || key.contains("AccountID"))) {
                continue;
            }
            if (filter != null && !filter.apply(key)) {
                continue;
            }
            if ("mainconfig".equals(sp) && SettingsBackupPolicy.CHAT_BACKDROP.equals(SettingsBackupPolicy.baseKey(key))
                    && !validCloudValue(sp, key, entry.getValue(), false)) {
                continue;
            }
            if (entry.getValue() instanceof Long) {
                key = key + "_long";
            } else if (entry.getValue() instanceof Float) {
                key = key + "_float";
            }
            jsonConfig.put(key, entry.getValue());
        }
        object.put(sp, jsonConfig);
    }

    public static void importSettings(Context context, File settingsFile) {
        AlertUtil.showConfirm(context,
                getString(R.string.ImportSettingsAlert),
                R.drawable.msg_photo_settings_solar,
                getString(R.string.Import),
                true,
                () -> importSettingsConfirmed(context, settingsFile));
    }

    public static void importSettingsConfirmed(Context context, File settingsFile) {
        try {
            JsonObject configJson = GsonUtil.toJsonObject(FileUtil.readUtf8String(settingsFile));
            importSettings(configJson);

            AlertDialog restart = new AlertDialog(context, 0);
            restart.setTitle(getString(R.string.NagramX));
            restart.setMessage(getString(R.string.RestartAppToTakeEffect));
            restart.setPositiveButton(getString(R.string.OK), (__, ___) -> AppRestartHelper.triggerRebirth(context, new Intent(context, LaunchActivity.class)));
            restart.show();
        } catch (Exception e) {
            AlertUtil.showSimpleAlert(context, e);
        }
    }

    @SuppressLint("ApplySharedPref")
    public static void importSettings(JsonObject configJson) throws JSONException {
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

        for (Map.Entry<String, JsonElement> element : configJson.entrySet()) {
            String spName = element.getKey();
            if (!SettingsBackupPolicy.allowsSection(spName, false) || !element.getValue().isJsonObject()) {
                continue;
            }
            SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences(spName, Activity.MODE_PRIVATE);
            SharedPreferences.Editor editor = preferences.edit();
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
            }
            if (!editor.commit()) throw new JSONException("Could not save settings");
        }
        app.exteraless.utils.FaveStickersBackup.restore(configJson.get(app.exteraless.utils.FaveStickersBackup.KEY));
        PushListenerController.reconcilePushRegistration();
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
