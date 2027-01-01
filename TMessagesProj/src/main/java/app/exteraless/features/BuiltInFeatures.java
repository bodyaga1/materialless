package app.exteraless.features;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;

/** Настройки встроенных функций materialless: скрытие ярлыков и уведомления в приложении. */
public final class BuiltInFeatures {

    private static final String PREFS = "materialless_features";

    public static final String HIDE_SHORTCUTS = "hide_shortcuts";

    public static final String IN_APP = "in_app";
    public static final String NOTIFY_ALL = "notify_all";
    public static final String NOTIFY_MENTIONS = "notify_mentions";
    public static final String NOTIFY_UNMUTED = "notify_unmuted";
    public static final String NOTIFY_ONLY_PRIVATE = "notify_only_private";
    public static final String NOTIFY_ARCHIVE = "notify_archive";
    public static final String SOURCE_GROUPS = "source_0";
    public static final String SOURCE_CHANNELS = "source_1";
    public static final String SOURCE_PRIVATE = "source_2";
    public static final String SOURCE_BOTS = "source_3";
    public static final String POSITION_TOP = "position_top";
    public static final String DURATION = "duration";
    public static final String MAX_LINES = "max_lines";
    public static final String BUTTON_ACTION = "button_action";
    public static final String VIBRATION = "vibration";
    public static final String VIBRATION_POWER = "vibration_power";
    public static final String IGNORE_SYSTEM = "ignore_system";
    public static final String CURRENT_ACCOUNT_ONLY = "current_account_only";
    public static final String SHOW_TOPICS = "show_topics";
    public static final String BLUR = "blur";

    /** Стикеры без привязки к паку (бывший плагин unlinked_stickers). */
    public static final String UNLINKED_STICKERS = "unlinked_stickers";
    /** Общая подложка под панелью ввода (бывший плагин input_plate). */
    public static final String INPUT_PLATE = "input_plate";
    public static final String COMPOSER_BUTTON_SHAPE = "composer_button_shape";
    public static final String ROUND_RECORDER_PANEL = "round_recorder_panel";

    public static boolean roundRecorderPanel() {
        return ApplicationLoader.applicationContext != null && bool(ROUND_RECORDER_PANEL, false);
    }
    /** Independent opt-in style; turning redesign off keeps the legacy recorder. */
    public static int roundRecorderStyle() {
        if (ApplicationLoader.applicationContext == null) return app.exteraless.camera.RoundRecorderStyle.MATERIAL;
        try {
            return app.exteraless.camera.RoundRecorderStyle.normalize(integer(app.exteraless.camera.RoundRecorderStyle.KEY, 0));
        } catch (ClassCastException malformed) {
            return app.exteraless.camera.RoundRecorderStyle.MATERIAL;
        }
    }

    /** Блюр под прозрачной подложкой панели ввода (по умолчанию включён). */
    public static final String INPUT_PLATE_BLUR = "input_plate_blur";
    public static final String HEADER_PLATE_BLUR = "header_plate_blur";
    public static final String CHAT_HEADER_STACK_BLUR = "chat_header_stack_blur";
    public static final String SEPARATE_MEDIA_ACTIONS = "separate_media_actions";
    public static final String HEADER_STYLE = "header_style";
    public static final int HEADER_STYLE_ORIGINAL = 3;

    /** Independent from the old chat-header and backdrop switches. */
    public static int headerStyle() {
        if (ApplicationLoader.applicationContext == null) return 0;
        try {
            int style = integer(HEADER_STYLE, 0);
            return style >= 0 && style <= HEADER_STYLE_ORIGINAL ? style : 0;
        } catch (ClassCastException malformed) {
            return 0;
        }
    }

    /** The native header is independent from profile cards, input and other redesigns. */
    public static boolean originalTelegramHeaders() {
        return headerStyle() == HEADER_STYLE_ORIGINAL;
    }

    public static boolean headerRedesignsEnabled() {
        return redesignsEnabled() && !originalTelegramHeaders();
    }

    public static final String HEADER_SURFACE = "header_surface";
    public static final String BOTTOM_SURFACE = "bottom_surface";

    public static final String HIDE_VIA_BOT = "hide_via_bot";
    public static final String HIDE_UNUSED_SETTINGS = "hide_unused_settings";

    public static final String MATERIALLESS_REDESIGNS = "materialless_redesigns";

    public static boolean redesignsEnabled() {
        return ApplicationLoader.applicationContext == null || bool(MATERIALLESS_REDESIGNS, true);
    }

