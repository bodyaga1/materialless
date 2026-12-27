package tw.nekomimi.nekogram.helpers;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.gson.JsonParser;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.PushListenerController;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class CloudSettingsRestoreHarness {
    private static final String GEMINI = "TranscribeProviderGeminiApiKey";

    private static class FakePrefs implements SharedPreferences {
        final Map<String, Object> memory = new HashMap<>();
        final Map<String, Object> disk = new HashMap<>();
        final ArrayDeque<Boolean> commitResults = new ArrayDeque<>();
        int writes;

        void seed(String key, Object value) {
            memory.put(key, value);
            disk.put(key, value);
        }

        public Map<String,?> getAll() { return new HashMap<>(memory); }
        public Editor edit() {
            return new Editor() {
                final Map<String,Object> change = new LinkedHashMap<>();
                public Editor putBoolean(String key, boolean value) { change.put(key, value); return this; }
                public Editor putInt(String key, int value) { change.put(key, value); return this; }
                public Editor putLong(String key, long value) { change.put(key, value); return this; }
                public Editor putFloat(String key, float value) { change.put(key, value); return this; }
                public Editor putString(String key, String value) { change.put(key, value); return this; }
                public Editor putStringSet(String key, Set<String> value) { change.put(key, value); return this; }
                public Editor remove(String key) { change.put(key, null); return this; }
                public boolean commit() {
                    writes++;
                    // Android updates the in-memory map before its disk commit.
                    change.forEach((key, value) -> {
                        if (value == null) memory.remove(key);
                        else memory.put(key, value);
                    });
                    if (!commitResults.isEmpty() && !commitResults.remove()) return false;
                    disk.clear();
                    disk.putAll(memory);
                    return true;
                }
            };
        }
    }

    private static class FakeContext extends Context {
        final Map<String, FakePrefs> prefs = new HashMap<>();
        public FakePrefs getSharedPreferences(String name, int mode) {
            return prefs.computeIfAbsent(name, unused -> new FakePrefs());
        }
    }

    private static FakeContext reset() {
        PushListenerController.reconciliations = 0;
        app.exteraless.utils.FaveStickersBackup.restores = 0;
        var context = new FakeContext();
        ApplicationLoader.applicationContext = context;
        return context;
    }

    // The fallback makes this harness runnable against the original implementation to verify regression.
    private static void restore(String json, boolean includeApiKeys) throws Exception {
        try {
            SettingsBackupHelper.class.getMethod("importCloudSettings", String.class, boolean.class)
                    .invoke(null, json, includeApiKeys);
        } catch (NoSuchMethodException oldImplementation) {
            SettingsBackupHelper.importCloudSettings(JsonParser.parseString(json).getAsJsonObject());
        } catch (InvocationTargetException problem) {
            throw (Exception) problem.getCause();
        }
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    private static JSONException expectFailure(String json) throws Exception {
        try {
            restore(json, false);
        } catch (JSONException expected) {
            return expected;
        }
        throw new AssertionError("restore accepted invalid JSON or a failed commit");
    }

    private static void checkPersistenceFailure(JSONException error, boolean incomplete) throws Exception {
        // Reflection keeps the regression runnable against the original helper.
        check("CloudRestoreException".equals(error.getClass().getSimpleName()), "persistence failure misclassified");
        check(error.getClass().getField("rollbackIncomplete").getBoolean(error) == incomplete,
                "rollback state misclassified");
    }

    private static void testChatBackdrop() throws Exception {
        var ctx = reset();
        var main = ctx.getSharedPreferences("mainconfig", 0);
        final String key = "materialless_chat_backdrop";
        main.seed("autoplayGifs", true);
        for (int preset = 0; preset <= 3; preset++) {
            main.seed(key, preset);
            for (boolean cloud : new boolean[]{false, true}) {
                JSONObject backup = new JSONObject(SettingsBackupHelper.backupSettingsJson(cloud, 0));
                check(backup.getJSONObject("mainconfig").getInt(key) == preset, "backdrop omitted or modified");
            }
        }
        restore("{\"mainconfig\":{\"" + key + "\":2}}", false);
        check(Integer.valueOf(2).equals(main.memory.get(key)), "cloud backdrop restore failed");
        SettingsBackupHelper.importSettings(JsonParser.parseString(
                "{\"mainconfig\":{\"" + key + "\":1}}"
        ).getAsJsonObject());
        check(Integer.valueOf(1).equals(main.memory.get(key)), "local backdrop restore failed");
        for (String invalid : new String[]{"-1", "4", "1.5", "true", "\"3\""}) {
            String backup = "{\"mainconfig\":{\"autoplayGifs\":false,\"" + key + "\":" + invalid + "}}";
            int writesBefore = main.writes;
            expectFailure(backup);
            check(main.writes == writesBefore && Boolean.TRUE.equals(main.memory.get("autoplayGifs"))
                    && Integer.valueOf(1).equals(main.memory.get(key)), "invalid cloud backdrop changed settings");
            SettingsBackupHelper.importSettings(JsonParser.parseString(backup).getAsJsonObject());
            check(Integer.valueOf(1).equals(main.memory.get(key)), "invalid local backdrop persisted");
            main.seed("autoplayGifs", true);
        }
        // A malformed stored value or encoded alias must not produce an invalid export.
        main.seed(key, 4L);
        main.seed(key + "_float", 2f);
        for (boolean cloud : new boolean[]{false, true}) {
            JSONObject exported = new JSONObject(SettingsBackupHelper.backupSettingsJson(cloud, 0)).getJSONObject("mainconfig");
            check(!exported.has(key) && !exported.has(key + "_long")
                    && !exported.has(key + "_float") && !exported.has(key + "_float_float"),
                    "invalid backdrop exported");
        }
    }

    public static void main(String[] args) throws Exception {
        testChatBackdrop();
        final String twoSections = """
                {"mainconfig":{"autoplayGifs":false,"autoplayVideo":false},
                 "nkmrcfg":{"DisableVibration":false,"NewLoginDesign":true}}
                """;
        var ctx = reset();
        var main = ctx.getSharedPreferences("mainconfig", 0);
        var neko = ctx.getSharedPreferences("nkmrcfg", 0);
        main.seed("autoplayGifs", true);
        neko.seed("DisableVibration", Set.of("old-wrong-type"));
        neko.seed("unrelated", "keep");
        Map<String, Object> originalMain = Map.copyOf(main.memory);
        Map<String, Object> originalNeko = Map.copyOf(neko.memory);
        neko.commitResults.add(false);
        JSONException error = expectFailure(twoSections);
        check(main.memory.equals(originalMain) && main.disk.equals(originalMain), "first committed section was not rolled back");
        check(neko.memory.equals(originalNeko) && neko.disk.equals(originalNeko), "failed section's in-memory mutation was not rolled back");
        checkPersistenceFailure(error, false);

        neko.commitResults.add(false);
        neko.commitResults.add(false);
        checkPersistenceFailure(expectFailure(twoSections), true);

        ctx = reset();
        try {
            SettingsBackupHelper.backupSettingsJson(true, 0);
            throw new AssertionError("an empty cloud upload would overwrite an earlier backup");
        } catch (JSONException expected) {
            check(expected.getMessage().contains("No portable settings"), "unexpected empty export error");
        }
        main = ctx.getSharedPreferences("mainconfig", 0);
        main.seed("autoplayGifs", true);
        for (String invalid : new String[]{
                "{\"mainconfig\":{\"autoplayGifs\":false},\"nkmrcfg\":{\"DisableVibration\":1}}",
                "{\"mainconfig\":{\"autoplayGifs\":false,\"autoplayGifs\":true}}",
                "{\"mainconfig\":{\"autoplayGifs\":false},\"mainconfig\":{}}",
                "{\"mainconfig\":{\"autoplayGifs\":false}} []", "[]",
                "{\"mainconfig\":{\"bubbleRadius\":12.5}}", "{\"mainconfig\":{\"fons_size\":200}}"
        }) {
            check(expectFailure(invalid).getClass() == JSONException.class, "invalid input not distinguished from persistence failure");
            check(main.writes == 0 && Boolean.TRUE.equals(main.memory.get("autoplayGifs")), "invalid input changed preferences");
        }

        check("CloudNoSupportedSettingsException".equals(expectFailure("{}").getClass().getSimpleName()),
                "valid backup with no portable settings should not be classified as corrupt");
        check(main.writes == 0 && Boolean.TRUE.equals(main.memory.get("autoplayGifs")),
                "empty backup changed preferences");

        neko = ctx.getSharedPreferences("nkmrcfg", 0);
        var fonts = ctx.getSharedPreferences("materialless_fonts", 0);
        var features = ctx.getSharedPreferences("materialless_features", 0);
        var ai = ctx.getSharedPreferences("aiConfig", 0);
        neko.seed(GEMINI, "Gemini_public_example-token");
        neko.seed("TranscribeProviderOpenAiApiKey", "dont-back-up");
        neko.seed("TranscribeProviderOpenAiApiBase", "https://example.invalid/");
        neko.seed("nax_bookmarks_7", "private");
        neko.seed("ghostMode", true);
        neko.seed("chatNameOverride_7", "contact");
        neko.seed("DisableVibration", true);
        main.seed("autoNightLocationLatitude3", 42L);
        main.seed("autoNightCityName", "somewhere");
        main.seed("directShareHash", "device");
        fonts.seed("family", 8);
        fonts.seed("weight_8", 2);
        fonts.seed("weight_9", 1);
        fonts.seed("custom_face", "/device/font.ttf");
        features.seed("header_surface", true);
        features.seed("dialogs_ghost_button", true);
        ai.seed("services", "private endpoints and API keys");
        var cloud = new JSONObject(SettingsBackupHelper.backupSettingsJson(true, 0));
        check(!cloud.has("aiConfig"), "exported arbitrary AI configuration");
        check(cloud.getJSONObject("nkmrcfg").length() == 1, "exported private nkmrcfg keys");
        check(cloud.getJSONObject("mainconfig").length() == 1, "exported location or device state");
        check(cloud.getJSONObject("materialless_fonts").length() == 2, "did not preserve only selected portable font");
        check(cloud.getJSONObject("materialless_features").length() == 1
                && cloud.getJSONObject("materialless_features").getBoolean("header_surface"), "visual flags not safely portable");
        var optedIn = new JSONObject(SettingsBackupHelper.backupSettingsJson(true, 0, true));
        check(optedIn.getJSONObject("nkmrcfg").length() == 2 && optedIn.getJSONObject("nkmrcfg").has(GEMINI),
                "exact fixed-endpoint key not handled by explicit consent");

        restore("""
                {"mainconfig":{"autoplayGifs":false,"autoNightLocationLatitude3_long":99},
                 "nkmrcfg":{"DisableVibration":false,"TranscribeProviderGeminiApiKey":"replacement",
                 "TranscribeProviderOpenAiApiKey":"other","ghostMode":false,"chatNameOverride_7":"different"},
                 "materialless_fonts":{"family":5,"weight_5":2,"custom_face":"discard"},
                 "materialless_features":{"header_surface":false,"dialogs_ghost_button":false},
                 "userconfig1":{"currentUser":"discard"},"aiConfig":{"services":"discard"}}
                """, false);
        check(Boolean.FALSE.equals(main.memory.get("autoplayGifs")) && Long.valueOf(42L).equals(main.memory.get("autoNightLocationLatitude3")),
                "allowed setting failed to restore or location overwritten");
        check("Gemini_public_example-token".equals(neko.memory.get(GEMINI))
                && "dont-back-up".equals(neko.memory.get("TranscribeProviderOpenAiApiKey"))
                && "contact".equals(neko.memory.get("chatNameOverride_7")) && Boolean.TRUE.equals(neko.memory.get("ghostMode")),
                "forbidden or unconsented cloud data restored");
        check(Integer.valueOf(8).equals(fonts.memory.get("family")) && !fonts.memory.containsKey("weight_5"), "restored a local font");
        check(Boolean.FALSE.equals(features.memory.get("header_surface")) && Boolean.TRUE.equals(features.memory.get("dialogs_ghost_button")),
                "feature section failed to preserve portable vs security boundary");
        check(!ctx.prefs.containsKey("userconfig1") && "private endpoints and API keys".equals(ai.memory.get("services"))
                && PushListenerController.reconciliations == 0 && app.exteraless.utils.FaveStickersBackup.restores == 0,
                "cloud restore touched account/AI/push/sticker state");
        restore("{\"nkmrcfg\":{\"" + GEMINI + "\":\"replacement-Key\"}}", true);
        check("replacement-Key".equals(neko.memory.get(GEMINI)), "consented credential restore failed");

        restore("{\"materialless_features\":{\"profile_avatar_position\":2}}", false);
        check(Integer.valueOf(2).equals(features.memory.get("profile_avatar_position")) &&
                Boolean.FALSE.equals(features.memory.get("centered_profile")), "new avatar position restores with old preference");
        check(new JSONObject(SettingsBackupHelper.backupSettingsJson(true, 0))
                .getJSONObject("materialless_features").getInt("profile_avatar_position") == 2, "avatar position is portable");
        restore("{\"materialless_features\":{\"centered_profile\":true}}", false);
        check(!features.memory.containsKey("profile_avatar_position") &&
                Boolean.TRUE.equals(features.memory.get("centered_profile")),
                "legacy centered backup was shadowed by newer position");
        expectFailure("{\"materialless_features\":{\"profile_avatar_position\":3}}");
        check(!features.memory.containsKey("profile_avatar_position") &&
                Boolean.TRUE.equals(features.memory.get("centered_profile")), "invalid avatar position changed data");

        var local = new JSONObject(SettingsBackupHelper.backupSettingsJson(false, 0));
        check(local.has("fave") && local.has("themeconfig") && local.has("aiConfig"), "local backup sections changed");
        check(local.getJSONObject("mainconfig").getLong("autoNightLocationLatitude3_long") == 42L, "local backup lost location");
        check(local.getJSONObject("nkmrcfg").has("nax_bookmarks_7"), "local backup lost per-peer state");
        SettingsBackupHelper.importSettings(JsonParser.parseString(
                "{\"nkmrcfg\":{\"chatNameOverride_7\":\"local\"},\"mainconfig\":{\"autoNightLocationLatitude3_long\":43}}"
        ).getAsJsonObject());
        check("local".equals(neko.memory.get("chatNameOverride_7")) && Long.valueOf(43L).equals(main.memory.get("autoNightLocationLatitude3"))
                && PushListenerController.reconciliations == 1, "local import contract changed");
    }
}
