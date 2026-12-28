import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

/** Synthetic settings restore fixture. Android, SQLite and real TL documents are not exercised. */
public class SettingsBackupRestoreFixture {
    static void yes(boolean condition, String why) { if (!condition) throw new AssertionError(why); }
    static void eq(Object actual, Object expected, String why) {
        if (!Objects.equals(actual, expected)) throw new AssertionError(why + ": expected " + expected + ", got " + actual);
    }
    static JsonObject obj(Object... pairs) {
        JsonObject object = new JsonObject();
        for (int i = 0; i < pairs.length; i += 2) {
            Object value = pairs[i + 1];
            String key = (String) pairs[i];
            if (value instanceof JsonElement) object.add(key, (JsonElement) value);
            else if (value instanceof Number) object.addProperty(key, (Number) value);
            else if (value instanceof Boolean) object.addProperty(key, (Boolean) value);
            else if (value instanceof String) object.addProperty(key, (String) value);
            else throw new AssertionError("Unsupported fixture input");
        }
        return object;
    }
    static SharedPreferences prefs(String section) {
        return ApplicationLoader.applicationContext.getSharedPreferences(section, Activity.MODE_PRIVATE);
    }
    static void expectCloudFailure(JsonObject cfg) throws Exception {
        try {
            SettingsBackupHelper.importCloudSettings(cfg);
            throw new AssertionError("wholly filtered cloud settings reported success");
        } catch (JSONException expected) { }
        eq(PushListenerController.calls, 0, "reconcile must not run on rejected cloud restore");
        eq(MediaDataController.dispatches, 0, "cloud restore cannot call local sticker restore");
        yes(!NekoConfig.unlimitedFavedStickers.Bool(), "cloud cannot enable local favorite mode");
    }
    static void allFiltered() throws Exception {
        prefs("mainconfig").data.put("bubbleRadius", 9);
        prefs("materialless_features").data.put("expressive_settings", true);
        expectCloudFailure(obj("materialless_onboarding", obj("completed", true),
                "mainconfig", obj("unknown", 0, "theme", "local-theme"),
                "nkmrcfg", obj("pluginsUnsafeMode", true),
                "materialless_fonts", obj("family", 6, "weight_6", 1),
                "materialless_features", obj("expressive_settings", 1),
                "aiConfig", obj(), "userconfing", obj("passcodeHash", "synthetic")));
        eq(prefs("mainconfig").data.get("bubbleRadius"), 9, "unchanged existing radius");
        eq(prefs("materialless_features").data.get("expressive_settings"), true, "unchanged existing feature");
        for (SharedPreferences p : ApplicationLoader.applicationContext.sections.values()) {
            eq(p.commits, 0, "no empty cloud editor commit");
        }
    }
    static void unchanged() throws Exception {
        prefs("mainconfig").data.put("bubbleRadius", 8);
        SettingsBackupHelper.importCloudSettings(obj("mainconfig", obj("bubbleRadius", 8),
                "materialless_features", obj("unsupported", true)));
        eq(prefs("mainconfig").data.get("bubbleRadius"), 8, "identical accepted value restored");
        eq(prefs("mainconfig").commits, 0, "valid unchanged cloud entry is accepted without redundant writes");
        eq(prefs("materialless_features").commits, 0, "skip empty cloud section");
        eq(PushListenerController.calls, 0, "exact cloud allowlist includes no push setting");
    }
    static void seedRanges() {
        SharedPreferences main = prefs("mainconfig"), neko = prefs("nkmrcfg");
        main.data.put("selectedAutoNightType", 1);
        main.data.put("autoNightDayStartTime", 100);
        main.data.put("autoNightDayEndTime", 700);
        main.data.put("autoNightBrighnessThreshold", 0.5f);
        main.data.put("bubbleRadius", 12);
        neko.data.put("OEAppearanceSectionRadius", 9);
    }
    static JsonObject invalidRanges(boolean mixValid) {
        JsonObject main = obj("selectedAutoNightType", 4, "autoNightDayStartTime", 1440,
                "autoNightDayEndTime", -1, "autoNightBrighnessThreshold_float", new BigDecimal("1.01"),
                "bubbleRadius", -1);
        if (mixValid) main.add("exteraless_chat_cards", new JsonPrimitive(true));
        return obj("mainconfig", main, "nkmrcfg", obj("OEAppearanceSectionRadius", 29));
    }
    static void assertSeededRanges() {
        SharedPreferences main = prefs("mainconfig"), neko = prefs("nkmrcfg");
        eq(main.data.get("selectedAutoNightType"), 1, "out-of-domain night mode leaves existing value");
        eq(main.data.get("autoNightDayStartTime"), 100, "out-of-domain day start leaves existing value");
        eq(main.data.get("autoNightDayEndTime"), 700, "out-of-domain day end leaves existing value");
        eq(main.data.get("autoNightBrighnessThreshold"), 0.5f, "out-of-domain brightness leaves existing value");
        eq(main.data.get("bubbleRadius"), 12, "out-of-domain bubble radius leaves existing value");
        eq(neko.data.get("OEAppearanceSectionRadius"), 9, "out-of-domain section radius leaves existing value");
    }
    static void mixedRanges() throws Exception {
        seedRanges();
        expectCloudFailure(invalidRanges(true));
        assertSeededRanges();
        yes(!prefs("mainconfig").data.containsKey("exteraless_chat_cards"), "invalid allowed value aborts safe sibling too");
        eq(prefs("mainconfig").commits, 0, "entire cloud batch validates before writes");
        eq(prefs("nkmrcfg").commits, 0, "invalid cloud batch does not commit any section");
    }
    static void bounds() throws Exception {
        for (boolean upper : new boolean[]{false, true}) {
            int bubble = upper ? 17 : 0, backdrop = upper ? 3 : 0;
            SettingsBackupHelper.importCloudSettings(obj("mainconfig", obj(
                    "bubbleRadius", bubble, "materialless_chat_backdrop", backdrop)));
            SharedPreferences main = prefs("mainconfig");
            eq(main.data.get("bubbleRadius"), bubble, "valid bubble radius endpoint");
            eq(main.data.get("materialless_chat_backdrop"), backdrop, "valid backdrop endpoint");
        }
        expectCloudFailure(obj("mainconfig", obj("bubbleRadius", 18)));
        expectCloudFailure(obj("mainconfig", obj("materialless_chat_backdrop", 4)));
        eq(prefs("mainconfig").data.get("bubbleRadius"), 17, "out-of-slider cloud radius rejected");
        eq(prefs("mainconfig").data.get("materialless_chat_backdrop"), 3, "invalid backdrop rejected");
        for (int shape : new int[]{0, 14, 30, 53}) {
            SettingsBackupHelper.importCloudSettings(obj("materialless_features", obj("profile_avatar_shape", shape)));
            eq(prefs("materialless_features").data.get("profile_avatar_shape"), shape, "cloud shape endpoint");
        }
        expectCloudFailure(obj("materialless_features", obj("profile_avatar_shape", 54)));
        expectCloudFailure(obj("materialless_features", obj("profile_avatar_shape", true)));
        eq(prefs("materialless_features").data.get("profile_avatar_shape"), 53, "bad cloud shape preserves chosen shape");
        SettingsBackupHelper.importCloudSettings(obj("materialless_features", obj(
                "profile_avatar_frame", 167772160, "profile_avatar_photo_crop", 8120600, "profile_avatar_palette", true)));
        eq(prefs("materialless_features").data.get("profile_avatar_frame"), 167772160, "cloud frame");
        eq(prefs("materialless_features").data.get("profile_avatar_photo_crop"), 8120600, "cloud crop");
        eq(prefs("materialless_features").data.get("profile_avatar_palette"), true, "cloud palette opt-in");
        expectCloudFailure(obj("materialless_features", obj("profile_avatar_frame", 0)));
        expectCloudFailure(obj("materialless_features", obj("profile_avatar_photo_crop", 8120601)));
        expectCloudFailure(obj("materialless_features", obj("profile_avatar_palette", 1)));
    }
    static void invalidRangeOnly() throws Exception {
        seedRanges();
        expectCloudFailure(invalidRanges(false));
        assertSeededRanges();
        eq(prefs("mainconfig").commits, 0, "all range-invalid section does not commit");
        eq(prefs("nkmrcfg").commits, 0, "all range-invalid section does not commit");
    }
    static void legacyPortable() throws Exception {
        SettingsBackupHelper.importCloudSettings(obj("mainconfig", obj("fontSize", 16,
                        "autoNightLocationLatitude3_long", -46000000000000000L, "lang_code", "en", "fons_size", 16),
                "nkmrcfg", obj("chatNameOverride_123", "synthetic", "OEAppearanceSectionRadius", 15),
                "materialless_features", obj("material_motion", true),
                "materialless_fonts", obj("family", 0, "weight_0", 2)));
        SharedPreferences main = prefs("mainconfig"), neko = prefs("nkmrcfg");
        eq(main.data.get("fons_size"), 16, "real cloud font size preserved");
        yes(!main.data.containsKey("fontSize"), "old non-effective font size ignored");
        yes(!main.data.containsKey("autoNightLocationLatitude3"), "legacy account location excluded");
        yes(!main.data.containsKey("lang_code"), "legacy language outside cloud allowlist");
        yes(!neko.data.containsKey("chatNameOverride_123"), "legacy account-scoped chat override excluded");
        yes(!neko.data.containsKey("OEAppearanceSectionRadius"), "legacy registry-only value not admitted");
        eq(prefs("materialless_features").data.get("material_motion"), true, "portable feature preserved");
        eq(prefs("materialless_fonts").data.get("weight_0"), 2, "portable font weight preserved");
        eq(PushListenerController.calls, 0, "cloud restore leaves push registry untouched");
    }
    static void strictWire() throws Exception {
        for (String wire : List.of(
                "{\"mainconfig\":{\"autoplayGifs\":true,\"autoplayGifs\":false}}",
                "{\"mainconfig\":{\"autoplayGifs\":true},\"mainconfig\":{}}",
                "{\"mainconfig\":{\"autoplayGifs\":true}} \"trailing\"",
                "{'mainconfig':{'autoplayGifs':true}}",
                "{\"mainconfig\":{\"bubbleRadius\":123456789012345678901234567890123}}",
                "{\"mainconfig\":{\"autoplayGifs\":[true]}}")) {
            try {
                SettingsBackupHelper.parseCloudSettings(wire, false);
                throw new AssertionError("invalid cloud input accepted: " + wire);
            } catch (JSONException expected) { }
        }
        JsonObject filtered = SettingsBackupHelper.parseCloudSettings(
                "{\"ignored\":[{}],\"mainconfig\":{\"ignored\":{},\"autoplayGifs\":true}}", false);
        yes(ApplicationLoader.applicationContext.sections.isEmpty(), "worker parse never accesses preferences");
        eq(filtered.keySet(), Set.of("mainconfig"), "unknown section ignored");
        eq(filtered.getAsJsonObject("mainconfig").keySet(), Set.of("autoplayGifs"), "unknown key ignored");
        SettingsBackupHelper.applyCloudSettings(filtered, false);
        eq(prefs("mainconfig").data.get("autoplayGifs"), true, "strict decode, then explicit apply");
    }
    static void cloudCredentialConsent() throws Exception {
        String wire = "{\"mainconfig\":{\"autoplayGifs\":true},\"nkmrcfg\":{"
                + "\"TranscribeProviderGeminiApiKey\":\"synthetic-key\",\"TranscribeProviderOpenAiApiKey\":\"ignored\"}}";
        JsonObject without = SettingsBackupHelper.parseCloudSettings(wire, false);
        yes(!without.getAsJsonObject("nkmrcfg").has("TranscribeProviderGeminiApiKey"), "no opt-in at parse");
        JsonObject with = SettingsBackupHelper.parseCloudSettings(wire, true);
        SettingsBackupHelper.applyCloudSettings(with, false);
        yes(!prefs("nkmrcfg").data.containsKey("TranscribeProviderGeminiApiKey"), "opt-out rechecked at apply");
        SettingsBackupHelper.applyCloudSettings(with, true);
        eq(prefs("nkmrcfg").data.get("TranscribeProviderGeminiApiKey"), "synthetic-key", "explicit opt-in permits fixed endpoint credential");
        yes(!prefs("nkmrcfg").data.containsKey("TranscribeProviderOpenAiApiKey"), "custom endpoint credential always excluded");
    }
    static void cloudRollback(boolean concurrentWriter) throws Exception {
        SharedPreferences main = prefs("mainconfig"), features = prefs("materialless_features");
        main.data.put("bubbleRadius", 9);
        features.data.put("material_motion", false);
        features.failedDiskWrites = 1;
        if (concurrentWriter) {
            // Distinguish the concurrent writer's value from both the original and the attempted value.
            features.data.put("plate_style", 0);
            features.onFailedDiskWrite = () -> features.data.put("plate_style", 2);
        }
        JsonObject changes = obj("material_motion", true);
        if (concurrentWriter) changes.addProperty("plate_style", 1);
        try {
            SettingsBackupHelper.importCloudSettings(obj("mainconfig", obj("bubbleRadius", 14, "autoplayGifs", true),
                    "materialless_features", changes));
            throw new AssertionError("cloud storage failure reported success");
        } catch (SettingsBackupHelper.CloudRestoreException expected) {
            eq(expected.rollbackIncomplete, concurrentWriter, "transaction reports partial rollback accurately");
        }
        eq(main.data.get("bubbleRadius"), 9, "earlier committed section rolled back");
        yes(!main.data.containsKey("autoplayGifs"), "newly inserted key removed by rollback");
        eq(features.data.get("material_motion"), false, "failed commit had mutated memory, then rolled back");
        eq(main.disk, main.data, "earlier section rollback was persisted");
        eq(features.disk, features.data, "failed section rollback was persisted");
        if (concurrentWriter) eq(features.data.get("plate_style"), 2, "rollback preserves concurrent writer");
        eq(PushListenerController.calls, 0, "cloud failure leaves push registry untouched");
    }
    static void localCompatibility() throws Exception {
        // Real historical local values remain accepted, regardless of cloud-only
        // bounds. Unsupported fields may not overwrite existing preferences.
        JsonObject cfg = invalidRanges(false);
        JsonObject mainConfig = cfg.get("mainconfig").getAsJsonObject();
        mainConfig.add("autoNightLocationLatitude3_long", new JsonPrimitive(-46000000000000000L));
        mainConfig.add("lang_code", new JsonPrimitive("en"));
        cfg.add("themeconfig", obj("color", 42));
        cfg.add("materialless_features", obj("unsupported", true));
        JsonObject fave = obj("101", favoritePayload(23));
        cfg.add(app.exteraless.utils.FaveStickersBackup.KEY, fave);
        List<String> result = beginLocal(cfg);
        MediaDataController.complete(0, true);
        AndroidUtilities.drainUi();
        eq(result, List.of("SUCCESS"), "legacy values and favorites complete successfully");
        SharedPreferences main = prefs("mainconfig");
        eq(main.data.get("bubbleRadius"), -1, "legacy local radius behavior unchanged");
        eq(main.data.get("selectedAutoNightType"), 4, "legacy local enum behavior unchanged");
        eq(main.data.get("autoNightDayStartTime"), 1440, "legacy local day start behavior unchanged");
        eq(main.data.get("autoNightDayEndTime"), -1, "legacy local day end behavior unchanged");
        eq(main.data.get("autoNightBrighnessThreshold"), 1.01f, "legacy local brightness behavior unchanged");
        eq(main.data.get("autoNightLocationLatitude3"), -46000000000000000L, "legacy local long suffix preserved");
        eq(main.data.get("lang_code"), "en", "legacy local string preserved");
        eq(prefs("nkmrcfg").data.get("OEAppearanceSectionRadius"), 29, "legacy local section radius behavior unchanged");
        eq(prefs("themeconfig").data.get("color"), 42, "local theme restored");
        eq(prefs("materialless_features").commits, 0, "unsupported local section does not write");
        eq(MediaDataController.acceptedIds.get(0), Set.of(23L), "local favorite backup still restored");
        eq(PushListenerController.calls, 1, "local restore reconciles");
    }
    static final String FAVE = app.exteraless.utils.FaveStickersBackup.KEY;
    static String favoritePayload(long... ids) {
        // Independent, little-endian fixture matching the tiny document stub.
        java.nio.ByteBuffer bytes = java.nio.ByteBuffer.allocate(4 + ids.length * 12)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(ids.length);
        for (long id : ids) bytes.putInt(10).putLong(id);
        return java.util.Base64.getEncoder().encodeToString(bytes.array());
    }
    static List<String> beginLocal(JsonObject cfg) throws Exception {
        List<String> results = new ArrayList<>();
        SettingsBackupHelper.importLocalSettings(cfg, result -> results.add(result.name()));
        AndroidUtilities.drainUi();
        return results;
    }
    static void expectLocalFailure(JsonObject cfg) throws Exception {
        int reconciles = PushListenerController.calls;
        int dispatches = MediaDataController.dispatches;
        boolean enabled = NekoConfig.unlimitedFavedStickers.Bool();
        eq(beginLocal(cfg), List.of("NO_COMPATIBLE"), "wholly unsupported local backup must be rejected");
        eq(PushListenerController.calls, reconciles, "reconcile must not run on rejected local restore");
        eq(MediaDataController.dispatches, dispatches, "no sticker dispatch on rejected local restore");
        eq(NekoConfig.unlimitedFavedStickers.Bool(), enabled, "rejected local restore must not enable favorite mode");
        for (SharedPreferences p : ApplicationLoader.applicationContext.sections.values()) {
            eq(p.commits, 0, "no preference writes on wholly unsupported local backup");
        }
    }
    static void localAllFiltered() throws Exception {
        prefs("mainconfig").data.put("bubbleRadius", 7);
        prefs("materialless_features").data.put("material_motion", true);
        expectLocalFailure(obj());
        expectLocalFailure(obj("mainconfig", obj("unknown", 0, "bubbleRadius", "bad type"),
                "materialless_features", obj("material_motion", 1), "aiConfig", obj(),
                "nkmrcfg", obj("plugin_enabled_example", true)));
        eq(prefs("mainconfig").data.get("bubbleRadius"), 7, "existing radius retained");
        eq(prefs("materialless_features").data.get("material_motion"), true, "existing feature retained");
    }
    static void localUnchanged() throws Exception {
        prefs("mainconfig").data.put("bubbleRadius", 8);
        eq(beginLocal(obj("mainconfig", obj("bubbleRadius", 8), "themeconfig", obj())), List.of("SUCCESS"), "unchanged restore accepted");
        eq(prefs("mainconfig").data.get("bubbleRadius"), 8, "identical local value is a supported restore");
        eq(prefs("mainconfig").commits, 1, "same-value restore commits available setting");
        eq(prefs("themeconfig").commits, 0, "empty local section is not a write");
        eq(PushListenerController.calls, 1, "same-value restore reconciles");
    }
    static void localAvatarShape() throws Exception {
        eq(beginLocal(obj("materialless_features", obj("profile_avatar_shape", 53))), List.of("SUCCESS"), "restore valid local shape");
        eq(prefs("materialless_features").data.get("profile_avatar_shape"), 53, "local shape stored as an integer");
        int commits = prefs("materialless_features").commits;
        for (Object invalid : new Object[]{-1, 54, 4, 20, "14", true, new BigDecimal("2.5")}) {
            eq(beginLocal(obj("materialless_features", obj("profile_avatar_shape", invalid))),
                    List.of("NO_COMPATIBLE"), "reject invalid local shape " + invalid);
        }
        eq(prefs("materialless_features").commits, commits, "invalid shape does not commit");
        eq(prefs("materialless_features").data.get("profile_avatar_shape"), 53, "invalid local shape preserves chosen shape");
        eq(beginLocal(obj("materialless_features", obj("profile_avatar_frame", 167772160,
                "profile_avatar_photo_crop", 20200, "profile_avatar_palette", true))), List.of("SUCCESS"), "restore valid local appearance");
        eq(prefs("materialless_features").data.get("profile_avatar_frame"), 167772160, "local frame");
        eq(prefs("materialless_features").data.get("profile_avatar_photo_crop"), 20200, "local crop");
        eq(prefs("materialless_features").data.get("profile_avatar_palette"), true, "local palette");
        eq(beginLocal(obj("materialless_features", obj("profile_avatar_frame", 0,
                "profile_avatar_photo_crop", 8120601, "profile_avatar_palette", 1))), List.of("NO_COMPATIBLE"), "reject malformed local appearance");

    }
    static void localMixed() throws Exception {
        prefs("mainconfig").data.put("bubbleRadius", 7);
        prefs("mainconfig").data.put("lang_code", "ru");
        eq(beginLocal(obj("mainconfig", obj("bubbleRadius", "bad type", "lang_code", "en"),
                "nkmrcfg", obj("pluginsFake", true), FAVE, obj("101", favoritePayload()))), List.of("SUCCESS"),
                "valid preferences suffice despite empty favorites");
        eq(prefs("mainconfig").data.get("lang_code"), "en", "valid local setting applied");
        eq(prefs("mainconfig").data.get("bubbleRadius"), 7, "invalid sibling skipped");
        eq(prefs("nkmrcfg").commits, 0, "wholly filtered sibling section does not commit");
        eq(MediaDataController.dispatches, 0, "empty sticker list is not restored");
        yes(!NekoConfig.unlimitedFavedStickers.Bool(), "invalid favorites do not enable mode");
        eq(PushListenerController.calls, 1, "valid preferences suffice despite empty favorites");
    }
    static void localStickersOnly() throws Exception {
        JsonObject cfg = obj(FAVE, obj("101", favoritePayload(19, 20), "303", favoritePayload(90), "404", favoritePayload(91)));
        List<String> result = beginLocal(cfg);
        eq(result, List.of(), "favorites-only does not report success before persistence completes");
        eq(MediaDataController.pending.size(), 1, "one eligible favorites batch pending");
        MediaDataController.complete(0, true);
        AndroidUtilities.drainUi();
        eq(result, List.of("SUCCESS"), "favorites-only success after persistence completes");
        eq(MediaDataController.acceptedIds.get(0), Set.of(19L, 20L), "matching active account receives both favorites");
        yes(MediaDataController.acceptedIds.get(2).isEmpty(), "inactive account is not restored");
        eq(MediaDataController.dispatches, 1, "one eligible account dispatched");
        yes(NekoConfig.unlimitedFavedStickers.Bool(), "valid favorites-only enables local mode");
        eq(PushListenerController.calls, 0, "favorites-only does not reconcile push settings");
        // Existing favorites are merged by the real downstream API. Submitting
        // a valid list twice is accepted even when it adds no new documents.
        List<String> second = beginLocal(cfg);
        eq(second, List.of(), "duplicate favorites still await backend confirmation");
        MediaDataController.complete(0, true);
        AndroidUtilities.drainUi();
        eq(second, List.of("SUCCESS"), "duplicate favorite restore accepted");
        eq(MediaDataController.acceptedIds.get(0), Set.of(19L, 20L), "repeated restore preserves unique favorites");
        eq(MediaDataController.dispatches, 2, "same-value favorites accepted");
        eq(PushListenerController.calls, 0, "repeated favorites-only still needs no push reconcile");
    }
    static void localInvalidStickers() throws Exception {
        expectLocalFailure(obj(FAVE, "not a sticker section"));
        expectLocalFailure(obj(FAVE, obj()));
        expectLocalFailure(obj(FAVE, obj("101", favoritePayload())));
        expectLocalFailure(obj(FAVE, obj("101", obj("ignored", true))));
        expectLocalFailure(obj(FAVE, obj("101", "")));
        expectLocalFailure(obj(FAVE, obj("303", favoritePayload(30), "404", favoritePayload(40))));
    }
    static void localStickersAndFiltered() throws Exception {
        List<String> result = beginLocal(obj("mainconfig", obj("unknown", 0), "materialless_features", obj(),
                FAVE, obj("101", favoritePayload(), "202", favoritePayload(42))));
        eq(result, List.of(), "valid favorites still pending");
        MediaDataController.complete(1, true);
        AndroidUtilities.drainUi();
        eq(result, List.of("SUCCESS"), "valid second-account favorites accepted");
        eq(prefs("mainconfig").commits, 0, "unknown preferences not written");
        eq(prefs("materialless_features").commits, 0, "empty preferences not written");
        eq(MediaDataController.acceptedIds.get(1), Set.of(42L), "a valid second account still receives favorites");
        eq(MediaDataController.dispatches, 1, "only the valid account is dispatched");
        eq(PushListenerController.calls, 0, "filtered preference sections do not reconcile");
    }
    static void localStickersFailure() throws Exception {
        List<String> result = beginLocal(obj(FAVE, obj("101", favoritePayload(10), "202", favoritePayload(20))));
        eq(result, List.of(), "two eligible batches initially pending");
        eq(MediaDataController.pending.size(), 2, "both active matching accounts accepted");
        MediaDataController.complete(1, false);
        AndroidUtilities.drainUi();
        eq(result, List.of(), "failure of one account awaits other account");
        MediaDataController.complete(0, true);
        AndroidUtilities.drainUi();
        eq(result, List.of("STICKERS_FAILED"), "one failed sticker account must prevent success");
        eq(MediaDataController.acceptedIds.get(0), Set.of(10L), "successful account remains saved");
        yes(MediaDataController.acceptedIds.get(1).isEmpty(), "failed account not recorded as saved");
        eq(PushListenerController.calls, 0, "sticker-only failure does not reconcile push settings");
    }
    static void localStickersRelogSameUid() throws Exception {
        List<String> result = beginLocal(obj(FAVE, obj("101", favoritePayload(10), "202", favoritePayload(20))));
        eq(result, List.of(), "both eligible account batches pending");
        MediaDataController.complete(0, true);
        AndroidUtilities.drainUi();
        eq(result, List.of(), "first completed account still awaits the second");
        eq(MediaDataController.acceptedIds.get(0), Set.of(10L), "first account initially persisted");
        MediaDataController.getInstance(0).cleanup();
        eq(UserConfig.getInstance(0).getClientUserId(), 101L, "same UID is signed in again after storage cleanup");
        MediaDataController.complete(1, true);
        AndroidUtilities.drainUi();
        eq(result, List.of("STICKERS_FAILED"), "same UID cleanup invalidates an earlier completed batch before aggregate success");
        yes(MediaDataController.acceptedIds.get(0).isEmpty(), "first account was cleaned before aggregate completion");
        eq(MediaDataController.acceptedIds.get(1), Set.of(20L), "second account persisted independently");
        eq(PushListenerController.calls, 0, "sticker-only same UID relog needs no push reconcile");
    }
    static void localStickerEnableFailure() throws Exception {
        prefs("nkmrcfg").commitSucceeds = false;
        List<String> result = beginLocal(obj(FAVE, obj("101", favoritePayload(10))));
        eq(result, List.of("STICKERS_FAILED"), "favorites cannot succeed if mode preference fails to save");
        eq(MediaDataController.dispatches, 0, "no sticker writes after mode preference fails");
        yes(!NekoConfig.unlimitedFavedStickers.Bool(), "failed mode save not reflected in cached setting");
        eq(PushListenerController.calls, 0, "failed favorite enable needs no push reconcile");
    }
    static void localPartialFailure() throws Exception {
        List<String> result = beginLocal(obj("mainconfig", obj("bubbleRadius", 9), FAVE, obj("101", favoritePayload(10))));
        eq(result, List.of(), "valid preferences do not conceal pending sticker persistence");
        MediaDataController.complete(0, false);
        AndroidUtilities.drainUi();
        eq(result, List.of("SETTINGS_RESTORED_STICKERS_FAILED"), "partially restored result is accurate");
        eq(prefs("mainconfig").data.get("bubbleRadius"), 9, "saved settings are not rolled back after sticker failure");
        eq(PushListenerController.calls, 1, "accepted settings reconcile once despite sticker failure");
    }
    static void localLegacyEntry() throws Exception {
        try {
            SettingsBackupHelper.importSettings(obj("mainconfig", obj("unknown", 0)));
            throw new AssertionError("legacy void import accepted wholly unsupported backup");
        } catch (JSONException expected) {
            eq(expected.getMessage(), SettingsBackupHelper.getString(R.string.CloudConfigNoSupportedSettings), "legacy no-compatible result is localized");
        }
        eq(PushListenerController.calls, 0, "legacy rejected import does not reconcile");
        eq(prefs("mainconfig").commits, 0, "legacy rejected import does not write");
        SettingsBackupHelper.importSettings(obj("mainconfig", obj("bubbleRadius", 19)));
        eq(prefs("mainconfig").data.get("bubbleRadius"), 19, "legacy valid local format remains accepted");
        eq(PushListenerController.calls, 1, "legacy accepted preferences reconcile");
        SettingsBackupHelper.importSettings(obj(FAVE, obj("101", favoritePayload(21))));
        AndroidUtilities.drainUi();
        MediaDataController.complete(0, true);
        AndroidUtilities.drainUi();
        eq(MediaDataController.acceptedIds.get(0), Set.of(21L), "legacy favorites-only still dispatches valid entries");
        eq(PushListenerController.calls, 1, "legacy favorites-only does not reconcile push");
    }
    static void cloudStickersOnly() throws Exception {
        try {
            SettingsBackupHelper.importCloudSettings(obj(FAVE, obj("101", favoritePayload(77))));
            throw new AssertionError("cloud favorites-only backup has no supported settings");
        } catch (SettingsBackupHelper.CloudNoSupportedSettingsException expected) {
            eq(expected.getMessage(), SettingsBackupHelper.getString(R.string.CloudConfigNoSupportedSettings),
                    "unsupported-only backup is not labeled damaged");
        }
        SettingsBackupHelper.importCloudSettings(obj("mainconfig", obj("bubbleRadius", 7), FAVE, obj("101", favoritePayload(77))));
        eq(MediaDataController.dispatches, 0, "cloud does not import favorites even with valid settings");
        yes(!NekoConfig.unlimitedFavedStickers.Bool(), "cloud does not enable favorite mode");
        eq(PushListenerController.calls, 0, "cloud leaves push registry untouched");
    }
    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "all-filtered": allFiltered(); break;
            case "unchanged": unchanged(); break;
            case "mixed-ranges": mixedRanges(); break;
            case "range-bounds": bounds(); break;
            case "invalid-range-only": invalidRangeOnly(); break;
            case "legacy-portable": legacyPortable(); break;
            case "strict-wire": strictWire(); break;
            case "cloud-credential-consent": cloudCredentialConsent(); break;
            case "cloud-rollback": cloudRollback(false); break;
            case "cloud-rollback-concurrent": cloudRollback(true); break;
            case "local-compatibility": localCompatibility(); break;
            case "local-all-filtered": localAllFiltered(); break;
            case "local-unchanged": localUnchanged(); break;
            case "local-mixed": localMixed(); break;
            case "local-avatar-shape": localAvatarShape(); break;
            case "local-stickers-only": localStickersOnly(); break;
            case "local-invalid-stickers": localInvalidStickers(); break;
            case "local-stickers-and-filtered": localStickersAndFiltered(); break;
            case "local-stickers-failure": localStickersFailure(); break;
            case "local-partial-failure": localPartialFailure(); break;
            case "local-sticker-enable-failure": localStickerEnableFailure(); break;
            case "local-stickers-relog-same-uid": localStickersRelogSameUid(); break;
            case "local-legacy-entry": localLegacyEntry(); break;
            case "cloud-stickers-only": cloudStickersOnly(); break;
            default: throw new AssertionError(args[0]);
        }
    }
}

