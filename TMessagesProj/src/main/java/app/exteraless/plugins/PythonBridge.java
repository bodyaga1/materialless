package app.exteraless.plugins;

import com.exteragram.messenger.utils.AppUtils;

import org.telegram.messenger.FileLog;

/**
 * Статические методы, которые Python-SDK зовёт через Chaquopy
 * ({@code from app.exteraless.plugins import PythonBridge}).
 *
 * Мост намеренно узкий: через него ходят только String/int/boolean
 * (сложные значения — JSON-строками, кодирует/декодирует Python-сторона).
 * Вся логика — в {@link PluginsController}, этот класс только фасад,
 * безопасный для вызова из интерпретатора.
 */
public final class PythonBridge {

    private PythonBridge() {
    }

    private static PluginsController controller() {
        return PluginsController.getInstance();
    }

    // ---------- настройки плагина ----------

    /** @return JSON-значение настройки или null, если не сохранена. */
    public static String getSetting(String pluginId, String key) {
        return controller().getPluginSettingJson(pluginId, key);
    }

    public static void setSetting(String pluginId, String key, String jsonValue, boolean reloadSettings) {
        controller().setPluginSettingJson(pluginId, key, jsonValue, reloadSettings);
    }

    /** Checked write for an admitted settings UI callback; the SDK void ABI remains intact. */
    public static boolean setSettingChecked(String pluginId, String key, String jsonValue,
                                            boolean reloadSettings, long epoch) {
        return controller().setPluginSettingJsonChecked(pluginId, key, jsonValue, reloadSettings, epoch);
    }

    /** Checked bulk SDK write; replacement and merge retain their distinct meanings. */
    public static boolean writeSettingsChecked(String pluginId, String json, boolean replace,
                                               boolean reloadSettings, long epoch) {
        return controller().writePluginSettingsJsonChecked(pluginId, json, replace, reloadSettings, epoch);
    }

    /** @return JSON-объект всех настроек плагина. */
    public static String exportSettings(String pluginId) {
        return controller().exportPluginSettings(pluginId);
    }

    public static void importSettings(String pluginId, String json, boolean reloadSettings) {
        controller().importPluginSettings(pluginId, json, reloadSettings);
    }

    /** Полная перезапись: нужна модулю plugin_settings, чтобы удалять ключи. */
    public static void replaceSettings(String pluginId, String json) {
        controller().replacePluginSettings(pluginId, json);
    }

    public static void clearSettings(String pluginId, boolean reloadSettings) {
        controller().clearPluginSettingsPreferences(pluginId, reloadSettings);
    }

    // ---------- логирование ----------

    public static void log(String pluginId, String message) {
        FileLog.d("[plugin:" + pluginId + "] " + message);
        PluginLog.append(pluginId, "I", message);
        AppUtils.logPlugin(message);
    }

    public static void logStream(String pluginId, String level, String message) {
        PluginLog.append(pluginId, level, message);
    }

    // ---------- регистрация хуков ----------

    public static void addRequestHook(String pluginId, String requestName, boolean matchSubstring, int priority) {
        controller().registerRequestHook(pluginId, requestName, matchSubstring, priority);
    }

    public static void addSendMessageHook(String pluginId, int priority) {
        controller().registerSendMessageHook(pluginId, priority);
    }

    public static void removeRequestHook(String pluginId, String requestName) {
        controller().unregisterRequestHook(pluginId, requestName);
    }

    public static void removeSendMessageHook(String pluginId) {
        controller().unregisterSendMessageHook(pluginId);
    }

    // ---------- меню ----------

    /** @return item_id пункта меню. onClick зовётся с Map-контекстом меню. */
    public static String addMenuItem(String pluginId, String jsonMenuItem,
                                     com.chaquo.python.PyObject onClick) {
        return addMenuItem(pluginId, jsonMenuItem, onClick, null);
    }

    public static String addMenuItem(String pluginId, String jsonMenuItem,
                                     com.chaquo.python.PyObject onClick,
                                     com.chaquo.python.PyObject onLongClick) {
        return controller().registerMenuItem(pluginId, jsonMenuItem, onClick, onLongClick);
    }

    public static void removeMenuItem(String pluginId, String itemId) {
        controller().removeMenuItem(pluginId, itemId);
    }

