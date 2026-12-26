package app.exteraless.plugins;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.util.Map;

final class PluginGrantStore {

    static final String PREFS_NAME = "exteraless_plugin_grants";
    private static final String KEY_MIGRATED = "migrated";

    private static volatile SharedPreferences preferences;

    private PluginGrantStore() {
    }

    static SharedPreferences get() {
        SharedPreferences store = preferences;
        if (store != null) {
            return store;
        }
        synchronized (PluginGrantStore.class) {
            if (preferences != null) {
                return preferences;
            }
            Context context = ApplicationLoader.applicationContext;
            if (context == null) {
                return null;
            }
            store = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (!store.getBoolean(KEY_MIGRATED, false)) {
                SharedPreferences legacy = context.getSharedPreferences(PluginsConstants.PREFS_NAME, Context.MODE_PRIVATE);
                if (!migrate(legacy, store)) {
                    return legacy;
                }
            }
            store = SignedGrantPreferences.wrap(store, PluginGrantStore::isGrantKey);
            preferences = store;
            return store;
        }
    }

    static boolean isStore(Object target) {
        if (target instanceof String) {
            return PREFS_NAME.equals(target);
        }
        return target instanceof File && (PREFS_NAME + ".xml").equals(((File) target).getName());
    }

    static void warmUp() {
        SharedPreferences store = get();
        if (store != null) {
            SignedGrantPreferences.warmUp(store);
        }
    }

