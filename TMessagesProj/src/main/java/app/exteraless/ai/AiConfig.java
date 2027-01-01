package app.exteraless.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Objects;

import app.exteraless.ai.data.Message;
import app.exteraless.ai.data.Provider;
import app.exteraless.ai.data.Role;
import app.exteraless.ai.data.Service;
import app.exteraless.ai.data.Suggestions;

public final class AiConfig {

    public static final Service DEFAULT_SERVICE = defaultService();

    private static Service defaultService() {
        Provider provider = Provider.PRESETS.get(0);
        return new Service("default", provider.getUrl(), provider.getModel(), null);
    }

    private static final String KEY_HISTORY = "history";
    private static final String KEY_ROLES = "roles";
    private static final String KEY_SERVICES = "services";
    private static final String KEY_SAVE_HISTORY = "saveHistory";
    private static final String KEY_RESPONSE_STREAMING = "responseStreaming";
    private static final String KEY_TEMPERATURE = "temperature";
    private static final String KEY_SHOW_RESPONSE_ONLY = "showResponseOnly";
    private static final String KEY_INSERT_AS_QUOTE = "insertAsQuote";
    private static final String KEY_DISABLE_TOOLS = "disableTools";
    private static final String KEY_SELECTED_SERVICE_ID = "selectedServiceId";
    private static final String KEY_SELECTED_SERVICE_HASH = "selectedService";
    private static final String KEY_SELECTED_ROLE = "selectedRole";
    private static final String KEY_REPLACE_TELEGRAM_EDITOR = "replaceTelegramEditor";
    private static final String KEY_REPLACE_TELEGRAM_SUMMARIES = "replaceTelegramSummaries";

    private static final Gson GSON = new Gson();

    private AiConfig() {
    }

    public static SharedPreferences getPreferences() {
        return ApplicationLoader.applicationContext
                .getSharedPreferences("aiConfig", Context.MODE_PRIVATE);
    }

    private static SharedPreferences.Editor getEditor() {
        return getPreferences().edit();
    }

    /** Legacy history has no trustworthy owner or provider; never dispatch it. */
    public static final class HistoryScope {
        private final int account;
        private final UserConfig.AccountSession owner;
        private final String suffix;

        private HistoryScope(int account, UserConfig.AccountSession owner, String suffix) {
            this.account = account;
            this.owner = owner;
            this.suffix = suffix;
        }

        public boolean isCurrent() {
            return UserConfig.getInstance(account).matchesAccountSession(owner);
        }
    }