class JSONException extends Exception { JSONException(String message) { super(message); } }
class Context { static final int MODE_PRIVATE = 0; }
class Activity extends Context {}
class ApplicationLoader { static final AppContext applicationContext = new AppContext(); }
class AppContext {
    final Map<String, SharedPreferences> sections = new HashMap<>();
    SharedPreferences getSharedPreferences(String name, int mode) { return sections.computeIfAbsent(name, k -> new SharedPreferences()); }
}
class SharedPreferences {
    final Map<String, Object> data = new HashMap<>();
    final Map<String, Object> disk = new HashMap<>();
    int commits, failedDiskWrites;
    boolean commitSucceeds = true;
    Runnable onFailedDiskWrite;
    Map<String, ?> getAll() { return new HashMap<>(data); }
    Editor edit() { return new Editor(this); }
    static class Editor {
        final SharedPreferences owner;
        final Map<String, Object> pending = new HashMap<>();
        Editor(SharedPreferences owner) { this.owner = owner; }
        Editor putBoolean(String key, boolean value) { pending.put(key, value); return this; }
        Editor putInt(String key, int value) { pending.put(key, value); return this; }
        Editor putLong(String key, long value) { pending.put(key, value); return this; }
        Editor putFloat(String key, float value) { pending.put(key, value); return this; }
        Editor putString(String key, String value) { pending.put(key, value); return this; }
        Editor remove(String key) { pending.put(key, null); return this; }
        Editor putStringSet(String key, Set<String> value) { pending.put(key, new HashSet<>(value)); return this; }
        boolean commit() {
            owner.commits++;
            if (!owner.commitSucceeds) return false;
            pending.forEach((key, value) -> {
                if (value == null) owner.data.remove(key);
                else owner.data.put(key, value);
            });
            if (owner.failedDiskWrites > 0) {
                owner.failedDiskWrites--;
                if (owner.onFailedDiskWrite != null) owner.onFailedDiskWrite.run();
                return false;
            }
            owner.disk.clear();
            owner.disk.putAll(owner.data);
            return true;
        }
    }
}
class PushListenerController { static int calls; static void reconcilePushRegistration() { calls++; } }
class ConfigItem {
    static final int configTypeBool = 1, configTypeBoolLinkInt = 2, configTypeInt = 3, configTypeLong = 4, configTypeFloat = 5;
    final String key;
    ConfigItem(String key) { this.key = key; }
    String getKey() { return key; }
    private boolean bool;
    boolean Bool() { return bool; }
    void setConfigBool(boolean value) { bool = value; }
    void changed(Object value) { bool = (Boolean) value; }
}
class NekoConfig {
    static final ConfigItem unlimitedFavedStickers = new ConfigItem("UnlimitedFavoredStickers");
    static final Object sync = new Object();
    static SharedPreferences getPreferences() { return SettingsBackupRestoreFixture.prefs("nkmrcfg"); }
    static Map<String, Integer> getConfigTypes() { return Map.of("UnlimitedFavoredStickers", ConfigItem.configTypeBool); }
}
class NaConfig {
    static final NaConfig INSTANCE = new NaConfig();
    Map<String, Integer> getConfigTypes() { return Map.of("PushServiceType", ConfigItem.configTypeInt); }
    ConfigItem getPushServiceType() { return new ConfigItem("PushServiceType"); }
    ConfigItem getPushServiceTypeUnifiedSimple() { return new ConfigItem("PushServiceTypeUnifiedSimple"); }
    ConfigItem getPushServiceTypeUnifiedWebPushPrivateKey() { return new ConfigItem("PushServiceTypeUnifiedWebPushPrivateKey"); }
    ConfigItem getPushServiceTypeUnifiedWebPushPublicKey() { return new ConfigItem("PushServiceTypeUnifiedWebPushPublicKey"); }
    ConfigItem getPushServiceTypeUnifiedWebPushAuthSecret() { return new ConfigItem("PushServiceTypeUnifiedWebPushAuthSecret"); }
}
class app { static class exteraless {
    static class OpenExteraConfig extends EmptyRegistry {}
    static class chats { static class ChatsConfig extends EmptyRegistry {} }
    static class icons { static class IconPacksConfig extends EmptyRegistry {} }
    static class glyph { static class GlyphConfig extends EmptyRegistry {} }
    static class pillstack { static class PillStackConfig extends EmptyRegistry {} }
    static class general { static class GeneralConfig extends EmptyRegistry {} }
    static class appearance {
        static class AppearanceConfig { static Map<String,Integer> getConfigTypes() { return Map.of("OEAppearanceSectionRadius", ConfigItem.configTypeInt); } }
        // Production InterfaceFonts uses these IDs; bundled max is immaterial to
        // the tests, which check the default and a local-only slot.
        static class InterfaceFonts { static final int CUSTOM = 5, LAST_CUSTOM = 7, LAST_FAMILY = 18, REGULAR = 0, BOLD = 2; }
    }
    static class utils {
        static class UtilsConfig extends EmptyRegistry {}
        static class FaveStickersBackup {
            // PRODUCTION_STICKER_RESTORE
        }
    }
} }
class EmptyRegistry { static Map<String,Integer> getConfigTypes() { return Map.of(); } }
class AyuGhostPreferences { static final String ghostReadExclusionPrefix = "ghostModeReadExclusion_", ghostTypingExclusionPrefix = "ghostModeTypingExclusion_"; }
class AyuSavePreferences { static final String saveExclusionPrefix = "saveDeletedExclusion_"; }
class LocalNameHelper { static final String chatNameOverridePrefix = "chatNameOverride_", userNameOverridePrefix = "userNameOverride_"; }
class DialogConfig { static final String customForumTabPrefix = "customForumTabs_"; }
class LocalPeerColorHelper { static final String KEY_PREFIX = "useLocalQuoteColorData_"; }
class LocalPremiumStatusHelper { static final String KEY_PREFIX = "useLocalEmojiStatusData_"; }
class BookmarksHelper { static final String KEY_PREFIX = "nax_bookmarks_"; }
class StringsKt {
    static String substringBeforeLast(String value, String delimiter, String missing) {
        int last = value.lastIndexOf(delimiter);
        return last < 0 ? missing : value.substring(0, last);
    }
}