    public static boolean hideViaBot() { return bool(HIDE_VIA_BOT, false); }
    public static boolean hideUnusedSettings() { return bool(HIDE_UNUSED_SETTINGS, false); }

    public static boolean headerSurface() { return headerRedesignsEnabled() && bool(HEADER_SURFACE, true); }
    public static boolean bottomSurface() { return redesignsEnabled() && bool(BOTTOM_SURFACE, true); }

    public static boolean headerPlateBlur() {
        return headerRedesignsEnabled() && (bool(HEADER_PLATE_BLUR, true) || chatHeaderStackBlur());
    }

    /** Reuse the two historical preference keys; no profile or backup migration is required. */
    public static int headerBlurMode() {
        if (chatHeaderStackBlur()) return 2;
        return headerPlateBlur() ? 1 : 0;
    }

    public static void setHeaderSurfaceOptions(boolean surface, boolean chatPlate, int blurMode) {
        if (blurMode < 0 || blurMode > 2) return;
        prefs().edit().putBoolean(HEADER_SURFACE, surface).putBoolean(HEADER_PLATE, chatPlate)
                .putBoolean(HEADER_PLATE_BLUR, blurMode != 0)
                .putBoolean(CHAT_HEADER_STACK_BLUR, blurMode == 2).apply();
    }

    public static void setComposerSurfaceOptions(boolean bottom, boolean input, boolean blur) {
        prefs().edit().putBoolean(BOTTOM_SURFACE, bottom).putBoolean(INPUT_PLATE, input)
                .putBoolean(INPUT_PLATE_BLUR, blur).apply();
    }

    /** Independent chat-only blur; existing users inherit their current header blur preference until changed. */
    public static boolean chatHeaderStackBlur() {
        return headerRedesignsEnabled() && bool(CHAT_HEADER_STACK_BLUR, bool(HEADER_PLATE_BLUR, true));
    }

    public static boolean separateMediaActions() {
        return redesignsEnabled() && bool(SEPARATE_MEDIA_ACTIONS, false);
    }

    /** Group adjacent header actions by default whenever materialless redesigns are enabled. */
    public static boolean groupHeaderButtons() {
        return headerRedesignsEnabled();
    }

    /** Общая подложка под всей шапкой чата с блюром. */
    public static final String HEADER_PLATE = "header_plate";

    /** Настройки Ayugram (Ayumoments) вынесены в отдельную вкладку главных настроек. */
    public static final String SEPARATE_AYU = "separate_ayu_settings";
    public static final String SEPARATE_EXTERALESS = "separate_exteraless_settings";

    /** Главный экран настроек в стиле Material 3 Expressive (карточка профиля, плитки, баннер). */
    public static final String EXPRESSIVE_SETTINGS = "expressive_settings";
    public static final String NEXT_CHAT_PREVIEW = "next_chat_preview";
    public static final String MATERIAL_MOTION = "material_motion";
    public static final String SPRING_NAVIGATION = "spring_navigation";
    public static final String PROFILE_DROPDOWN_MOTION = "profile_dropdown_motion";
    public static final String SETTINGS_CARD_COLLAPSE = "settings_card_collapse";
    public static final String CENTERED_PROFILE = "centered_profile";
    public static final String PROFILE_AVATAR_POSITION = "profile_avatar_position";
    public static final String PROFILE_AVATAR_SHAPE = "profile_avatar_shape";
    public static final String PROFILE_AVATAR_PALETTE = "profile_avatar_palette";
    /** Local density of the owned-seal thumbnails (independent of equipped seals). */
    public static final String COMPACT_SEAL_SHOWCASE = "compact_seal_showcase";

    /** Local rendering choice; no change to the signed profile, orbit or showcase selection. */
    public static final String EXTERA_SEAL_ORBIT = "extera_seal_orbit";

    public static boolean exteraSealOrbit() {
        if (ApplicationLoader.applicationContext == null) return false;
        try {
            return bool(EXTERA_SEAL_ORBIT, false);
        } catch (ClassCastException malformed) {
            return false;
        }
    }


    public static boolean compactSealShowcase() {
        if (ApplicationLoader.applicationContext == null) return false;
        try {
            return bool(COMPACT_SEAL_SHOWCASE, false);
        } catch (ClassCastException malformed) {
            return false;
        }
    }

