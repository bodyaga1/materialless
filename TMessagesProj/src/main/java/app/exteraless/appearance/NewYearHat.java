package app.exteraless.appearance;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/** Переключатель новогодней шапочки над заголовком materialless. */
public final class NewYearHat {

    private static final String PREFS = "materialless_hat";
    private static final String KEY_ENABLED = "enabled";

    private NewYearHat() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean enabled() {
        return prefs().getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(boolean value) {
        prefs().edit().putBoolean(KEY_ENABLED, value).apply();
    }
}