    // ---------- прочее ----------

    public static boolean hasPermission(String pluginId, String permission) {
        return PluginPermissions.has(pluginId, permission);
    }

    public static boolean checkPermission(String pluginId, String permission, String what) {
        return PluginPermissions.check(pluginId, permission, what);
    }

    public static void noteOverlayDenied(String pluginId) {
        PluginDenialNotice.noteOverlay(pluginId);
    }

    public static boolean isUnsafeMode() {
        return PluginPermissions.isUnsafeMode();
    }

    /** Абсолютный путь к каталогу плагинов (filesDir/plugins). */
    public static String getPluginsDir() {
        return controller().getPluginsDir().getAbsolutePath();
    }

    public static String getElyxGeneration(String pluginId) {
        return controller().getElyxGeneration(pluginId);
    }

    public static boolean commitElyxGeneration(String pluginId, String digest, String generation, String trialToken) {
        return controller().commitElyxGeneration(pluginId, digest, generation, trialToken);
    }

    /** Hold the same lifecycle-mutation lock used by installation/replacement. */
    public static String beginDeveloperMutation(String pluginId) {
        return controller().beginDeveloperMutation(pluginId);
    }

    public static void endDeveloperMutation(String token) {
        controller().endDeveloperMutation(token);
    }

    /** Complete the authenticated direct developer reload with its actual Python record. */
    public static boolean endDeveloperMutationWithRuntime(String token, String pluginId,
                                                          com.chaquo.python.PyObject instance) {
        return controller().endDeveloperMutationWithRuntime(token, pluginId, instance);
    }

    /** Read-only last-mile runtime admission for SDK callbacks. */
    public static boolean isRuntimeDispatchAllowed() {
        return controller().isRuntimeDispatchAllowed();
    }

    public static long runtimeDispatchEpoch() {
        return controller().runtimeDispatchEpoch();
    }

    public static boolean isPluginRuntimeDispatchAllowed(String pluginId, long epoch) {
        return controller().isPluginRuntimeDispatchAllowed(pluginId, epoch);
    }

    public static boolean isPluginCallbackGenerationCurrent(String pluginId, long createdEpoch) {
        return controller().isPluginCallbackGenerationCurrent(pluginId, createdEpoch);
    }

    public static boolean isRuntimeDispatchAllowed(long epoch) {
        return controller().isRuntimeDispatchAllowed(epoch);
    }

    public static boolean isPipMutationBlocked() {
        return controller().isPipMutationBlocked();
    }

    public static boolean isUninstallCleanupAuthorized(String pluginId, String token) {
        return controller().isUninstallCleanupAuthorized(pluginId, token);
    }

    /** Exact-source validation; no Python callbacks or mutable grants. */
    public static String checkExecutionPolicy(String pluginId, String path, String digest,
                                              boolean managed, boolean lifecycle, String app,
                                              String sdk, boolean beta, String requires, String trialToken) {
        return controller().checkExecutionPolicy(pluginId, path, digest, managed, lifecycle, app, sdk, beta, requires, trialToken);
    }

    /** Cached-only admission; fresh import and execution must use checkExecutionPolicy. */
    public static String checkCachedElyxExecutionPolicy(String pluginId, String path, String digest,
                                                        String generation, long epoch, String app, String sdk,
                                                        boolean beta, String requires) {
        return controller().checkCachedElyxExecutionPolicy(pluginId, path, digest, generation, epoch, app, sdk, beta, requires);
    }

    public static long refreshCachedElyxExecutionEpoch(String pluginId, String path, String digest,
                                                        String generation, long oldEpoch, String app, String sdk,
                                                        boolean beta, String requires) {
        return controller().refreshCachedElyxExecutionEpoch(pluginId, path, digest, generation, oldEpoch, app, sdk, beta, requires);
    }

    public static boolean requiresExactAppReview(String app, String sdk) {
        return PluginVersionRequirements.canApproveAppMinimum(app, sdk);
    }

    /** Версия нашего SDK (для проверки __sdk_version__). */
    public static String getSdkVersion() {
        return PluginsConstants.SDK_VERSION;
    }

    /** Попросить открытый экран настроек плагина перестроиться. */
    public static void reloadSettingsScreen(String pluginId) {
        controller().reloadSettingsScreen(pluginId);
    }
}
