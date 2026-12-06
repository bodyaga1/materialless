package app.exteraless.badges;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/**
 * Настройки бейджей materialless.
 *
 * Бейджи лежат в публичном JSON, но он подписан ключом владельца: подделать или изменить файл
 * нельзя, клиенты просто выбросят данные с неверной подписью. Читать файл может кто угодно (бейджи
 * и так видны всем в профиле), писать в него можно только с приватным ключом.
 */
public final class BadgesConfig {

    /**
     * Откуда клиенты берут список бейджей. Создай публичный репозиторий materialless-badges на аккаунте bodyaga1 (или поменяй ссылку на свой)
     * (raw-ссылка на badges.json в репозитории, который ты выбрал для данных).
     */
    public static final String DATA_URL = "https://raw.githubusercontent.com/bodyaga1/materialless-badges/main/badges.json";

    /**
     * Публичный ключ владельца (Base64, X.509). Его показывает экран «Бейджи» после создания ключей
     * (кнопка «Скопировать публичный ключ»): вставь сюда и пересобери. Пока пусто, посторонние клиенты
     * не показывают чужие бейджи, а на устройстве владельца работает его локальный ключ.
     */
    public static final String OWNER_PUBLIC_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEercGP/xx4zF2BIZuZh+GhRvWyUGrYItLkSjvxa23QhQ7NQ0+Ydy8VeeUiIcfTDL9NkeW+n50RcmHILyJGkELDQ==";

    /** Не чаще, чем раз в столько миллисекунд клиент перекачивает список. */
    public static final long REFRESH_INTERVAL_MS = 6L * 60 * 60 * 1000;

    private static final String PREFS = "materialless_badges";

    private static final String KEY_PRIVATE = "owner_private_key";
    private static final String KEY_PUBLIC = "owner_public_key";
    private static final String KEY_REPO = "gh_repo";
    private static final String KEY_PATH = "gh_path";
    private static final String KEY_BRANCH = "gh_branch";
    private static final String KEY_TOKEN = "gh_token";
    private static final String KEY_CACHE = "cache_json";
    private static final String KEY_FETCHED_AT = "fetched_at";

    private BadgesConfig() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String get(String key, String def) {
        return prefs().getString(key, def);
    }

    public static void set(String key, String value) {
        SharedPreferences.Editor e = prefs().edit();
        if (value == null || value.isEmpty()) {
            e.remove(key);
        } else {
            e.putString(key, value);
        }
        e.apply();
    }

    public static String privateKey() {
        return get(KEY_PRIVATE, "");
    }

    public static String localPublicKey() {
        return get(KEY_PUBLIC, "");
    }

    public static void setKeys(String publicKeyB64, String privateKeyB64) {
        set(KEY_PUBLIC, publicKeyB64);
        set(KEY_PRIVATE, privateKeyB64);
    }

    public static boolean isOwner() {
        return !privateKey().isEmpty();
    }

    public static String repo() {
        return get(KEY_REPO, "");
    }

    public static void setRepo(String v) {
        set(KEY_REPO, v);
    }

    public static String path() {
        return get(KEY_PATH, "badges.json");
    }

    public static void setPath(String v) {
        set(KEY_PATH, v);
    }

    public static String branch() {
        return get(KEY_BRANCH, "main");
    }

    public static void setBranch(String v) {
        set(KEY_BRANCH, v);
    }

    public static String token() {
        return get(KEY_TOKEN, "");
    }

    public static void setToken(String v) {
        set(KEY_TOKEN, v);
    }

    public static String cachedJson() {
        return get(KEY_CACHE, "");
    }

    public static void setCachedJson(String json) {
        set(KEY_CACHE, json);
    }

    public static long fetchedAt() {
        return prefs().getLong(KEY_FETCHED_AT, 0);
    }

    public static void setFetchedAt(long time) {
        prefs().edit().putLong(KEY_FETCHED_AT, time).apply();
    }
}