    public static HistoryScope historyScope(int account, Service service) {
        UserConfig.AccountSession owner = UserConfig.getInstance(account).getAccountSession();
        if (owner == null || owner.userId == 0 || service == null) return null;
        try {
            // Distinct endpoint, model, and credential. No raw key in preference names.
            String identity = service.getId() + "\u0000" + String.valueOf(service.getUrl()) + "\u0000" + service.getModel() + "\u0000" + service.getKey();
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte value : digest) hex.append(String.format(java.util.Locale.US, "%02x", value & 255));
            return new HistoryScope(account, owner, "_" + owner.userId + "_" + hex);
        } catch (java.security.NoSuchAlgorithmException e) {
            return null;
        }
    }

    public static boolean getSaveHistory(HistoryScope scope) {
        return scope != null && scope.isCurrent() && getPreferences().getBoolean(KEY_SAVE_HISTORY + scope.suffix, false);
    }

    public static boolean getSaveHistory(int account) {
        return getSaveHistory(historyScope(account, getSelectedService()));
    }

    public static boolean getSaveHistory() {
        return getSaveHistory(UserConfig.selectedAccount);
    }

    public static void setSaveHistory(int account, boolean value) {
        HistoryScope scope = historyScope(account, getSelectedService());
        if (scope == null || !scope.isCurrent()) return;
        SharedPreferences.Editor editor = getEditor().putBoolean(KEY_SAVE_HISTORY + scope.suffix, value);
        if (!value) editor.remove(KEY_HISTORY + scope.suffix);
        editor.apply();
    }

    public static void setSaveHistory(boolean value) {
        setSaveHistory(UserConfig.selectedAccount, value);
    }

    public static boolean getResponseStreaming() {
        return getPreferences().getBoolean(KEY_RESPONSE_STREAMING, true);
    }

    public static void setResponseStreaming(boolean value) {
        getEditor().putBoolean(KEY_RESPONSE_STREAMING, value).apply();
    }

    public static boolean getDisableTools() {
        return getPreferences().getBoolean(KEY_DISABLE_TOOLS, false);
    }

    public static void setDisableTools(boolean value) {
        getEditor().putBoolean(KEY_DISABLE_TOOLS, value).apply();
    }

    public static int getTemperature() {
        return getPreferences().getInt(KEY_TEMPERATURE, 10);
    }

    public static void setTemperature(int value) {
        getEditor().putInt(KEY_TEMPERATURE, value).apply();
    }

    public static boolean getShowResponseOnly() {
        return getPreferences().getBoolean(KEY_SHOW_RESPONSE_ONLY, false);
    }

    public static void setShowResponseOnly(boolean value) {
        getEditor().putBoolean(KEY_SHOW_RESPONSE_ONLY, value).apply();
    }

    public static boolean getInsertAsQuote() {
        return getPreferences().getBoolean(KEY_INSERT_AS_QUOTE, true);
    }

    public static void setInsertAsQuote(boolean value) {
        getEditor().putBoolean(KEY_INSERT_AS_QUOTE, value).apply();
    }

    public static boolean getReplaceTelegramEditor(int account) {
        return getReplaceTelegramEditor(historyScope(account, getSelectedService()));
    }

    public static boolean getReplaceTelegramEditor(HistoryScope scope) {
        return scope != null && scope.isCurrent() && getPreferences().getBoolean(KEY_REPLACE_TELEGRAM_EDITOR + scope.suffix, false);
    }

    public static void setReplaceTelegramEditor(int account, boolean value) {
        HistoryScope scope = historyScope(account, getSelectedService());
        if (scope != null && scope.isCurrent()) getEditor().putBoolean(KEY_REPLACE_TELEGRAM_EDITOR + scope.suffix, value).apply();
    }

    public static boolean getReplaceTelegramSummaries(int account) {
        return getReplaceTelegramSummaries(historyScope(account, getSelectedService()));
    }

    public static boolean getReplaceTelegramSummaries(HistoryScope scope) {
        return scope != null && scope.isCurrent() && getPreferences().getBoolean(KEY_REPLACE_TELEGRAM_SUMMARIES + scope.suffix, false);
    }

    public static void setReplaceTelegramSummaries(int account, boolean value) {
        HistoryScope scope = historyScope(account, getSelectedService());
        if (scope != null && scope.isCurrent()) getEditor().putBoolean(KEY_REPLACE_TELEGRAM_SUMMARIES + scope.suffix, value).apply();
    }

    public static String getSelectedServiceId() {
        return getPreferences().getString(KEY_SELECTED_SERVICE_ID, null);
    }

    public static void setSelectedServiceId(String value) {
        getEditor().putString(KEY_SELECTED_SERVICE_ID, value).apply();
    }

    private static int getSelectedServiceHash() {
        return getPreferences().getInt(KEY_SELECTED_SERVICE_HASH, DEFAULT_SERVICE.getLegacyHash());
    }

    private static void setSelectedServiceHash(int value) {
        getEditor().putInt(KEY_SELECTED_SERVICE_HASH, value).apply();
    }

    public static String getSelectedRole() {
        return getPreferences().getString(KEY_SELECTED_ROLE,
                Suggestions.ASSISTANT.getRole().getName());
    }

    public static void setSelectedRole(String value) {
        getEditor().putString(KEY_SELECTED_ROLE, value).apply();
    }

    public static void setSelectedAiRole(Role role) {
        setSelectedRole(role == null ? null : role.getName());
    }

    public static ArrayList<Service> getServices() {
        ArrayList<Service> services = read(KEY_SERVICES,
                new TypeToken<ArrayList<Service>>() {}.getType());
        boolean changed = false;
        for (Service service : services) {
            if (service.ensureId()) {
                changed = true;
            }
        }
        if (changed) {
            saveServices(services);
        }
        return services;
    }

    public static void saveServices(ArrayList<Service> services) {
        getEditor().putString(KEY_SERVICES, GSON.toJson(services)).apply();
    }

    public static synchronized ArrayList<Role> getRoles() {
        ArrayList<Role> roles = read(KEY_ROLES, new TypeToken<ArrayList<Role>>() {}.getType());
        // Older clients preferred the custom prompt when a built-in had the same name.
        HashSet<String> names = new HashSet<>();
        for (Role role : roles) {
            names.add(role.getName());
        }
        String selected = getSelectedRole();
        boolean changed = false;
        for (Role role : roles) {
            String name = role.getName();
            if (!Suggestions.isReserved(name)) {
                continue;
            }
            int suffix = 2;
            String renamed;
            do {
                renamed = name + " (" + suffix++ + ")";
            } while (!names.add(renamed));
            role.setName(renamed);
            if (TextUtils.equals(selected, name)) {
                selected = renamed;
            }
            changed = true;
        }
        if (changed) {
            saveRoles(roles, selected);
        }
        return roles;
    }

    public static void saveRoles(ArrayList<Role> roles) {
        getEditor().putString(KEY_ROLES, GSON.toJson(roles)).apply();
    }

    static void saveRoles(ArrayList<Role> roles, String selected) {
        getEditor().putString(KEY_ROLES, GSON.toJson(roles))
                .putString(KEY_SELECTED_ROLE, selected).apply();
    }

    public static ArrayList<Message> getConversationHistory(HistoryScope scope) {
        if (!getSaveHistory(scope)) return new ArrayList<>();
        return read(KEY_HISTORY + scope.suffix, new TypeToken<ArrayList<Message>>() {}.getType());
    }

    public static void saveConversationHistory(HistoryScope scope, ArrayList<Message> history) {
        if (!getSaveHistory(scope)) return;
        getEditor().putString(KEY_HISTORY + scope.suffix, GSON.toJson(history)).apply();
    }

    public static void clearConversationHistory(int account) {
        HistoryScope scope = historyScope(account, getSelectedService());
        SharedPreferences.Editor editor = getEditor().remove(KEY_HISTORY);
        if (scope != null && scope.isCurrent()) editor.remove(KEY_HISTORY + scope.suffix);
        editor.apply();
    }

    public static void clearConversationHistory() {
        clearConversationHistory(UserConfig.selectedAccount);
    }

    public static Service getSelectedService() {
        return getSelectedService(getServices());
    }

    static Service getSelectedService(ArrayList<Service> services) {
        if (services.isEmpty()) {
            return defaultService();
        }
        String selectedId = getSelectedServiceId();
        if (!TextUtils.isEmpty(selectedId)) {
            for (Service service : services) {
                if (Objects.equals(service.getId(), selectedId)) {
                    return service;
                }
            }
        }
        int legacyHash = getSelectedServiceHash();
        for (Service service : services) {
            if (service.getLegacyHash() == legacyHash) {
                setSelectedServiceId(service.getId());
                return service;
            }
        }
        return services.get(0);
    }

    public static void setSelectedServices(Service service) {
        if (service == null) {
            clearSelectedService();
            return;
        }
        getEditor()
                .putString(KEY_SELECTED_SERVICE_ID, service.getId())
                .putInt(KEY_SELECTED_SERVICE_HASH, service.getLegacyHash())
                .apply();
    }

    public static void clearSelectedService() {
        getEditor().remove(KEY_SELECTED_SERVICE_ID).remove(KEY_SELECTED_SERVICE_HASH).apply();
    }

    private static <T> ArrayList<T> read(String key, java.lang.reflect.Type type) {
        String raw = getPreferences().getString(key, null);
        if (TextUtils.isEmpty(raw)) {
            return new ArrayList<>();
        }
        try {
            ArrayList<T> parsed = GSON.fromJson(raw, type);
            if (parsed == null) {
                return new ArrayList<>();
            }
            parsed.removeIf(Objects::isNull);
            return parsed;
        } catch (Exception e) {
            FileLog.e("AiConfig: cannot read " + key, e);
            return new ArrayList<>();
        }
    }
}