    public static boolean profileAvatarPalette() {
        return expressiveSettings() && bool(PROFILE_AVATAR_PALETTE, false);
    }
    public static final int AVATAR_SHAPE_COUNT = AvatarShapeIds.SELECTABLE_COUNT, AVATAR_SHAPE_DEFAULT = AvatarShapeIds.DEFAULT;
    public static final int AVATAR_LEFT = 0, AVATAR_CENTER = 1, AVATAR_RIGHT = 2;
    public static final String SCROLL_APPEAR = "scroll_appear";
    public static final String SCROLL_BLUR = "scroll_blur";
    public static final String SCROLL_BLUR_STRENGTH = "scroll_blur_strength";
    public static final String SCROLL_APPEAR_SPEED = "scroll_appear_speed";
    public static final String SCROLL_APPEAR_DISTANCE = "scroll_appear_distance";
    public static final String SCROLL_APPEAR_SCALE = "scroll_appear_scale";
    public static final String SCROLL_APPEAR_BOUNCE = "scroll_appear_bounce";
    public static final String LARGE_CARDS = "large_settings_cards";
    public static final String GARLAND = "selection_garland";
    public static final String SEARCH_LEFT = "dialogs_search_left";
    public static final String DOCK_SEARCH_ONLY = "dialogs_dock_search_only";
    public static final String GHOST_BUTTON = "dialogs_ghost_button";
    public static final String PLATE_STYLE = "plate_style";

    public static int plateStyle() {
        int style = integer(PLATE_STYLE, 0);
        return style >= 0 && style <= 2 ? style : 0;
    }

    public static boolean nextChatPreview() { return redesignsEnabled() && bool(NEXT_CHAT_PREVIEW, true); }

    public static boolean largeCards() { return redesignsEnabled() && bool(LARGE_CARDS, false); }

    public static boolean garland() { return redesignsEnabled() && bool(GARLAND, true); }

    public static boolean searchLeft() { return redesignsEnabled() && bool(SEARCH_LEFT, true); }
    public static boolean dockSearchOnly() {
        try {
            return redesignsEnabled() && bool(DOCK_SEARCH_ONLY, false);
        } catch (ClassCastException malformed) {
            return false;
        }
    }

    public static boolean ghostButton() { return redesignsEnabled() && bool(GHOST_BUTTON, false); }

    public static boolean materialMotion() { return redesignsEnabled() && bool(MATERIAL_MOTION, true); }
    public static boolean springNavigation() { return bool(SPRING_NAVIGATION, true); }
    public static boolean settingsCardCollapse() { return bool(SETTINGS_CARD_COLLAPSE, true); }
    public static boolean profileDropdownMotion() { return redesignsEnabled() && bool(PROFILE_DROPDOWN_MOTION, true); }
    /** Physical positions: left and right remain literal in RTL. Old side layouts retain START. */
    public static int profileAvatarPosition() {
        int fallback = bool(CENTERED_PROFILE, true) ? AVATAR_CENTER : LocaleController.isRTL ? AVATAR_RIGHT : AVATAR_LEFT;
        int position = integer(PROFILE_AVATAR_POSITION, fallback);
        return position >= AVATAR_LEFT && position <= AVATAR_RIGHT ? position : fallback;
    }

    public static void setProfileAvatarPosition(int position) {
        if (position < AVATAR_LEFT || position > AVATAR_RIGHT) return;
        // Keep the old boolean in step for downgrades and older backups.
        prefs().edit().putInt(PROFILE_AVATAR_POSITION, position)
                .putBoolean(CENTERED_PROFILE, position == AVATAR_CENTER).apply();
    }

    public static int profileAvatarShape() {
        int shape;
        try {
            shape = integer(PROFILE_AVATAR_SHAPE, AVATAR_SHAPE_DEFAULT);
        } catch (ClassCastException malformed) {
            return AVATAR_SHAPE_DEFAULT;
        }
        return AvatarShapeIds.resolve(shape);
    }

    public static void setProfileAvatarShape(int shape) {
        if (AvatarShapeIds.available(shape)) setInt(PROFILE_AVATAR_SHAPE, shape);
    }

