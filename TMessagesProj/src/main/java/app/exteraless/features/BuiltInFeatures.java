package app.exteraless.features;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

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
    /** Блюр под прозрачной подложкой панели ввода (по умолчанию включён). */
    public static final String INPUT_PLATE_BLUR = "input_plate_blur";

    /** Общая подложка под всей шапкой чата с блюром. */
    public static final String HEADER_PLATE = "header_plate";

    /** Настройки Ayugram (Ayumoments) вынесены в отдельную вкладку главных настроек. */
    public static final String SEPARATE_AYU = "separate_ayu_settings";
    public static final String SEPARATE_EXTERALESS = "separate_exteraless_settings";

    /** Главный экран настроек в стиле Material 3 Expressive (карточка профиля, плитки, баннер). */
    public static final String EXPRESSIVE_SETTINGS = "expressive_settings";

    /** Скорость исчезновения заставки: 0 быстро, 1 обычно, 2 медленно. */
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
        return bool(EXPRESSIVE_SETTINGS, false);
    }

    public static boolean inputPlate() {
        return bool(INPUT_PLATE, false);
    }

    public static boolean headerPlate() {
        return bool(HEADER_PLATE, true);
    }

    public static boolean inputPlateBlur() {
        return bool(INPUT_PLATE_BLUR, true);
    }

    public static boolean inAppEnabled() {
        return bool(IN_APP, false);
    }

    /** Значения по умолчанию как у исходного плагина. */
    public static boolean boolDefaultTrue(String key) {
        return bool(key, !NOTIFY_ALL.equals(key));
    }
}
