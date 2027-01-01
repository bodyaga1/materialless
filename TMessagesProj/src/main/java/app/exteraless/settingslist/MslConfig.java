package app.exteraless.settingslist;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/**
 * Настройки «Material Settings List» (порт плагина material_settings_list @zwylair / @letzlarp).
 * Список вида (компактный / Material 3) хранится в AppearanceConfig.m3ListItems,
 * всё остальное лежит здесь.
 */
public final class MslConfig {

    private static final String PREFS = "msl_settings_list";

    /** Главный выключатель: когда выключен, список настроек остаётся стоковым, а его настройки скрыты. */
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_REGROUP = "regroup";
    public static final String KEY_DIVIDERS = "dividers";
    public static final String KEY_DIVIDERS_FROM_TEXT = "dividers_from_text";
    public static final String KEY_ORDER = "item_order";
    public static final String KEY_KNOWN = "known_items";
    /** Кнопка «Лог изменений» в самом верху настроек. */
    public static final String KEY_CHANGELOG_BUTTON = "changelog_button";

    public static final String DEBLOAT_PREMIUM = "debloat_prem";
    public static final String DEBLOAT_STARS = "debloat_stars";
    public static final String DEBLOAT_TON = "debloat_ton";
    public static final String DEBLOAT_WALLET = "debloat_wallet";
    public static final String DEBLOAT_BUSINESS = "debloat_business";
    public static final String DEBLOAT_GIFT = "debloat_gift";
    public static final String DEBLOAT_HELP = "debloat_help";

    private MslConfig() {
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

    public static String str(String key) {
        return prefs().getString(key, "");
    }

    public static void setStr(String key, String value) {
        prefs().edit().putString(key, value == null ? "" : value).apply();
    }

    public static int itemGroup(int id, int fallback) {
        return prefs().getInt("group_" + id, fallback);
    }

    public static void setItemGroup(int id, int group) {
        prefs().edit().putInt("group_" + id, group).apply();
    }

    public static boolean isItemHidden(int id) {
        return bool("hidden_" + id, false);
    }

    public static void setItemHidden(int id, boolean hidden) {
        setBool("hidden_" + id, hidden);
    }

    public static void resetItemLayout() {
        SharedPreferences.Editor editor = prefs().edit().remove(KEY_ORDER);
        for (String key : prefs().getAll().keySet()) {
            if (key.startsWith("group_") || key.startsWith("hidden_")) editor.remove(key);
        }
        editor.apply();
    }

    public static boolean enabled() {
        return app.exteraless.features.BuiltInFeatures.redesignsEnabled() && bool(KEY_ENABLED, true);
    }

    /** Показывать кнопку «Лог изменений». Когда «Список настроек» выключен, кнопка видна всегда. */
    public static boolean changelogButton() {
        return !enabled() || bool(KEY_CHANGELOG_BUTTON, true);
    }

    /** The new initial layout applies only before the user chooses their own layout. */
    public static boolean useDefaultSections() {
        SharedPreferences preferences = prefs();
        return !preferences.contains(KEY_REGROUP) && !preferences.contains(KEY_ORDER);
    }

    public static boolean regroup() {
        return bool(KEY_REGROUP, false);
    }

    public static boolean dividers() {
        return bool(KEY_DIVIDERS, true);
    }

    /** Разделитель начинается там же, где текст пункта (а не от иконки). */
    public static boolean dividersFromText() {
        return bool(KEY_DIVIDERS_FROM_TEXT, true);
    }

    public static boolean debloat(String key) {
        return bool(key, false);
    }

    public static boolean anyDebloat() {
        return debloat(DEBLOAT_PREMIUM) || debloat(DEBLOAT_STARS) || debloat(DEBLOAT_TON)
                || debloat(DEBLOAT_WALLET) || debloat(DEBLOAT_BUSINESS) || debloat(DEBLOAT_GIFT)
                || debloat(DEBLOAT_HELP);
    }
}
