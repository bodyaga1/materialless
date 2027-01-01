package app.exteraless.backup;

import android.content.ContentResolver;
import android.net.Uri;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.chats.ChatsConfig;
import app.exteraless.drawer.MainMenuLayout;
import app.exteraless.drawer.MainMenuItem;
import app.exteraless.drawer.MainMenuReorder;
import app.exteraless.general.GeneralConfig;
import app.exteraless.pillstack.PillStackConfig;
import org.telegram.messenger.SharedConfig;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import xyz.nextalone.nagram.NaConfig;

import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Actual ETG parser, codec, key table and apply logic with only synthetic config storage. */
public class EtgBackupCompatibilityFixture {
    static final String DOCUMENT = "{\r\n"
            + "\"exteraconfig\":{\r\n"
            + "\"disableNumberRounding\":true,\"formatTimeWithSeconds\":false,\"doNotUseProxy\":7,"
            + "\"avatarCorners\":14.5,\"stickerSize\":12.5,\"targetLang\":\"app\",\"tabIcons\":0,"
            + "\"doubleTapAction\":3,\"doubleTapActionOutOwner\":4,\"customSavePath\":\"Folder A\",\"gramTargetCurrency\":\"USD\","
            + "\"mainMenuLayout\":\"[18,-1,2]\",\"titleText\":4,\"tabletMode\":\"1\",\"stickerShape\":1.5,"
            + "\"hidePhoneNumber\":\"true\",\"flashIntensity\":1.1,\"unknown\":\"Привет 🌿\"},\r\n"
            + "\"pillstackconfig\":{\"activePills\":\"1,2\",\"hiddenPills\":\"\"},\r\n"
            + "\"mainconfig2\":{\"bubbleRadius\":17,\"fons_size\":16,\"mediaColumnsCount\":5,\"ChatSwipeAction\":2}}\r\n";
    static final int KNOWN = 16;
    static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static void equal(Object actual, Object expected, String message) {
        if (!Objects.equals(actual, expected)) throw new AssertionError(message + ": expected " + expected + ", got " + actual);
    }
    static File write(File directory, String name, String content) throws IOException {
        File source = new File(directory, name);
        Files.write(source.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return source;
    }
    static JsonObject expected() { return JsonParser.parseString(DOCUMENT).getAsJsonObject(); }
    static JsonObject legacy(File source) {
        return EtgBackup.readBackup(source);
    }
    static JsonObject work(File source) throws Exception {
        // Reflection keeps the legacy fixture executable against the exact
        // pre-change revision, while exercising the new actual API once added.
        Method method = EtgBackup.class.getDeclaredMethod("readBackupForImport", File.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(null, source);
    }
    static JsonObject uriWork(File source) throws Exception {
        Method method = EtgBackup.class.getDeclaredMethod("readBackupForImport", ContentResolver.class, Uri.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(null, new ContentResolver(), new Uri(source));
    }
    static void legacyFormat(File directory) throws Exception {
        String encoded = InvisibleEncryptor.encode(DOCUMENT);
        require(encoded.startsWith("\u2001\u2002") && InvisibleEncryptor.isEncrypted(encoded), "existing InvisibleEncryptor encoding recognized");
        equal(InvisibleEncryptor.decode(encoded), DOCUMENT, "UTF-8 including Unicode round trips through actual historic codec");
        File plain = write(directory, "legacy.extera", DOCUMENT);
        File wrapped = write(directory, "wrapped.EXTERA", encoded);
        File renamed = write(directory, "legacy-other-name.txt", DOCUMENT);
        for (File source : new File[]{plain, wrapped, renamed}) {
            JsonObject parsed = legacy(source);
            equal(parsed, expected(), "plain, wrapped and display-name-independent legacy read");
            equal(EtgBackup.countKnownKeys(parsed), KNOWN, "same actual supported settings count");
        }
        require(EtgBackup.isBackup(plain) && EtgBackup.isBackup(wrapped), "legacy case-insensitive extension recognition retained");
        require(!EtgBackup.isBackup(renamed), "legacy boolean isBackup still requires ETG extension");
        File unsupported = write(directory, "unsupported.extera", "{\"exteraconfig\":{\"unknown\":true}}");
        require(legacy(unsupported) != null && EtgBackup.countKnownKeys(legacy(unsupported)) == 0, "valid JSON but no supported settings is distinct from invalid syntax");
        require(!EtgBackup.isBackup(unsupported), "legacy boolean rejects backup with no known keys");
        for (File invalid : new File[]{write(directory, "array.extera", "[1,2]"), write(directory, "empty.extera", ""),
                write(directory, "broken.extera", "{\"mainconfig\":"), new File(directory, "absent.extera")}) {
            require(legacy(invalid) == null && !EtgBackup.isBackup(invalid), "invalid/nonobject/unreadable ETG refused by legacy reader");
        }
        require(!EtgBackup.isBackup(null) && legacy(null) == null, "legacy null-file behavior preserved");
    }
    static void importFormat(File directory) throws Exception {
        String encoded = InvisibleEncryptor.encode(DOCUMENT);
        File plain = write(directory, "direct-plain.extera", DOCUMENT);
        File wrapped = write(directory, "direct-wrapped.extera", encoded);
        for (File source : new File[]{plain, wrapped}) {
            equal(work(source), legacy(source), "pure import File parser matches legacy tree");
            equal(uriWork(source), legacy(source), "direct selected URI parser matches same legacy File tree");
            equal(EtgBackup.countKnownKeys(work(source)), KNOWN, "worker parsed File retains known-key count");
            equal(EtgBackup.countKnownKeys(uriWork(source)), KNOWN, "worker parsed URI retains known-key count");
        }
        // Output remains ordinary ETG JSON wrapped in exactly the same codec.
        String plainExport = EtgBackup.buildBackup(false);
        String wrappedExport = EtgBackup.buildBackup(true);
        equal(InvisibleEncryptor.decode(wrappedExport), plainExport, "legacy export output unchanged by reader work");
        File roundtrip = write(directory, "synthetic-export.extera", wrappedExport);
        equal(legacy(roundtrip), work(roundtrip), "exported ETG can still be imported via old and pure File paths");
        equal(legacy(roundtrip), uriWork(roundtrip), "exported ETG can still be imported directly by URI");
    }
    static void knownAndApply(File directory) throws Exception {
        JsonObject backup = legacy(write(directory, "mixed.extera", DOCUMENT));
        ConfigItem.resetWrites();
        equal(EtgBackup.countKnownKeys(backup), KNOWN, "actual ETG mapping and range/type validators count only supported values");
        equal(ConfigItem.totalWrites(), 0, "count/preflight must not apply any preferences");
        equal(EtgBackup.applyBackup(backup), KNOWN, "legacy applied count excludes unsupported remaps without a local write");
        verifyMixedWrites();

        JsonObject preferExact = JsonParser.parseString("{\"mainconfig2\":{\"bubbleRadius\":9},\"mainconfig\":{\"bubbleRadius\":11}}") .getAsJsonObject();
        equal(EtgBackup.countKnownKeys(preferExact), 1, "exact main section takes precedence over suffix instead of double counting");
        equal(EtgBackup.applyBackup(preferExact), 1, "only one exact-section property applied");
        equal(SharedConfig.bubbleRadius, 11, "exact main section remains preferred");
        JsonObject firstFallback = JsonParser.parseString("{\"mainconfig3\":{\"bubbleRadius\":13},\"mainconfig2\":{\"bubbleRadius\":14}}") .getAsJsonObject();
        equal(EtgBackup.applyBackup(firstFallback), 1, "only first suffix section used");
        equal(SharedConfig.bubbleRadius, 13, "first matching numeric suffix remains preferred");
    }
    static void verifyMixedWrites() {
        require(NekoConfig.disableNumberRounding.Bool(), "known boolean applied");
        require(!NekoConfig.showSeconds.Bool() && NekoConfig.showSeconds.getWrites() == 1, "unchanged/false bool still counts as accepted");
        equal(OpenExteraConfigProxy.proxyDisableConditions(), 7, "valid integer boundary applied");
        equal(AppearanceConfig.avatarCorners.Int(), 15, "legacy float-to-int rounding preserved");
        equal(NekoConfig.stickerSize.Float(), 12.5f, "float preference preserved");
        equal(NekoConfig.translateToLang.String(), "", "ETG app-language sentinel maps to local empty value");
        equal(NekoConfig.tabsTitleType.Int(), 2, "legacy enum remap preserved");
        equal(NaConfig.INSTANCE.getDoubleTapAction().getWrites(), 0, "unsupported ETG double-tap action excluded, no local write");
        equal(NaConfig.INSTANCE.getDoubleTapActionOut().getWrites(), 0, "unsupported ETG outgoing double-tap action excluded, no local write");
        equal(NekoConfig.customSavePath.String(), "Folder A", "supported string preserved");
        equal(PillStackConfig.gramTargetCurrency.String(), "USD", "currency string policy preserved");
        equal(PillStackConfig.activePillsRaw.String(), "1,2", "pill list accepted");
        equal(PillStackConfig.hiddenPillsRaw.String(), "", "empty pill list accepted");
        equal(MainMenuLayout.getLayout(), Arrays.asList(18, -1, 2), "nested menu array string parsed by actual validator/applier");
        equal(SharedConfig.bubbleRadius, 17, "mainconfig numeric suffix fallback applied");
        equal(SharedConfig.fontSize, 16, "legacy misspelled font key remains supported");
        require(!SharedConfig.fontSizeIsDefault, "font size update retained");
        equal(SharedConfig.mediaColumnsCount, 5, "media count applied");
        equal(SharedConfig.swipe, 2, "swipe preference applied");
        equal(AppearanceConfig.titleText.getWrites(), 0, "out-of-range int excluded");
        equal(NekoConfig.tabletMode.getWrites(), 0, "numeric-looking string ignored");
        equal(ChatsConfig.stickerShape.getWrites(), 0, "fractional integer ignored");
        equal(NekoConfig.hidePhone.getWrites(), 0, "boolean-looking string ignored");
        equal(ChatsConfig.flashIntensity.getWrites(), 0, "out-of-range float excluded");

    }
    static Object validationOnMain() throws Exception {
        return EtgBackup.class.getMethod("captureImportValidation").invoke(null);
    }
    static Object prepareOnWorker(Object validation, JsonObject backup) throws Exception {
        Method prepare = validation.getClass().getMethod("prepare", JsonObject.class);
        FutureTask<Object> work = new FutureTask<>(() -> prepare.invoke(validation, backup));
        Thread thread = new Thread(work, "synthetic-background-etg-validation");
        thread.start();
        return work.get(5, TimeUnit.SECONDS);
    }
    static int preparedCount(Object plan) throws Exception {
        return (Integer) plan.getClass().getMethod("countKnownKeys").invoke(plan);
    }
    static int applyPrepared(Object plan) throws Exception {
        return (Integer) EtgBackup.class.getMethod("applyPreparedImport", plan.getClass()).invoke(null, plan);
    }
    static void feedSource() throws Exception {
        Object validation = validationOnMain();
        for (int mode : new int[]{0, 1, 2, -1, 3}) {
            JsonObject entry = new JsonObject(), document = new JsonObject();
            entry.addProperty("feedSource", mode); document.add("exteraconfig", entry);
            int accepted = mode >= 0 && mode <= 2 ? 1 : 0;
            equal(EtgBackup.countKnownKeys(document), accepted, "raw feed mode validation");
            Object plan = prepareOnWorker(validation, document);
            equal(preparedCount(plan), accepted, "prepared feed mode validation");
            for (boolean prepared : new boolean[]{false, true}) {
                AppearanceConfig.feedSource.setConfigInt(1);
                ConfigItem.resetWrites();
                equal(prepared ? applyPrepared(plan) : EtgBackup.applyBackup(document), accepted, "feed mode applied count");
                equal(ConfigItem.totalWrites(), accepted, "only valid modes write one setting");
                int expected = accepted == 1 ? mode : 1;
                equal(AppearanceConfig.feedSource(), expected, "persisted feed mode");
                JsonObject exported = JsonParser.parseString(EtgBackup.buildBackup(false)).getAsJsonObject();
                equal(exported.getAsJsonObject("exteraconfig").get("feedSource").getAsInt(), expected, "export/import parity");
            }
        }
    }
    static void preparedParity(File directory) throws Exception {
        JsonObject backup = legacy(write(directory, "prepared-mixed.extera", DOCUMENT));
        Object validation = validationOnMain();
        ConfigItem.resetWrites();
        Object plan = prepareOnWorker(validation, backup);
        equal(preparedCount(plan), KNOWN, "prepared plan count matches actual legacy validators");
        equal(ConfigItem.totalWrites(), 0, "background preparation cannot apply settings");
        // A plan must be independent of later mutations of its parsed source.
        backup.getAsJsonObject("exteraconfig").addProperty("disableNumberRounding", false);
        backup.getAsJsonObject("exteraconfig").addProperty("mainMenuLayout", "[9]");
        equal(applyPrepared(plan), KNOWN, "prepared apply reports only supported remaps, not no-op counts");
        verifyMixedWrites();

        ConfigItem.resetWrites();
        JsonObject numeric = JsonParser.parseString("{\"exteraconfig\":{\"avatarCorners\":-0.0,\"flashWarmth\":-0.0,"
                + "\"sectionRadius\":1.50,\"doNotUseProxy\":7.000,\"mainMenuLayout\":\" [3,-1,18.0,-1,2] \","
                + "\"mainMenuHiddenItems\":\"[2,3]\",\"unknown\":true}}").getAsJsonObject();
        Object lexicalPlan = prepareOnWorker(validation, numeric);
        equal(preparedCount(lexicalPlan), EtgBackup.countKnownKeys(numeric), "numeric spelling and menu order accepted exactly like legacy validation");
        equal(preparedCount(lexicalPlan), 6, "six supported lexical variants");
        equal(ConfigItem.totalWrites(), 0, "lexical normalization is pure");
        equal(applyPrepared(lexicalPlan), 6, "all validated lexical variants apply");
        equal(AppearanceConfig.avatarCorners.Int(), 0, "negative zero float rounds to legacy zero");
        equal(ChatsConfig.flashWarmth.Int(), 0, "scaled negative zero still rounds to zero");
        equal(AppearanceConfig.sectionRadius.Int(), 2, "legacy positive float rounding retained");
        equal(OpenExteraConfigProxy.proxyDisableConditions(), 7, "integral decimal spelling maps to same exact int");
        equal(MainMenuLayout.getLayout(), Arrays.asList(3, -1, 18, -1, 2), "prepared menu IDs preserve order and repeated divider");
        require(!MainMenuLayout.getHiddenItems().contains(2) && !MainMenuLayout.getHiddenItems().contains(3),
                "visible menu items cannot also appear as hidden");

        JsonObject exact = JsonParser.parseString("{\"mainconfig2\":{\"bubbleRadius\":9},\"mainconfig\":{\"bubbleRadius\":11}}").getAsJsonObject();
        Object exactPlan = prepareOnWorker(validation, exact);
        equal(preparedCount(exactPlan), 1, "prepared plan only accepts exact mainconfig precedence");
        equal(applyPrepared(exactPlan), 1, "one exact mainconfig applied");
        equal(SharedConfig.bubbleRadius, 11, "prepared plan exact section precedence preserved");

        ConfigItem.resetWrites();
        JsonObject failing = JsonParser.parseString("{\"exteraconfig\":{\"disableNumberRounding\":false,\"formatTimeWithSeconds\":true}}").getAsJsonObject();
        Object failedPlan = prepareOnWorker(validation, failing);
        equal(preparedCount(failedPlan), 2, "both values valid before any storage failure");
        ConfigItem.failKey = "NekoConfig.disableNumberRounding";
        try {
            equal(applyPrepared(failedPlan), 1, "prepared apply reports actual successful writes, not preview count");
            require(NekoConfig.showSeconds.Bool(), "subsequent known value applied despite prior synthetic write failure");
            equal(NekoConfig.disableNumberRounding.getWrites(), 0, "failed setter not counted or recorded as successful");
            equal(EtgBackup.applyBackup(failing), 1, "legacy apply agrees on per-entry failure result");
        } finally { ConfigItem.failKey = null; }
    }
    /** Expected historical remap tables are specified independently of production. */
    static final class RemapSpec {
        final String key;
        final ConfigItem item;
        final int[] externalToLocal;
        final int[][] localToExternal;
        RemapSpec(String key, ConfigItem item, int[] externalToLocal, int[][] localToExternal) {
            this.key = key;
            this.item = item;
            this.externalToLocal = externalToLocal;
            this.localToExternal = localToExternal;
        }
        Integer importValue(int external) {
            return external >= 0 && external < externalToLocal.length && externalToLocal[external] >= 0
                    ? externalToLocal[external] : null;
        }
        Integer exportValue(int local) {
            for (int[] pair : localToExternal) if (pair[0] == local) return pair[1];
            return null;
        }
    }
    static List<RemapSpec> remapSpecs() {
        return Arrays.asList(
                new RemapSpec("translationProvider", NekoConfig.translationProvider,
                        new int[]{8,1,3,7}, new int[][]{{8,0},{1,1},{3,2},{7,3}}),
                new RemapSpec("tabIcons", NekoConfig.tabsTitleType,
                        new int[]{2,0,1}, new int[][]{{0,1},{1,2},{2,0}}),
                new RemapSpec("doubleTapAction", NaConfig.INSTANCE.getDoubleTapAction(),
                        new int[]{0,2,4,-1,-1,5,6,10,3},
                        new int[][]{{0,0},{1,1},{2,1},{3,8},{4,2},{5,5},{6,6},{10,7}}),
                new RemapSpec("doubleTapActionOutOwner", NaConfig.INSTANCE.getDoubleTapActionOut(),
                        new int[]{0,2,4,-1,-1,8,5,6,10,3},
                        new int[][]{{0,0},{1,1},{2,1},{3,9},{4,2},{5,6},{6,7},{8,5},{10,8}}));
    }
    static JsonObject oneRemap(String key, String literal) {
        return JsonParser.parseString("{\"exteraconfig\":{\"" + key + "\":" + literal + "}}").getAsJsonObject();
    }
    static void validateRemapCase(File directory, Object validation, RemapSpec spec,
                                  String literal, Integer expectedLocal, int sequence) throws Exception {
        String label = spec.key + " = " + literal;
        JsonObject input = oneRemap(spec.key, literal);
        int accepted = expectedLocal == null ? 0 : 1;
        // Force a distinct existing local value, and compare the actual raw
        // import, read-only prepared preview, and legacy isBackup recognition.
        spec.item.setConfigInt(999);
        ConfigItem.resetWrites();
        equal(EtgBackup.countKnownKeys(input), accepted, "raw known count: " + label);
        Object plan = prepareOnWorker(validation, input);
        equal(preparedCount(plan), accepted, "prepared known count: " + label);
        File onlyKey = write(directory, "remap-" + sequence + ".extera", input.toString());
        equal(EtgBackup.isBackup(onlyKey), expectedLocal != null, "legacy file recognition: " + label);
        equal(ConfigItem.totalWrites(), 0, "preview/recognition must not mutate: " + label);
        equal(spec.item.Int(), 999, "preview preserves existing setting: " + label);
        equal(EtgBackup.applyBackup(input), accepted, "raw actual applied count: " + label);
        equal(spec.item.getWrites(), accepted, "raw actual setter calls: " + label);
        equal(ConfigItem.totalWrites(), accepted, "no unrelated writes: " + label);
        equal(spec.item.Int(), expectedLocal == null ? 999 : expectedLocal, "raw local target: " + label);

        // A legitimate unchanged target is still accepted and counted once;
        // unsupported targets are not an accepted same-value/no-op shortcut.
        int existing = expectedLocal == null ? 999 : expectedLocal;
        spec.item.setConfigInt(existing);
        ConfigItem.resetWrites();
        equal(applyPrepared(plan), accepted, "prepared actual applied count: " + label);
        equal(spec.item.getWrites(), accepted, "prepared actual setter calls: " + label);
        equal(ConfigItem.totalWrites(), accepted, "prepared no unrelated writes: " + label);
        equal(spec.item.Int(), existing, "prepared local target or untouched value: " + label);
    }
    static void remapImportPolicy(File directory) throws Exception {
        Object validation = validationOnMain();
        int sequence = 0;
        for (RemapSpec spec : remapSpecs()) {
            for (int external = -1; external <= spec.externalToLocal.length; external++) {
                Integer expectedLocal = spec.importValue(external);
                for (String literal : new String[]{Integer.toString(external), external + ".000", external + "e0"}) {
                    validateRemapCase(directory, validation, spec, literal, expectedLocal, sequence++);
                }
            }
            for (String literal : new String[]{"-0", "-0.0", "0E+4"}) {
                validateRemapCase(directory, validation, spec, literal, spec.importValue(0), sequence++);
            }
            for (String literal : new String[]{"\"0\"", "\"3\"", "true", "false", "null", "{}", "[]", "0.5", "-0.1", "1.5e0",
                    "2147483648", "-2147483649", "1e9", "1e100"}) {
                validateRemapCase(directory, validation, spec, literal, null, sequence++);
            }
        }
        // A file containing only the four unsupported slots must not become a
        // valid import candidate or a success receipt through either API.
        for (int unsupported : new int[]{3, 4}) {
            JsonObject only = JsonParser.parseString("{\"exteraconfig\":{\"doubleTapAction\":" + unsupported
                    + ",\"doubleTapActionOutOwner\":" + unsupported + "}}").getAsJsonObject();
            NaConfig.INSTANCE.getDoubleTapAction().setConfigInt(2);
            NaConfig.INSTANCE.getDoubleTapActionOut().setConfigInt(6);
            ConfigItem.resetWrites();
            equal(EtgBackup.countKnownKeys(only), 0, "only unsupported double-tap actions yield no known keys");
            Object plan = prepareOnWorker(validation, only);
            equal(preparedCount(plan), 0, "only unsupported actions yield empty prepared plan");
            require(!EtgBackup.isBackup(write(directory, "unsupported-only-" + unsupported + ".extera", only.toString())),
                    "only unsupported remaps are not recognized as a supported backup");
            equal(EtgBackup.applyBackup(only), 0, "raw no-op must never report success");
            equal(applyPrepared(plan), 0, "prepared no-op must never report success");
            equal(ConfigItem.totalWrites(), 0, "unsupported-only file makes no writes");
            equal(NaConfig.INSTANCE.getDoubleTapAction().Int(), 2, "unsupported incoming action preserves existing action");
            equal(NaConfig.INSTANCE.getDoubleTapActionOut().Int(), 6, "unsupported outgoing action preserves existing action");
        }
    }
    static void remapExportCanonical(File directory) throws Exception {
        Object validation = validationOnMain();
        for (RemapSpec spec : remapSpecs()) {
            for (int local : new int[]{-1,0,1,2,3,4,5,6,7,8,9,10,11,99}) {
                Integer expectedExternal = spec.exportValue(local);
                String label = spec.key + " local " + local;
                spec.item.setConfigInt(local);
                ConfigItem.resetWrites();
                String exported = EtgBackup.buildBackup(false);
                JsonElement value = JsonParser.parseString(exported).getAsJsonObject().getAsJsonObject("exteraconfig").get(spec.key);
                if (expectedExternal == null) {
                    require(value == null, "unmapped local value omitted from historical export: " + label);
                } else {
                    require(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber(),
                            "historical canonical value stays numeric: " + label);
                    equal(value.getAsInt(), expectedExternal, "unchanged canonical export: " + label);
                }
                equal(ConfigItem.totalWrites(), 0, "export performs no preference writes: " + label);
                equal(spec.item.Int(), local, "export does not normalize local storage: " + label);
                if (expectedExternal != null) {
                    // Inverse aliases deliberately remain canonical; e.g.
                    // local double-tap 1 exports as ETG 1, which imports 2.
                    Integer roundtripTarget = spec.importValue(expectedExternal);
                    require(roundtripTarget != null, "all historical exported values remain importable: " + label);
                    JsonObject isolated = oneRemap(spec.key, value.toString());
                    equal(EtgBackup.countKnownKeys(isolated), 1, "canonical export recognized for import: " + label);
                    Object plan = prepareOnWorker(validation, isolated);
                    equal(preparedCount(plan), 1, "canonical export prepared for import: " + label);
                    equal(EtgBackup.applyBackup(isolated), 1, "canonical legacy reimport succeeds: " + label);
                    equal(spec.item.Int(), roundtripTarget, "legacy canonical inverse preserved: " + label);
                    equal(applyPrepared(plan), 1, "canonical prepared reimport succeeds: " + label);
                    equal(spec.item.Int(), roundtripTarget, "prepared canonical inverse preserved: " + label);
                }
            }
        }
    }
    static List<Integer> ids(Integer... values) { return Arrays.asList(values); }
    static final List<Integer> MENU_INITIAL_VISIBLE = ids(14,18,2,-1,11,8);
    static final List<Integer> MENU_INITIAL_HIDDEN_PREFIX = ids(3,6,102,17);
    static List<Integer> allMenuIds() {
        List<Integer> result = new ArrayList<>();
        for (MainMenuItem item : MainMenuItem.values()) {
            if (item != MainMenuItem.DIVIDER) result.add(item.getId());
        }
        return result;
    }
    static List<Integer> expectedHidden(List<Integer> visible, List<Integer> orderedHidden) {
        List<Integer> result = new ArrayList<>();
        for (int id : orderedHidden) if (!visible.contains(id)) result.add(id);
        for (int id : allMenuIds()) if (!visible.contains(id) && !result.contains(id)) result.add(id);
        return result;
    }
    static void seedMenu(boolean navHidden) {
        NaConfig.INSTANCE.getHideBottomNavigationBar().setConfigBool(navHidden);
        // A prior ordinary valid persisted layout, including an independently
        // ordered hidden prefix and untouched/new known items still omitted.
        AppearanceConfig.mainMenuLayout.setConfigString("14,18,2,-1,11,8;3,6,102,17");
        ConfigItem.resetWrites();
    }
    static String joinIds(List<Integer> ids) {
        StringJoiner joined = new StringJoiner(",");
        for (int id : ids) joined.add(Integer.toString(id));
        return joined.toString();
    }
    static void verifyMenu(List<Integer> visible, List<Integer> hidden, String label) {
        equal(MainMenuLayout.getLayout(), visible, label + " visible IDs/order/dividers");
        equal(MainMenuLayout.getHiddenItems(), hidden, label + " hidden IDs/order/completion");
        require(Collections.disjoint(visible, hidden), label + " no shared IDs");
        List<Integer> unique = new ArrayList<>();
        for (int id : visible) if (id != -1) unique.add(id);
        unique.addAll(hidden);
        equal(new HashSet<>(unique), new HashSet<>(allMenuIds()), label + " every real menu ID represented");
        equal(unique.size(), allMenuIds().size(), label + " exactly one row per real ID");
        equal(AppearanceConfig.mainMenuLayout.String(), joinIds(visible) + ";" + joinIds(hidden), label + " canonical persisted partition");
    }
    static JsonObject menuInput(String visible, String hidden, Integer navMode, boolean reverseKeys) {
        JsonObject backup = new JsonObject();
        JsonObject section = new JsonObject();
        backup.add("exteraconfig", section);
        if (reverseKeys) {
            if (navMode != null) section.addProperty("bottomNavigationBarMode", navMode);
            if (hidden != null) section.addProperty("mainMenuHiddenItems", hidden);
            if (visible != null) section.addProperty("mainMenuLayout", visible);
        } else {
            if (visible != null) section.addProperty("mainMenuLayout", visible);
            if (hidden != null) section.addProperty("mainMenuHiddenItems", hidden);
            if (navMode != null) section.addProperty("bottomNavigationBarMode", navMode);
        }
        return backup;
    }
    static void menuCase(File directory, Object validation, String name, JsonObject backup,
                         boolean oldNavHidden, boolean finalNavHidden, int accepted, int menuWrites, int navWrites,
                         List<Integer> visible, List<Integer> hidden) throws Exception {
        seedMenu(oldNavHidden);
        String before = AppearanceConfig.mainMenuLayout.String();
        equal(EtgBackup.countKnownKeys(backup), accepted, name + " raw preview count");
        Object plan = prepareOnWorker(validation, backup);
        equal(preparedCount(plan), accepted, name + " pure prepared preview count");
        equal(EtgBackup.isBackup(write(directory, name + ".extera", backup.toString())), accepted > 0,
                name + " legacy File recognition");
        equal(ConfigItem.totalWrites(), 0, name + " preview/recognition must not touch storage");
        equal(AppearanceConfig.mainMenuLayout.String(), before, name + " preview retains raw prior layout");
        for (boolean prepared : new boolean[]{false,true}) {
            seedMenu(oldNavHidden);
            String mode = name + (prepared ? " prepared" : " raw");
            equal(prepared ? applyPrepared(plan) : EtgBackup.applyBackup(backup), accepted, mode + " applied count");
            equal(AppearanceConfig.mainMenuLayout.getWrites(), menuWrites, mode + " one menu transaction if any valid half");
            equal(NaConfig.INSTANCE.getHideBottomNavigationBar().getWrites(), navWrites, mode + " unchanged nav acceptance");
            equal(ConfigItem.totalWrites(), menuWrites + navWrites, mode + " no unrelated setters");
            equal(NaConfig.INSTANCE.getHideBottomNavigationBar().Bool(), finalNavHidden, mode + " final nav policy");
            if (menuWrites == 0) {
                equal(AppearanceConfig.mainMenuLayout.String(), before, mode + " invalid halves never touch raw layout");
            } else {
                verifyMenu(visible, hidden, mode);
                JsonObject exported = JsonParser.parseString(EtgBackup.buildBackup(false)).getAsJsonObject().getAsJsonObject("exteraconfig");
                JsonElement exportedVisible = exported.get("mainMenuLayout");
                JsonElement exportedHidden = exported.get("mainMenuHiddenItems");
                require(exportedVisible.isJsonPrimitive() && exportedVisible.getAsJsonPrimitive().isString(), mode + " legacy visible wire remains JSON-array string");
                require(exportedHidden.isJsonPrimitive() && exportedHidden.getAsJsonPrimitive().isString(), mode + " legacy hidden wire remains JSON-array string");
                equal(JsonParser.parseString(exportedVisible.getAsString()), JsonParser.parseString("[" + joinIds(visible) + "]"),
                        mode + " exact visible export order");
                equal(JsonParser.parseString(exportedHidden.getAsString()), JsonParser.parseString("[" + joinIds(hidden) + "]"),
                        mode + " exact hidden export order");
                equal(ConfigItem.totalWrites(), menuWrites + navWrites, mode + " export never mutates preferences");
                JsonObject roundtrip = menuInput(exportedVisible.getAsString(), exportedHidden.getAsString(), null, true);
                ConfigItem.resetWrites();
                equal(EtgBackup.countKnownKeys(roundtrip), 2, mode + " exported two-key roundtrip recognized");
                equal(EtgBackup.applyBackup(roundtrip), 2, mode + " unchanged exported halves count and apply");
                equal(AppearanceConfig.mainMenuLayout.getWrites(), 1, mode + " unchanged roundtrip is one menu transaction");
                verifyMenu(visible, hidden, mode + " roundtrip");
            }
        }
    }
    static void menuImportParity(File directory) throws Exception {
        Object validation = validationOnMain();
        List<Integer> initialHidden = expectedHidden(MENU_INITIAL_VISIBLE, MENU_INITIAL_HIDDEN_PREFIX);
        List<Integer> visibleOnly = ids(3,-1,14,102,-1,2);
        List<Integer> hiddenOnlyVisible = ids(14,2,-1,11,8);
        List<Integer> hiddenOnly = ids(18,3,111);
        List<Integer> bothVisible = ids(3,-1,2,14,-1);
        List<Integer> bothHidden = ids(102,3,18);
        menuCase(directory, validation, "visible-only", menuInput("[3,-1,14,102,-1,2]", null, null, false), false, false, 1,1,0,
                visibleOnly, expectedHidden(visibleOnly, initialHidden));
        menuCase(directory, validation, "hidden-only", menuInput(null, "[18,3,111]", null, true), false, false, 1,1,0,
                hiddenOnlyVisible, expectedHidden(hiddenOnlyVisible, hiddenOnly));
        for (boolean reverse : new boolean[]{false,true}) {
            menuCase(directory, validation, "both-" + reverse, menuInput("[3,-1,2,14,-1]", "[102,3,18]", null, reverse), false, false, 2,1,0,
                    bothVisible, expectedHidden(bothVisible, bothHidden));
        }
        menuCase(directory, validation, "invalid-hidden", menuInput("[3,-1,14,102,-1,2]", "[-1]", null, true), false, false, 1,1,0,
                visibleOnly, expectedHidden(visibleOnly, initialHidden));
        menuCase(directory, validation, "invalid-visible", menuInput("[2,2]", "[18,3,111]", null, false), false, false, 1,1,0,
                hiddenOnlyVisible, expectedHidden(hiddenOnlyVisible, hiddenOnly));
        menuCase(directory, validation, "invalid-both", menuInput("[\"2\"]", "[-1]", null, false), false, false, 0,0,0,
                MENU_INITIAL_VISIBLE, initialHidden);
        JsonObject rawArray = JsonParser.parseString("{\"exteraconfig\":{\"mainMenuLayout\":[2],\"mainMenuHiddenItems\":[18]}}").getAsJsonObject();
        menuCase(directory, validation, "not-legacy-wire", rawArray, false, false, 0,0,0,MENU_INITIAL_VISIBLE, initialHidden);
        menuCase(directory, validation, "unknown-future-ids", menuInput("[107,999,-1,109.0,-1]", "[106,999,107,102]", null, false), false, false, 2,1,0,
                ids(107,-1,109,-1), expectedHidden(ids(107,-1,109,-1), ids(106,107,102)));
        menuCase(directory, validation, "unknown-only", menuInput("[999,0]", "[7,999]", null, false), false, false, 0,0,0,
                MENU_INITIAL_VISIBLE, initialHidden);
        menuCase(directory, validation, "unknown-visible-valid-hidden", menuInput("[999]", "[18,3,111]", null, false), false, false, 1,1,0,
                hiddenOnlyVisible, expectedHidden(hiddenOnlyVisible, hiddenOnly));
        menuCase(directory, validation, "valid-visible-unknown-hidden", menuInput("[3,-1,14,102,-1,2]", "[999]", null, false), false, false, 1,1,0,
                visibleOnly, expectedHidden(visibleOnly, initialHidden));
        menuCase(directory, validation, "divider-only-visible", menuInput("[-1,-1]", null, null, false), false, false, 1,1,0,
                ids(-1,-1), expectedHidden(ids(-1,-1), initialHidden));
        menuCase(directory, validation, "duplicate-unknown-invalid", menuInput("[2,999,999]", null, null, false), false, false, 0,0,0,
                MENU_INITIAL_VISIBLE, initialHidden);
        menuCase(directory, validation, "explicit-empty-visible", menuInput("[]", null, null, false), false, false, 1,1,0,
                ids(), expectedHidden(ids(), initialHidden));
        menuCase(directory, validation, "explicit-empty-hidden", menuInput(null, "[]", null, false), false, false, 1,1,0,
                MENU_INITIAL_VISIBLE, expectedHidden(MENU_INITIAL_VISIBLE, ids()));
        menuCase(directory, validation, "explicit-empty-both", menuInput("[]", "[]", null, false), false, false, 2,1,0,
                ids(), expectedHidden(ids(), ids()));
    }
    static void menuNavigationParity(File directory) throws Exception {
        Object validation = validationOnMain();
        List<Integer> visible = ids(14,3,-1,2);
        List<Integer> hidden = ids(8,18,102,3);
        List<Integer> mandatorySettings = ids(14,3,-1,2,8);
        // The menu must be normalized for the same backup's final navigation
        // mode, not the policy from before that backup's settings were applied.
        for (boolean reverse : new boolean[]{false,true}) {
            menuCase(directory, validation, "nav-show-" + reverse, menuInput("[14,3,-1,2]", "[8,18,102,3]", 0, reverse), true, false, 3,1,1,
                    visible, expectedHidden(visible, hidden));
            menuCase(directory, validation, "nav-hide-" + reverse, menuInput("[14,3,-1,2]", "[8,18,102,3]", 1, reverse), false, true, 3,1,1,
                    mandatorySettings, expectedHidden(mandatorySettings, hidden));
        }
        menuCase(directory, validation, "nav-hidden-preserves-settings", menuInput("[]", "[8,2]", null, false), true, true, 2,1,0,
                ids(8), expectedHidden(ids(8), ids(8,2)));
        menuCase(directory, validation, "new-nav-hidden-only-hide-settings", menuInput(null, "[8,18,3]", 0, true), true, false, 2,1,1,
                ids(14,2,-1,11), expectedHidden(ids(14,2,-1,11), ids(8,18,3)));
    }
    static void menuFailureParity(File directory) throws Exception {
        Object validation = validationOnMain();
        JsonObject menuAndOrdinary = menuInput("[14,2]", "[3,18]", null, false);
        menuAndOrdinary.getAsJsonObject("exteraconfig").addProperty("disableNumberRounding", true);
        Object plan = prepareOnWorker(validation, menuAndOrdinary);
        equal(preparedCount(plan), 3, "menu half counters remain setting counters");
        for (boolean prepared : new boolean[]{false,true}) {
            seedMenu(false);
            String before = AppearanceConfig.mainMenuLayout.String();
            ConfigItem.failKey = "AppearanceConfig.mainMenuLayout";
            try {
                equal(prepared ? applyPrepared(plan) : EtgBackup.applyBackup(menuAndOrdinary), 1,
                        "failed shared menu write cannot count either half; ordinary accepted value still applies");
                equal(AppearanceConfig.mainMenuLayout.String(), before, "failed menu transaction keeps prior raw storage");
                equal(AppearanceConfig.mainMenuLayout.getWrites(), 0, "no partial menu success");
                require(NekoConfig.disableNumberRounding.Bool(), "unrelated setting still applied");
                equal(ConfigItem.totalWrites(), 1, "only unrelated setter succeeded");
            } finally { ConfigItem.failKey = null; }
        }
    }
    static List<Integer> toStoredMenuIds(List<Integer> rowIds) {
        List<Integer> stored = new ArrayList<>();
        for (int id : rowIds) stored.add(id <= MainMenuReorder.DIVIDER_ID_BASE ? MainMenuItem.DIVIDER.getId() : id);
        return stored;
    }
    static void exportReorderedMenuAndRestore(File directory, Object validation, String name,
                                               List<Integer> visible, List<Integer> hidden) throws Exception {
        verifyMenu(visible, hidden, name + " after subset reorder");
        equal(AppearanceConfig.mainMenuLayout.getWrites(), 1, name + " one menu save");
        String exportedText = EtgBackup.buildBackup(false);
        JsonObject exported = JsonParser.parseString(exportedText).getAsJsonObject().getAsJsonObject("exteraconfig");
        JsonElement v = exported.get("mainMenuLayout"), h = exported.get("mainMenuHiddenItems");
        require(v.isJsonPrimitive() && v.getAsJsonPrimitive().isString(), name + " ETG visible array stays a string");
        require(h.isJsonPrimitive() && h.getAsJsonPrimitive().isString(), name + " ETG hidden array stays a string");
        equal(JsonParser.parseString(v.getAsString()), JsonParser.parseString("[" + joinIds(visible) + "]"), name + " actual exported visible order");
        equal(JsonParser.parseString(h.getAsString()), JsonParser.parseString("[" + joinIds(hidden) + "]"), name + " actual exported hidden order");
        equal(ConfigItem.totalWrites(), 1, name + " actual ETG export remains read-only");
        JsonObject roundtrip = menuInput(v.getAsString(), h.getAsString(), null, true);
        File fixture = write(directory, name + ".extera", InvisibleEncryptor.encode(roundtrip.toString()));
        require(EtgBackup.isBackup(fixture), name + " reordered menu export recognized by legacy File API");
        JsonObject parsed = work(fixture);
        equal(parsed, roundtrip, name + " historical wrapped ETG exact imported tree");
        Object plan = prepareOnWorker(validation, parsed);
        equal(preparedCount(plan), 2, name + " both real menu halves recognized on worker");
        for (boolean prepared : new boolean[]{false,true}) {
            seedMenu(false); // Different ordinary persisted arrangement.
            equal(prepared ? applyPrepared(plan) : EtgBackup.applyBackup(parsed), 2, name + " raw and prepared roundtrip count both keys");
            equal(AppearanceConfig.mainMenuLayout.getWrites(), 1, name + " roundtrip preserves atomic single menu save");
            verifyMenu(visible, hidden, name + (prepared ? " prepared ETG roundtrip" : " raw ETG roundtrip"));
        }
    }
    static void menuReorderRoundtrip(File directory) throws Exception {
        final int wallet = MainMenuItem.WALLET.getId();
        final int d0 = MainMenuReorder.DIVIDER_ID_BASE, d1 = d0 - 1;
        Object validation = validationOnMain();
        NaConfig.INSTANCE.getHideBottomNavigationBar().setConfigBool(false);
        AppearanceConfig.mainMenuLayout.setConfigString("14,109,-1,2,-1,18,8;3,6,102,17");
        ConfigItem.resetWrites();
        List<Integer> hidden = MainMenuLayout.getHiddenItems();
        List<Integer> mergedVisible = MainMenuReorder.merge(ids(14,wallet,d0,2,d1,18,8), ids(14,d0,2,d1,18,8), ids(2,d1,14,18,d0,8));
        List<Integer> expectedVisible = ids(2,wallet,-1,14,18,-1,8);
        equal(toStoredMenuIds(mergedVisible), expectedVisible, "actual visible subset merge preserves wallet's original slot");
        equal(ConfigItem.totalWrites(), 0, "pure reorder never changes preferences");
        MainMenuLayout.save(toStoredMenuIds(mergedVisible), hidden);
        exportReorderedMenuAndRestore(directory, validation, "visible-wallet-reorder", expectedVisible, hidden);

        AppearanceConfig.mainMenuLayout.setConfigString("14,-1,2,18,8;3,109,102,17");
        ConfigItem.resetWrites();
        List<Integer> visible = MainMenuLayout.getLayout();
        List<Integer> fullHidden = MainMenuLayout.getHiddenItems();
        int walletSlot = fullHidden.indexOf(wallet);
        equal(walletSlot, 1, "unavailable wallet has a real latent hidden position");
        List<Integer> shownHidden = new ArrayList<>(fullHidden);
        shownHidden.remove(Integer.valueOf(wallet));
        List<Integer> reorderedHidden = new ArrayList<>(shownHidden);
        Collections.swap(reorderedHidden, 0, reorderedHidden.size()-1);
        List<Integer> expectedHidden = new ArrayList<>(fullHidden);
        Collections.swap(expectedHidden, 0, expectedHidden.size()-1);
        List<Integer> mergedHidden = MainMenuReorder.merge(fullHidden, shownHidden, reorderedHidden);
        equal(mergedHidden, expectedHidden, "actual hidden subset merge preserves all latent positions");
        equal(mergedHidden.get(walletSlot), wallet, "latent wallet remains hidden at exactly the same slot");
        equal(ConfigItem.totalWrites(), 0, "pure hidden reorder never writes preferences");
        MainMenuLayout.save(visible, mergedHidden);
        exportReorderedMenuAndRestore(directory, validation, "hidden-wallet-reorder", visible, expectedHidden);
    }
    static class OpenExteraConfigProxy {
        static int proxyDisableConditions() { return app.exteraless.OpenExteraConfig.proxyDisableConditions.Int(); }
    }
    public static void main(String[] args) throws Exception {
        ConfigItem.markOwner();
        File directory = new File(args[1]);
        switch (args[0]) {
            case "legacy-format": legacyFormat(directory); break;
            case "file-uri-format": importFormat(directory); break;
            case "feed-source": feedSource(); break;
            case "known-apply": knownAndApply(directory); break;
            case "prepared-parity": preparedParity(directory); break;
            case "remap-import-policy": remapImportPolicy(directory); break;
            case "remap-export-canonical": remapExportCanonical(directory); break;
            case "menu-import-parity": menuImportParity(directory); break;
            case "menu-navigation-parity": menuNavigationParity(directory); break;
            case "menu-failure-parity": menuFailureParity(directory); break;
            case "menu-reorder-roundtrip": menuReorderRoundtrip(directory); break;
            default: throw new AssertionError(args[0]);
        }
    }
}