    public static boolean centeredProfile() { return expressiveSettings() && profileAvatarPosition() == AVATAR_CENTER; }
    public static boolean scrollAppear() { return redesignsEnabled() && bool(SCROLL_APPEAR, true); }
    public static boolean scrollBlur() { return redesignsEnabled() && bool(SCROLL_BLUR, true); }
    public static int scrollBlurStrength() { return Math.max(0, Math.min(2, integer(SCROLL_BLUR_STRENGTH, 1))); }
    public static int scrollAppearSpeed() { return Math.max(50, Math.min(150, integer(SCROLL_APPEAR_SPEED, 100))); }
    public static int scrollAppearDistance() { return Math.max(0, Math.min(150, integer(SCROLL_APPEAR_DISTANCE, 100))); }
    public static int scrollAppearScale() { return Math.max(0, Math.min(150, integer(SCROLL_APPEAR_SCALE, 100))); }
    public static int scrollAppearBounce() { return Math.max(0, Math.min(100, integer(SCROLL_APPEAR_BOUNCE, 50))); }

    /** Скорость исчезновения заставки: 0 быстро, 1 обычно, 2 медленно. */
    public static final String SPLASH_STYLE = "splash_style";
    public static final int SPLASH_CLASSIC = 0, SPLASH_EXPRESSIVE = 1, SPLASH_OFF = 2;

    public static int splashStyle() {
        try {
            int style = integer(SPLASH_STYLE, SPLASH_CLASSIC);
            return style >= SPLASH_CLASSIC && style <= SPLASH_OFF ? style : SPLASH_CLASSIC;
        } catch (ClassCastException malformed) {
            return SPLASH_CLASSIC;
        }
    }

    public static final String SPLASH_SPEED = "splash_speed";
    public static final int SPLASH_SPEED_DEFAULT = 1;

    private BuiltInFeatures() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean bool(String key, boolean def) {
        return prefs().getBoolean(key, def);
    }

    public static void setBool(String key, boolean value) {
        prefs().edit().putBoolean(key, value).apply();
    }

    /** Checked onboarding-only batch; null leaves a raw preference untouched. */
    public static boolean commitAppearanceBooleans(Boolean redesigns, Boolean expressive,
            Boolean motion, Boolean large) {
        if (redesigns == null && expressive == null && motion == null && large == null) return true;
        SharedPreferences preferences = prefs();
        SharedPreferences.Editor editor = preferences.edit();
        if (redesigns != null) editor.putBoolean(MATERIALLESS_REDESIGNS, redesigns);
        if (expressive != null) editor.putBoolean(EXPRESSIVE_SETTINGS, expressive);
        if (motion != null) editor.putBoolean(MATERIAL_MOTION, motion);
        if (large != null) editor.putBoolean(LARGE_CARDS, large);
        if (!editor.commit()) return false;
        // Observe only the explicitly written keys, using an opposite
        // fallback so a missing key cannot masquerade as a successful write.
        return (redesigns == null || preferences.getBoolean(MATERIALLESS_REDESIGNS, !redesigns) == redesigns)
                && (expressive == null || preferences.getBoolean(EXPRESSIVE_SETTINGS, !expressive) == expressive)
                && (motion == null || preferences.getBoolean(MATERIAL_MOTION, !motion) == motion)
                && (large == null || preferences.getBoolean(LARGE_CARDS, !large) == large);
    }

    /** Checked first-run customization. Null preserves the existing raw preference. */
    public static boolean commitOnboardingShapes(Integer avatar, Integer composer, Integer position) {
        if (avatar != null && !AvatarShapeIds.available(avatar)
                || composer != null && !AvatarShapeIds.composerAvailable(composer)
                || position != null && (position < AVATAR_LEFT || position > AVATAR_RIGHT)) return false;
        if (avatar == null && composer == null && position == null) return true;
        SharedPreferences preferences = prefs();
        SharedPreferences.Editor editor = preferences.edit();
        if (avatar != null) editor.putInt(PROFILE_AVATAR_SHAPE, avatar);
        if (composer != null) editor.putInt(COMPOSER_BUTTON_SHAPE, composer);
        if (position != null) editor.putInt(PROFILE_AVATAR_POSITION, position)
                .putBoolean(CENTERED_PROFILE, position == AVATAR_CENTER);
        if (!editor.commit()) return false;
        return (avatar == null || preferences.getInt(PROFILE_AVATAR_SHAPE, -1) == avatar)
                && (composer == null || preferences.getInt(COMPOSER_BUTTON_SHAPE, -1) == composer)
                && (position == null || preferences.getInt(PROFILE_AVATAR_POSITION, -1) == position
                    && preferences.getBoolean(CENTERED_PROFILE, position != AVATAR_CENTER) == (position == AVATAR_CENTER));
    }

