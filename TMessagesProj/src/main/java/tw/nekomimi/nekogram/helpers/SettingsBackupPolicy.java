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
    static final String CHAT_BACKDROP = "materialless_chat_backdrop";
    static final String CHAT_CARD_DENSITY = "materialless_chat_card_density";
    static final String CHAT_CARD_RADIUS = "materialless_chat_card_radius";
    static final String PROFILE_AVATAR_SHAPE = "profile_avatar_shape";
    static final String PROFILE_AVATAR_FRAME = "profile_avatar_frame";
    static final String PROFILE_AVATAR_CROP = "profile_avatar_photo_crop";
    static final String PROFILE_AVATAR_PALETTE = "profile_avatar_palette";
    static final String COMPOSER_BUTTON_SHAPE = "composer_button_shape";
    static final String HEADER_STYLE = "header_style";
    static final String SPLASH_STYLE = "splash_style";
    static final String ROUND_RECORDER_STYLE = "round_recorder_style";

    static boolean avatarStyleInt(String key) {
        return PROFILE_AVATAR_SHAPE.equals(key) || PROFILE_AVATAR_FRAME.equals(key) || PROFILE_AVATAR_CROP.equals(key) || COMPOSER_BUTTON_SHAPE.equals(key) || HEADER_STYLE.equals(key) || SPLASH_STYLE.equals(key) || ROUND_RECORDER_STYLE.equals(key);
    }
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
            "autoNightLocationLatitude3", "autoNightLocationLongitude3", "autoNightLastSunCheckDay", "lang_code", "web_restricted_domains2", "exteraless_chat_cards", CHAT_BACKDROP, CHAT_CARD_DENSITY, CHAT_CARD_RADIUS);
    // Cloud import AND export use exact, typed portable keys, never a prefix-based
    // export or the much broader local config registry.
    static final String[] CLOUD_SECTIONS = {
            "userconfing", "mainconfig", "nkmrcfg", "materialless_features", "materialless_fonts"
    };
    private static final Set<String> CLOUD_MAIN_BOOL = keys(
            "autoplayGifs", "autoplayVideo", "shuffleMusic", "playOrderReversed", "allowBigEmoji",
            "streamMedia", "streamAllVideo", "streamMkv", "sortContactsByName", "sortFilesByName",
            "useThreeLinesLayout", "loopStickers", "exteraless_chat_cards");
    private static final Set<String> CLOUD_NEKO_BOOL = keys(
            "DisableVibration", "NewLoginDesign", "AutoPauseVideo", "OEAppearanceSingleCornerRadius",
            "OEAppearanceSenderMiniAvatars", "OEAppearanceHideActionBarStatus", "OEAppearanceSquareFab",
            "OEAppearanceGooeyAvatarAnimation", "OEAppearanceSeparateHeaders", "OEAppearanceGlassMessageMenu",
            "OEAppearanceNewLoadingStyle", "OEAppearanceNewChatHeaderStyle", "OEAppearanceNewNavigationBarStyle",
            "OEAppearanceM3ListItems", "OEAppearanceMd3Player", "OEAppearanceMd3MiniPlayer", "OEAppearanceExteraMusicPlayer",
            "OEAppearanceIosNavigationBarStyle", "OEAppearanceFloatingDock", "OEAppearanceProfileMusicCard",
            "OEAppearanceIosChatHeader", "OEAppearanceNavigationDrawer", "OEAppearanceImmersiveDrawer");
    private static final Set<String> CLOUD_FEATURE_BOOL = keys(
            "materialless_redesigns", "expressive_settings", "material_motion", "large_settings_cards",
            "spring_navigation", "profile_dropdown_motion", "centered_profile", "scroll_appear", "scroll_blur",
            "header_surface", "bottom_surface", "input_plate", "input_plate_blur", "header_plate_blur", "chat_header_stack_blur",
            "separate_media_actions", "header_plate", "dialogs_search_left", "dialogs_dock_search_only",
            "selection_garland", "next_chat_preview", PROFILE_AVATAR_PALETTE, "compact_seal_showcase", "settings_card_collapse", "round_recorder_panel");
    private static final Set<String> CLOUD_FEATURE_INT = keys(
            "plate_style", "scroll_blur_strength", "splash_speed", "scroll_appear_speed",
            "scroll_appear_distance", "scroll_appear_scale", "scroll_appear_bounce", "profile_avatar_position", PROFILE_AVATAR_SHAPE, PROFILE_AVATAR_FRAME, PROFILE_AVATAR_CROP, COMPOSER_BUTTON_SHAPE, HEADER_STYLE, SPLASH_STYLE, ROUND_RECORDER_STYLE);
    // This exact credential can only be used by the fixed Google transcription endpoint.
    // Do not sync custom-endpoint credentials, serialized AI services or account identifiers.
    private static final String GEMINI_TRANSCRIPTION_KEY = "TranscribeProviderGeminiApiKey";

    static Kind cloudKind(String section, String key, boolean includeApiKeys) {
        switch (section) {
            case "userconfing":
                return "saveIncomingPhotos".equals(key) ? Kind.BOOL : null;
            case "mainconfig":
                if (CLOUD_MAIN_BOOL.contains(key)) return Kind.BOOL;
                if ("fons_size".equals(key) || "iv_font_size".equals(key) || "bubbleRadius".equals(key)
                        || CHAT_BACKDROP.equals(key) || CHAT_CARD_DENSITY.equals(key) || CHAT_CARD_RADIUS.equals(key)) return Kind.INT;
                return null;
            case "nkmrcfg":
                if (CLOUD_NEKO_BOOL.contains(key)) return Kind.BOOL;
                if ("OEAppearanceAvatarCorners".equals(key) || "OEAppearanceMonetStyle".equals(key)) return Kind.INT;
                return includeApiKeys && GEMINI_TRANSCRIPTION_KEY.equals(key) ? Kind.STRING : null;
            case "materialless_features":
                if (CLOUD_FEATURE_BOOL.contains(key)) return Kind.BOOL;
                return CLOUD_FEATURE_INT.contains(key) ? Kind.INT : null;
            case "materialless_fonts":
                return "family".equals(key) || key.matches("weight_[0-9]{1,3}") ? Kind.INT : null;
            default:
                return null;
        }
    }

    static boolean validCloudInt(String key, int value) {
        switch (key) {
            case "fons_size": case "iv_font_size": return value >= 8 && value <= 40;
            case "bubbleRadius": return value >= 0 && value <= 32;
            case CHAT_BACKDROP: return value >= 0 && value <= 3;
            case CHAT_CARD_DENSITY: case CHAT_CARD_RADIUS: return value >= 0 && value <= 2;
            case COMPOSER_BUTTON_SHAPE: return app.exteraless.features.AvatarShapeIds.composerAvailable(value);
            case PROFILE_AVATAR_SHAPE: return app.exteraless.features.AvatarShapeIds.available(value);
            case PROFILE_AVATAR_FRAME: return app.exteraless.settingslist.AvatarFrameValues.validPreference(value);
            case PROFILE_AVATAR_CROP: return app.exteraless.settingslist.AvatarPhotoCropValues.validPreference(value);
            case "OEAppearanceAvatarCorners": return value >= 0 && value <= 28;
            case "OEAppearanceMonetStyle": return value >= 0 && value <= 1;
            case HEADER_STYLE: return value >= 0 && value <= 3;
            case ROUND_RECORDER_STYLE: return value == 0 || value == 1;
            case SPLASH_STYLE: case "plate_style": case "scroll_blur_strength": case "splash_speed": case "profile_avatar_position": return value >= 0 && value <= 2;
            case "scroll_appear_speed": return value >= 50 && value <= 150;
            case "scroll_appear_distance": case "scroll_appear_scale": return value >= 0 && value <= 150;
            case "scroll_appear_bounce": return value >= 0 && value <= 100;
            default: return true; // Font family and per-family weight are checked together.
        }
    }

    static boolean validCloudString(String value) {
        return value.length() <= 256 && value.matches("[A-Za-z0-9_-]+");
    }

    private static final Set<String> FEATURES = keys("materialless_redesigns", "expressive_settings", "material_motion", "large_settings_cards", PROFILE_AVATAR_PALETTE, "dialogs_dock_search_only", "compact_seal_showcase", "settings_card_collapse", "round_recorder_panel");
    private static final Set<String> MAIN_BOOL = keys("saveToGallery", "autoplayGifs", "autoplayVideo", "raiseToSpeak", "customTabs", "directShare",
            "shuffleMusic", "playOrderReversed", "inappCamera", "allowBigEmoji", "streamMedia", "saveStreamMedia", "smoothKeyboard",
            "pauseMusicOnRecord", "streamAllVideo", "streamMkv", "sortContactsByName", "sortFilesByName", "noSoundHintShowed",
            "useThreeLinesLayout", "archiveHidden", "loopStickers", "noStatusBar", "searchMessagesAsListUsed", "stickersReorderingHintUsed",
            "disableVoiceAudioEffects", "autoNightScheduleByLocation", "exteraless_chat_cards");
    private static final Set<String> MAIN_INT = keys("mapPreviewType", "repeatMode", "fontSize", "bubbleRadius", "ivFontSize", "suggestStickers",
            "distanceSystemType", "keepMedia", "lastKeepMediaCheckTime", "searchMessagesAsListHintShows", "textSelectionHintShows",
            "scheduledOrNoSoundHintShows", "lockRecordAudioVideoHint", "chatSwipeAction", "selectedAutoNightType", "autoNightDayStartTime",
            "autoNightDayEndTime", "autoNightSunriseTime", "autoNightSunsetTime", "autoNightLastSunCheckDay", CHAT_BACKDROP, CHAT_CARD_DENSITY, CHAT_CARD_RADIUS);
    private static final Set<String> AI_BOOL = keys("saveHistory", "responseStreaming", "showResponseOnly", "insertAsQuote", "disableTools", "replaceTelegramEditor", "replaceTelegramSummaries");
    private static final Set<String> AI_INT = keys("temperature", "selectedService");
    private static final Set<String> AI_STRING = keys("roles", "services", "selectedServiceId", "selectedRole");

    static String baseKey(String key) {
        return key.endsWith("_long") ? key.substring(0, key.length() - 5)
                : key.endsWith("_float") ? key.substring(0, key.length() - 6) : key;
    }

    static boolean allowsSection(String section, boolean cloud) {
        if (cloud) return Arrays.asList(CLOUD_SECTIONS).contains(section);
        return "userconfing".equals(section) || "mainconfig".equals(section) || "nkmrcfg".equals(section)
                || "aiConfig".equals(section) || "materialless_features".equals(section)
                || "materialless_fonts".equals(section) || "themeconfig".equals(section);
    }

    static boolean allowsKey(String section, String key, boolean cloud) {
        if (cloud) return cloudKind(section, key, false) != null;
        if (!allowsSection(section, false)) return false;
        String base = baseKey(key);
        switch (section) {
            case "userconfing": return "saveIncomingPhotos".equals(key);
            case "mainconfig": return MAIN.contains(base);
            case "materialless_features": return FEATURES.contains(key) || avatarStyleInt(key);
            case "materialless_fonts": return "family".equals(key) || key.startsWith("weight_");
            case "aiConfig": return AI_BOOL.contains(key) || AI_INT.contains(key) || AI_STRING.contains(key);
            case "nkmrcfg": // Existing config key/type registry further narrows this section.
                String normalized = base.toLowerCase(Locale.ROOT);
                // Owner-bound privacy exceptions contain peer and account identifiers.
                // Keep them local; generic settings exports have no owner consent/scope.
                return !normalized.startsWith("ayuscoped_")
                        && !normalized.startsWith("plugin_") && !normalized.startsWith("plugins")
                        && !normalized.startsWith("watchdog_") && !normalized.startsWith("native_hooks_");
            default: return true; // Local themeconfig remains supported.
        }
    }

    static Kind expectedKind(String section, String key) {
        String base = baseKey(key);
        if ("materialless_features".equals(section)) return avatarStyleInt(key) ? Kind.INT : Kind.BOOL;
        if ("userconfing".equals(section)) return Kind.BOOL;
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

    /** Bounds shared with the actual appearance/time controls. Unspecified legacy keys retain their format. */
    static boolean inNumericDomain(String section, String encodedKey, java.math.BigDecimal value) {
        final String key = baseKey(encodedKey);
        if ("mainconfig".equals(section)) {
            switch (key) {
                case "selectedAutoNightType": return within(value, 0, 3);
                case "autoNightDayStartTime":
                case "autoNightDayEndTime": return within(value, 0, 24 * 60 - 1);
                case "autoNightBrighnessThreshold": return within(value, 0, 1);
                case "bubbleRadius": return within(value, 0, 17);
                case CHAT_CARD_DENSITY: case CHAT_CARD_RADIUS: return within(value, 0, 2);
                default: return true;
            }
        }
        // Both the Materialless settings slider and extera backup adapter use 0..28 dp.
        if ("nkmrcfg".equals(section) && "OEAppearanceSectionRadius".equals(key)) return within(value, 0, 28);
        return true;
    }

    private static boolean within(java.math.BigDecimal value, int min, int max) {
        return value.compareTo(java.math.BigDecimal.valueOf(min)) >= 0
                && value.compareTo(java.math.BigDecimal.valueOf(max)) <= 0;
    }

    static boolean portableFont(int id, int firstLocal, int lastLocal, int max) {
        return id >= 0 && id <= max && (id < firstLocal || id > lastLocal);
    }
}