    static boolean isOwnCall() {
        for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
            if (PluginGrantStore.class.getName().equals(element.getClassName())) {
                return true;
            }
        }
        return false;
    }

    static String getAppVersionApproval(String pluginId) {
        get(); // Do not accept the unsigned legacy store on migration failure.
        SharedPreferences store = preferences;
        return store instanceof SignedGrantPreferences
                ? ((SignedGrantPreferences) store).getStrictAppApproval(PluginsConstants.KEY_PLUGIN_APP_APPROVAL_PREFIX + pluginId) : null;
    }

    static boolean setAppVersionApproval(String pluginId, String digest) {
        if (PluginSinkGate.refuseFromPlugin("setAppVersionApproval", false)) return false;
        get();
        SharedPreferences store = preferences;
        if (!(store instanceof SignedGrantPreferences)) return false;
        String key = PluginsConstants.KEY_PLUGIN_APP_APPROVAL_PREFIX + pluginId;
        // contains() intentionally hides invalid strict records; explicit
        // revocation must still remove their raw value and signature.
        if (digest == null) return store.edit().remove(key).commit();
        if (!digest.matches("[0-9a-f]{64}")) return false;
        return store.edit().putString(key, digest).commit() && digest.equals(((SignedGrantPreferences) store).getStrictAppApproval(key));
    }

    static String getElyxGeneration(String id) {
        get();
        SharedPreferences store = preferences;
        if (!(store instanceof SignedGrantPreferences)) throw new IllegalStateException("Elyx generation signing unavailable; restart app");
        return ((SignedGrantPreferences) store).getStrictGeneration(PluginsConstants.KEY_PLUGIN_ELYX_GENERATION_PREFIX + id);
    }

    static boolean setElyxGeneration(String id, String value) {
        if (PluginSinkGate.refuseFromPlugin("setElyxGeneration", false)) return false;
        get();
        SharedPreferences store = preferences;
        if (!(store instanceof SignedGrantPreferences)) return false;
        String key = PluginsConstants.KEY_PLUGIN_ELYX_GENERATION_PREFIX + id;
        return store.edit().putString(key, value).commit() && value.equals(store.getString(key, null));
    }

    /** Remove all consent for an authorized uninstall as one durable operation.
     * It must succeed before the registry or source is deleted. Trusted SDK callers
     * retain the old uninstall API, but cannot use this to add permissions. */
    static boolean clearForUninstall(String id) {
        if (id == null || PluginSinkGate.refuseFromPlugin("clearPluginConsentForUninstall", true)
                || !PluginsController.getInstance().ownsLifecycleMutation()) return false;
        get();
        SharedPreferences store = preferences;
        if (!(store instanceof SignedGrantPreferences)) return false;
        String granted = PluginsConstants.KEY_PLUGIN_PERMS_PREFIX + id;
        String level = PluginsConstants.KEY_PLUGIN_LEVEL_PREFIX + id;
        String approval = PluginsConstants.KEY_PLUGIN_APP_APPROVAL_PREFIX + id;
        String generation = PluginsConstants.KEY_PLUGIN_ELYX_GENERATION_PREFIX + id;
        return store.edit().remove(granted).remove(level).remove(approval).remove(generation).commit()
                && !store.contains(granted) && !store.contains(level) && !store.contains(approval) && !store.contains(generation);
    }

    static String signReplacementJournal(byte[] bytes) {
        if (PluginSinkGate.refuseFromPlugin("signReplacementJournal", false)) return null;
        get();
        SharedPreferences store = preferences;
        return store instanceof SignedGrantPreferences
                ? ((SignedGrantPreferences) store).signReplacementJournal(bytes) : null;
    }

    private static SignedGrantPreferences replacementStore() throws java.io.IOException {
        if (PluginSinkGate.refuseFromPlugin("replacementJournalAuthorization", false)) throw new java.io.IOException("not allowed");
        get();
        if (!(preferences instanceof SignedGrantPreferences)) throw new java.io.IOException("signed grant store unavailable");
        return (SignedGrantPreferences) preferences;
    }

    private static String replacementNonce(SignedGrantPreferences store, String id) throws java.io.IOException {
        try {
            return store.getStrictReplacementNonce(PluginsConstants.KEY_PLUGIN_REPLACEMENT_NONCE_PREFIX + id);
        } catch (IllegalStateException e) {
            throw new java.io.IOException("replacement authorization unavailable or invalid", e);
        }
    }

    static void armReplacement(String id, String nonce) throws java.io.IOException {
        SignedGrantPreferences store = replacementStore();
        String key = PluginsConstants.KEY_PLUGIN_REPLACEMENT_NONCE_PREFIX + id;
        if (replacementNonce(store, id) != null || !store.edit().putString(key, nonce).commit() || !nonce.equals(replacementNonce(store, id))) {
            throw new java.io.IOException("cannot authorize plugin replacement journal");
        }
    }

    static boolean replacementAuthorized(String id, String nonce) throws java.io.IOException {
        return nonce.equals(replacementNonce(replacementStore(), id));
    }

    static void disarmReplacement(String id, String nonce) throws java.io.IOException {
        SignedGrantPreferences store = replacementStore();
        String current = replacementNonce(store, id);
        if (current != null && !nonce.equals(current)) throw new java.io.IOException("replacement authorization changed");
        clearOrphanReplacement(id);
    }

    static void clearOrphanReplacement(String id) throws java.io.IOException {
        SharedPreferences store = replacementStore();
        if (!store.edit().remove(PluginsConstants.KEY_PLUGIN_REPLACEMENT_NONCE_PREFIX + id).commit()) throw new java.io.IOException("cannot clear replacement authorization");
    }

    static boolean isGrantKey(String key) {
        return key.startsWith(PluginsConstants.KEY_PLUGIN_APP_APPROVAL_PREFIX)
                || key.startsWith(PluginsConstants.KEY_PLUGIN_ELYX_GENERATION_PREFIX)
                || key.startsWith(PluginsConstants.KEY_PLUGIN_REPLACEMENT_NONCE_PREFIX) || isLegacyGrantKey(key);
    }

    private static boolean isLegacyGrantKey(String key) {
        return key.startsWith(PluginsConstants.KEY_PLUGIN_PERMS_PREFIX)
                || key.startsWith(PluginsConstants.KEY_PLUGIN_LEVEL_PREFIX)
                || PluginsConstants.KEY_UNSAFE_MODE.equals(key);
    }

    private static boolean migrate(SharedPreferences from, SharedPreferences to) {
        SharedPreferences.Editor moved = to.edit();
        SharedPreferences.Editor cleared = from.edit();
        int count = 0;
        for (Map.Entry<String, ?> entry : from.getAll().entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (key == null || !isLegacyGrantKey(key)) {
                continue;
            }
            if (value instanceof String) {
                moved.putString(key, (String) value);
            } else if (value instanceof Integer) {
                moved.putInt(key, (Integer) value);
            } else if (value instanceof Boolean) {
                moved.putBoolean(key, (Boolean) value);
            }
            cleared.remove(key);
            count++;
        }
        if (!moved.putBoolean(KEY_MIGRATED, true).commit()) {
            FileLog.e("PluginGrantStore: migration failed, keeping grants in place");
            return false;
        }
        cleared.commit();
        FileLog.d("PluginGrantStore: moved " + count + " grant records");
        return true;
    }
}