// Only the Android/account and document adapters are fakes. The favorite
// backup's production framing decoder consumes this independent fixture.
class UserConfig {
    static final int MAX_ACCOUNT_COUNT = 3;
    private static final UserConfig[] ALL = {new UserConfig(101, true), new UserConfig(202, true), new UserConfig(303, false)};
    final long id;
    final boolean active;
    UserConfig(long id, boolean active) { this.id = id; this.active = active; }
    static UserConfig getInstance(int slot) { return ALL[slot]; }
    long getClientUserId() { return active ? id : 0; }
    boolean isClientActivated() { return active; }
}
class AndroidUtilities {
    static final Deque<Runnable> ui = new ArrayDeque<>();
    static void runOnUIThread(Runnable task) { ui.add(task); }
    static void drainUi() { while (!ui.isEmpty()) ui.removeFirst().run(); }
}
class MediaDataController {
    static int dispatches;
    static final List<Set<Long>> acceptedIds = List.of(new HashSet<>(), new HashSet<>(), new HashSet<>());
    record Batch(int slot, long expectedUserId, long generation, ArrayList<TLRPC.Document> documents, Consumer<Boolean> completion) {}
    static final List<Batch> pending = new ArrayList<>();
    private static final MediaDataController[] ALL = {new MediaDataController(0), new MediaDataController(1), new MediaDataController(2)};
    private final int slot;
    private long generation;
    MediaDataController(int slot) { this.slot = slot; }
    static MediaDataController getInstance(int slot) { return ALL[slot]; }
    long getFaveStickerImportGeneration() { return generation; }
    boolean isFaveStickerImportCurrent(long expectedUserId, long expectedGeneration) {
        return expectedUserId != 0 && generation == expectedGeneration && UserConfig.getInstance(slot).getClientUserId() == expectedUserId;
    }
    void cleanup() { generation++; acceptedIds.get(slot).clear(); }
    void importFaveStickers(ArrayList<TLRPC.Document> documents) {
        importFaveStickers(documents, UserConfig.getInstance(slot).getClientUserId(), generation, null);
    }
    void importFaveStickers(ArrayList<TLRPC.Document> documents, long expectedUserId, Consumer<Boolean> completion) {
        importFaveStickers(documents, expectedUserId, generation, completion);
    }
    void importFaveStickers(ArrayList<TLRPC.Document> documents, long expectedUserId, long expectedGeneration, Consumer<Boolean> completion) {
        dispatches++;
        pending.add(new Batch(slot, expectedUserId, expectedGeneration, documents, completion));
    }
    static void complete(int slot, boolean saved) {
        Batch batch = pending.stream().filter(b -> b.slot() == slot).findFirst().orElseThrow();
        pending.remove(batch);
        SettingsBackupRestoreFixture.eq(batch.expectedUserId(), UserConfig.getInstance(slot).getClientUserId(), "account identity passed to storage");
        final boolean succeeded = saved && getInstance(slot).isFaveStickerImportCurrent(batch.expectedUserId(), batch.generation());
        if (succeeded) for (TLRPC.Document document : batch.documents()) acceptedIds.get(slot).add(document.id);
        if (batch.completion() != null) AndroidUtilities.runOnUIThread(() -> batch.completion().accept(succeeded));
    }
}
class NativeByteBuffer {}
class BuildVars { static boolean LOGS_ENABLED; }
class FileLog { static void e(Object... ignored) {} }
class Base64 {
    static final int NO_WRAP = 0;
    static byte[] decode(String value, int flags) { return java.util.Base64.getDecoder().decode(value); }
}
class TLRPC {
    static class Document {
        long id;
        static Document TLdeserialize(SerializedData data, int type, boolean strict) {
            if (type != 10 || data.remaining() < 8) {
                if (strict) throw new IllegalArgumentException();
                return null;
            }
            return new TL_document(data.readInt64(strict));
        }
    }
    static class TL_document extends Document { TL_document(long value) { id = value; } }
}
