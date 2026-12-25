package tw.nekomimi.nekogram.helpers;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Portable settings only. Account credentials, local protection, grants and
 * install-local state do not belong in a settings backup. */
final class SettingsBackupPolicy {
    enum Kind { ANY, BOOL, INT, LONG, FLOAT, STRING }
    private static Set<String> keys(String... entries) { return new HashSet<>(Arrays.asList(entries)); }
    private static final Set<String> MAIN = keys(
            "saveToGallery", "autoplayGifs", "autoplayVideo", "mapPreviewType", "raiseToSpeak",
            "customTabs", "directShare", "shuffleMusic", "playOrderReversed", "inappCamera",
            "repeatMode", "fontSize", "bubbleRadius", "ivFontSize", "allowBigEmoji",
            "streamMedia", "saveStreamMedia", "smoothKeyboard", "pauseMusicOnRecord", "streamAllVideo",
            "streamMkv", "suggestStickers", "sortContactsByName", "sortFilesByName", "noSoundHintShowed",
            "directShareHash", "useThreeLinesLayout", "archiveHidden", "distanceSystemType", "loopStickers",
            "keepMedia", "noStatusBar", "lastKeepMediaCheckTime", "searchMessagesAsListHintShows", "searchMessagesAsListUsed",
            "stickersReorderingHintUsed", "textSelectionHintShows", "scheduledOrNoSoundHintShows", "lockRecordAudioVideoHint", "disableVoiceAudioEffects",
            "chatSwipeAction", "theme", "selectedAutoNightType", "autoNightScheduleByLocation", "autoNightBrighnessThreshold",
            "autoNightDayStartTime", "autoNightDayEndTime", "autoNightSunriseTime", "autoNightCityName", "autoNightSunsetTime",
            "autoNightLocationLatitude3", "autoNightLocationLongitude3", "autoNightLastSunCheckDay", "lang_code", "web_restricted_domains2", "exteraless_chat_cards");
    private static final Set<String> FEATURES = keys("materialless_redesigns", "expressive_settings", "material_motion", "large_settings_cards");
    private static final Set<String> MAIN_BOOL = keys("saveToGallery", "autoplayGifs", "autoplayVideo", "raiseToSpeak", "customTabs", "directShare",
            "shuffleMusic", "playOrderReversed", "inappCamera", "allowBigEmoji", "streamMedia", "saveStreamMedia", "smoothKeyboard",
            "pauseMusicOnRecord", "streamAllVideo", "streamMkv", "sortContactsByName", "sortFilesByName", "noSoundHintShowed",
            "useThreeLinesLayout", "archiveHidden", "loopStickers", "noStatusBar", "searchMessagesAsListUsed", "stickersReorderingHintUsed",
            "disableVoiceAudioEffects", "autoNightScheduleByLocation", "exteraless_chat_cards");
    private static final Set<String> MAIN_INT = keys("mapPreviewType", "repeatMode", "fontSize", "bubbleRadius", "ivFontSize", "suggestStickers",
            "distanceSystemType", "keepMedia", "lastKeepMediaCheckTime", "searchMessagesAsListHintShows", "textSelectionHintShows",
            "scheduledOrNoSoundHintShows", "lockRecordAudioVideoHint", "chatSwipeAction", "selectedAutoNightType", "autoNightDayStartTime",
            "autoNightDayEndTime", "autoNightSunriseTime", "autoNightSunsetTime", "autoNightLastSunCheckDay");
    private static final Set<String> AI_BOOL = keys("saveHistory", "responseStreaming", "showResponseOnly", "insertAsQuote", "disableTools", "replaceTelegramEditor", "replaceTelegramSummaries");
    private static final Set<String> AI_INT = keys("temperature", "selectedService");
    private static final Set<String> AI_STRING = keys("roles", "services", "selectedServiceId", "selectedRole");

    static String baseKey(String key) {
        return key.endsWith("_long") ? key.substring(0, key.length() - 5)
                : key.endsWith("_float") ? key.substring(0, key.length() - 6) : key;
    }

    static boolean allowsSection(String section, boolean cloud) {
        return "userconfing".equals(section) || "mainconfig".equals(section) || "nkmrcfg".equals(section)
                || "aiConfig".equals(section) || "materialless_features".equals(section)
                || "materialless_fonts".equals(section) || !cloud && "themeconfig".equals(section);
    }

    static boolean allowsKey(String section, String key, boolean cloud) {
        if (!allowsSection(section, cloud)) return false;
        String base = baseKey(key);
        switch (section) {
            case "userconfing": return "saveIncomingPhotos".equals(key);
            case "mainconfig": return MAIN.contains(base) && (!cloud || !"theme".equals(base));
            case "materialless_features": return FEATURES.contains(key);
            case "materialless_fonts": return "family".equals(key) || key.startsWith("weight_");
            case "aiConfig": return AI_BOOL.contains(key) || AI_INT.contains(key) || AI_STRING.contains(key);
            case "nkmrcfg": // Existing config key/type registry further narrows this section.
                String normalized = base.toLowerCase(Locale.ROOT);
                return !normalized.startsWith("plugin_") && !normalized.startsWith("plugins")
                        && !normalized.startsWith("watchdog_") && !normalized.startsWith("native_hooks_");
            default: return true; // Local themeconfig remains supported.
        }
    }

    static Kind expectedKind(String section, String key) {
        String base = baseKey(key);
        if ("userconfing".equals(section) || "materialless_features".equals(section)) return Kind.BOOL;
        if ("materialless_fonts".equals(section)) return Kind.INT;
        if ("mainconfig".equals(section)) {
            if (MAIN_BOOL.contains(base)) return Kind.BOOL;
            if (MAIN_INT.contains(base)) return Kind.INT;
            if ("autoNightLocationLatitude3".equals(base) || "autoNightLocationLongitude3".equals(base)) return Kind.LONG;
            if ("autoNightBrighnessThreshold".equals(base)) return Kind.FLOAT;
            if ("autoNightCityName".equals(base) || "lang_code".equals(base)) return Kind.STRING;
        } else if ("nkmrcfg".equals(section)) {
            if (base.startsWith("ghostModeReadExclusion_") || base.startsWith("ghostModeTypingExclusion_")
                    || base.startsWith("saveDeletedExclusion_") || base.startsWith("customForumTabs_")) return Kind.BOOL;
            if (base.startsWith("chatNameOverride_") || base.startsWith("userNameOverride_")
                    || base.startsWith("useLocalQuoteColorData_") || base.startsWith("useLocalEmojiStatusData_")
                    || base.startsWith("nax_bookmarks_")) return Kind.STRING;
        } else if ("aiConfig".equals(section)) {
            if (AI_BOOL.contains(base)) return Kind.BOOL;
            if (AI_INT.contains(base)) return Kind.INT;
            if (AI_STRING.contains(base)) return Kind.STRING;
        }
        return Kind.ANY;
    }

    static boolean portableFont(int id, int firstLocal, int lastLocal, int max) {
        return id >= 0 && id <= max && (id < firstLocal || id > lastLocal);
    }
}