    /** Checked first-run motion batch. Only the exact existing animation keys are accepted. */
    public static boolean commitOnboardingMotion(java.util.Map<String, Integer> changes) {
        if (changes.isEmpty()) return true;
        for (java.util.Map.Entry<String, Integer> entry : changes.entrySet()) {
            int value = entry.getValue();
            boolean valid = switch (entry.getKey()) {
                case SPRING_NAVIGATION, SCROLL_APPEAR, "message_motion", "mm_cascade" -> value == 0 || value == 1;
                case SCROLL_APPEAR_SPEED -> value >= 50 && value <= 150;
                case "material_motion_preset" -> value >= 0 && value <= 3;
                case "mm_in_style", "mm_out_style", "mm_scroll_style" -> value >= 0 && value <= 4;
                case "mm_in_speed", "mm_out_speed", "mm_scroll_speed" -> value >= 0 && value <= 2;
                default -> false;
            };
            if (!valid) return false;
        }
        SharedPreferences preferences = prefs();
        SharedPreferences.Editor editor = preferences.edit();
        for (java.util.Map.Entry<String, Integer> entry : changes.entrySet()) {
            String key = entry.getKey();
            int value = entry.getValue();
            if (key.equals(SPRING_NAVIGATION) || key.equals(SCROLL_APPEAR)
                    || key.equals("message_motion") || key.equals("mm_cascade")) editor.putBoolean(key, value != 0);
            else editor.putInt(key, value);
        }
        if (!editor.commit()) return false;
        for (java.util.Map.Entry<String, Integer> entry : changes.entrySet()) {
            String key = entry.getKey();
            int value = entry.getValue();
            if (key.equals(SPRING_NAVIGATION) || key.equals(SCROLL_APPEAR)
                    || key.equals("message_motion") || key.equals("mm_cascade")) {
                if (preferences.getBoolean(key, value == 0) != (value != 0)) return false;
            } else if (preferences.getInt(key, -1) != value) return false;
        }
        return true;
    }

    public static int integer(String key, int def) {
        return prefs().getInt(key, def);
    }

    public static void setInt(String key, int value) {
        prefs().edit().putInt(key, value).apply();
    }

    public static boolean hideShortcuts() {
        return bool(HIDE_SHORTCUTS, false);
    }

    public static boolean unlinkedStickers() {
        return bool(UNLINKED_STICKERS, false);
    }

    public static int splashSpeed() {
        return Math.max(0, Math.min(2, integer(SPLASH_SPEED, SPLASH_SPEED_DEFAULT)));
    }

    /** Длительность исчезновения заставки (логотип гаснет, фон расходится от центра). */
    public static long splashExitMs() {
        switch (splashSpeed()) {
            case 0:
                return 1000;
            case 2:
                return 2400;
            default:
                return 1600;
        }
    }

    /** Настройки exteraless отдельной вкладкой главных настроек (по умолчанию да, как и раньше). */
    public static boolean separateExteralessSettings() {
        return bool(SEPARATE_EXTERALESS, true);
    }

    public static boolean separateAyuSettings() {
        return bool(SEPARATE_AYU, true);
    }

    /** По умолчанию выключено: стоковая раскладка настроек, как раньше. */
    public static boolean expressiveSettings() {
        return redesignsEnabled() && bool(EXPRESSIVE_SETTINGS, false);
    }

    public static int composerButtonShape() {
        if (ApplicationLoader.applicationContext == null) return 0;
        try {
            int value = integer(COMPOSER_BUTTON_SHAPE, 0);
            return AvatarShapeIds.composerAvailable(value) ? value : 0;
        } catch (ClassCastException malformed) {
            return 0;
        }
    }

    public static void setComposerButtonShape(int shape) {
        if (AvatarShapeIds.composerAvailable(shape)) setInt(COMPOSER_BUTTON_SHAPE, shape);
    }

    public static boolean inputPlate() {
        return redesignsEnabled() && bool(INPUT_PLATE, false);
    }

    public static boolean headerPlate() {
        return headerRedesignsEnabled() && bool(HEADER_PLATE, true);
    }

    public static boolean inputPlateBlur() {
        return redesignsEnabled() && bool(INPUT_PLATE_BLUR, true);
    }

    public static boolean inAppEnabled() {
        return bool(IN_APP, false);
    }

    /** Значения по умолчанию как у исходного плагина. */
    public static boolean boolDefaultTrue(String key) {
        return bool(key, !NOTIFY_ALL.equals(key));
    }
}
