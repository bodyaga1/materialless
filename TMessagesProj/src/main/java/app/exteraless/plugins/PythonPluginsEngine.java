package app.exteraless.plugins;

import android.content.Context;
import android.view.View;

import com.chaquo.python.PyException;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.Components.UItem;

import app.exteraless.plugins.models.CustomSetting;

import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import app.exteraless.debug.PluginToggleTrace;

/**
 * Движок плагинов exteraless на Chaquopy. Загружает и выгружает модули,
 * передаёт события и вызывает хуки. Версия CPython задана в TMessagesProj/build.gradle.
 *
 * Вся Python-работа идёт через модуль-посредник {@code extera_utils.plugin_loader}
 * (лежит в src/main/python), который возвращает JSON-строки — так мост
 * не зависит от деталей конвертации Chaquopy.
 *
 * Потоки: старт интерпретатора и загрузка плагинов — на своём executor;
 * хуки зовутся синхронно из потока вызывающего (как у exteraGram), GIL их
 * сериализует. Если движок ещё не поднялся, хук возвращает DEFAULT.
 */
public class PythonPluginsEngine extends com.exteragram.messenger.plugins.PythonPluginsEngine {

    private static volatile PythonPluginsEngine instance;

    /**
     * Загруженные экземпляры BasePlugin по id — в форме exteraGram.
     * У нас они живут словарём на Python-стороне, но плагины каталога читают
     * именно это поле: {@code engine.pluginInstances.get(plugin_id)}.
     */
    public final ConcurrentHashMap<String, PyObject> pluginInstances = new ConcurrentHashMap<>();

    public ConcurrentHashMap<String, PyObject> getPluginInstances() {
        return pluginInstances;
    }

    /** Host publication identity, distinct even if a plugin reuses a Python
     * singleton object across two lifecycle loads. The public SDK map alone
     * is not a settings-generation authority. */
    static final class SettingsRuntime {
        final PyObject instance;
        SettingsRuntime(PyObject instance) { this.instance = instance; }
    }

    private final ConcurrentHashMap<String, SettingsRuntime> settingsRuntimes = new ConcurrentHashMap<>();

    SettingsRuntime getSettingsRuntime(String id) {
        return settingsRuntimes.get(id);
    }

    public static PythonPluginsEngine getInstance() {
        if (instance == null) {
            synchronized (PythonPluginsEngine.class) {
                if (instance == null) {
                    instance = new PythonPluginsEngine();
                }
            }
        }
        return instance;
    }

    private static final long ENGINE_WAIT_MS = 60_000;

    private volatile Thread engineThread;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "plugins-engine");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        engineThread = t;
        return t;
    });

    private volatile boolean started;
    private volatile boolean startFailed;
    private PyObject loader;

    private PythonPluginsEngine() {
    }

    public void runOnEngine(Runnable runnable) {
        executor.execute(runnable);
    }

    public boolean isOnEngineThread() {
        return Thread.currentThread() == engineThread;
    }

    static boolean isMainThread() {
        android.os.Looper main = android.os.Looper.getMainLooper();
        return main != null && main.getThread() == Thread.currentThread();
    }

    <T> T callOnEngine(Callable<T> task, T pending) {
        if (isOnEngineThread()) {
            try {
                return task.call();
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        if (isMainThread()) {
            executor.execute(() -> {
                try {
                    task.call();
                } catch (Throwable t) {
                    FileLog.e("PluginsEngine: lifecycle task failed", t);
                }
            });
            return pending;
        }
        Future<T> future = executor.submit(task);
        try {
            return future.get(ENGINE_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            FileLog.w("PluginsEngine: lifecycle task still running after " + ENGINE_WAIT_MS
                    + " ms, caller " + Thread.currentThread().getName() + " continues");
            return pending;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return pending;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new RuntimeException(cause);
        }
    }

    public boolean isStarted() {
        return started;
    }

    /**
     * Чей код лежит на питоновском стеке этого потока прямо сейчас.
     *
     * Нужно {@link PluginSinkGate}: колбэк, пришедший из Java, метки на потоке
     * не имеет, а владелец определяется только по кадрам. Зовётся редко —
     * лишь когда сработал сток и метки нет.
     */
    public String pluginFromPythonStack() {
        if (!started || loader == null) {
            return null;
        }
        try {
            PyObject owner = loader.callAttr("plugin_frame_owner");
            return owner == null ? null : owner.toJava(String.class);
        } catch (Throwable t) {
            return null;
        }
    }

    public String pathPermission(String pluginId, String path) {
        return pathPermission(pluginId, path, false);
    }

    public String pathPermission(String pluginId, String path, boolean write) {
        if (!started || loader == null) {
            return null;
        }
        try {
            PyObject permission = loader.callAttr("java_path_permission", pluginId, path, write);
            return permission == null ? null : permission.toJava(String.class);
        } catch (Throwable t) {
            return PluginPermissions.FILES;
        }
    }

    public String debugPythonStacks() {
        if (!started || loader == null) {
            return null;
        }
        return loader.callAttr("debug_python_stacks").toJava(String.class);
    }

    public interface StartCallback {
        void onStarted(boolean ok);
    }

    /** Идемпотентный запуск интерпретатора. Колбэк придёт на потоке executor'а. */
    public void ensureStarted(Context appContext, StartCallback callback) {
        if (PluginsController.getInstance().isReplacementRecoveryUnavailable()) {
            if (callback != null) callback.onStarted(false);
            return;
        }
        if (started || startFailed) {
            if (callback != null) {
                callback.onStarted(started);
            }
            return;
        }
        executor.execute(() -> {
            // Recovery may have become unavailable between queueing and execution.
            if (PluginsController.getInstance().isReplacementRecoveryUnavailable()) {
                if (callback != null) callback.onStarted(false);
                return;
            }
            try {
                if (!Python.isStarted()) {
                    long t0 = System.currentTimeMillis();
                    Python.start(new AndroidPlatform(appContext));
                    FileLog.d("PluginsEngine: Python started in " + (System.currentTimeMillis() - t0) + " ms");
                }
                Python.getInstance().getModule("sys").callAttr("setswitchinterval", 0.001);
                loader = Python.getInstance().getModule("extera_utils.plugin_loader");
                started = true;
                AndroidUtilities.runOnUIThread(PythonThreadState::pinCurrentThread);
                // Dev-сервер (порт 42690) — только в developer mode; реализован в plugin_loader.
                if (PluginsController.getInstance().isDeveloperMode()) {
                    try {
                        loader.callAttr("start_dev_server");
                    } catch (Throwable t) {
                        FileLog.e("PluginsEngine: dev server start failed", t);
                    }
                }
            } catch (Throwable t) {
                startFailed = true;
                FileLog.e("PluginsEngine: failed to start Python", t);
            }
            if (callback != null) {
                callback.onStarted(started);
            }
        });
    }

    /**
     * Что плагин может делать — статический разбор исходника перед установкой.
     * @return JSON {"network":["requests"],...} или null, если движок не поднят.
     */
    public String scanCapabilitiesJson(String path) {
        if (!started) {
            return null;
        }
        try {
            return loader.callAttr("scan_capabilities_json", path).toJava(String.class);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: capability scan failed", t);
            return null;
        }
    }

    public void setUnsafeMode(boolean value) {
        if (PluginSinkGate.refuseFromPlugin("setUnsafeMode", false)) {
            return;
        }
        if (!started) {
            return;
        }
        try {
            loader.callAttr("set_unsafe_mode", value);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: cannot push unsafe mode", t);
        }
    }

    // ---------- журнал наблюдений ----------

    /** Журнал Python-гейта по плагину (или по всем, если id == null). */
    public String getAuditJournalJson(String pluginId) {
        if (!started) {
            return null;
        }
        try {
            return loader.callAttr("get_audit_journal_json", pluginId, 100).toJava(String.class);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: audit journal read failed", t);
            return null;
        }
    }

    /** Счётчики по категориям: что плагин делал по факту. */
    public String getAuditProfileJson(String pluginId) {
        if (!started) {
            return null;
        }
        try {
            return loader.callAttr("get_audit_profile_json", pluginId).toJava(String.class);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: audit profile read failed", t);
            return null;
        }
    }

    /** Забыть наблюдения плагина (удаление плагина, сброс профиля). */
    public void forgetAudit(String pluginId) {
        if (PluginSinkGate.refuseFromPlugin("forgetAudit", false)) {
            return;
        }
        PluginAuditJournal.forget(pluginId);
        if (!started) {
            return;
        }
        try {
            loader.callAttr("forget_audit", pluginId);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: audit forget failed", t);
        }
    }

    // ---------- метаданные ----------

    /**
     * Прочитать метаданные .py-файла без его выполнения (AST на Python-стороне).
     * @return JSON {"ok":true,"meta":{...}} или {"ok":false,"error":"..."}; null при сбое моста.
     */
    public String readMetadataJson(String path) {
        if (!started) {
            return null;
        }
        try {
            return loader.callAttr("read_metadata_json", path).toJava(String.class);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: readMetadata failed for " + path, t);
            return null;
        }
    }

    /** Migration sources are private snapshots and must not populate metadata caches. */
    public String readMigrationMetadataJson(String path) {
        if (!started || loader == null) return null;
        try {
            return loader.callAttr("read_migration_metadata_json", path).toJava(String.class);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: migration metadata failed", t);
            return null;
        }
    }

    /** Parse a host-owned source snapshot without consulting any path/time cache. */
    String readMetadataJsonUncached(String path) {
        if (!started) return null;
        try {
            return loader.callAttr("read_metadata_json_uncached", path).toJava(String.class);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: uncached metadata read failed for " + path, t);
            return null;
        }
    }

    /**
     * Trusted preflight for imported Elyx/EAF packages before any metadata
     * parsing. The legacy archive reader may execute Python metadata/locale
     * files; this path accepts only static, bounded metadata and locale data.
     */
    public boolean isMigrationSafeArchive(String path) {
        if (!started || loader == null) {
            return false;
        }
        try {
            return loader.callAttr("is_migration_safe_archive", path).toJava(Boolean.class);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: migration archive preflight failed", t);
            return false;
        }
    }

    // ---------- жизненный цикл ----------

    /** Загрузить плагин (импорт модуля, инстанс BasePlugin, on_plugin_load). Синхронно. */
    public String loadPlugin(Plugin plugin) {
        if (PluginSinkGate.refuseFromPlugin("loadPlugin", true)) {
            return "{\"ok\":false,\"error\":\"not allowed\"}";
        }
        if (!PluginsController.getInstance().canLoadPlugin(plugin)) {
            return "{\"ok\":false,\"blockedByMode\":true,\"error\":\"plugin load disabled\"}";
        }
        retireSettingsRuntime(plugin.id);
        if (!started) {
            return "{\"ok\":false,\"error\":\"engine not started\"}";
        }
        boolean gateReady = false;
        try {
            gateReady = PluginSinkGate.install();
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: sink gate install failed", t);
        }
        if (!gateReady && PluginTrustLevel.getLevel(plugin.id) != PluginTrustLevel.TRUSTED) {
            return "{\"ok\":false,\"blockedByMode\":true,\"error\":\"Plugin security gate unavailable; restart required\"}";
        }
        PluginsWatchdog watchdog = PluginsController.getInstance().getWatchdog();
        // Загрузка — единственный заход, который пишется в маркер сразу.
        watchdog.notePluginEnter(plugin.id, true);
        final PluginToggleTrace trace = PluginToggleTrace.current();
        final String trialToken = PluginsController.getInstance().beginReplacementExecution(plugin.id);
        final boolean restoreTrial = PluginsController.getInstance().isRestoringReplacementExecution(trialToken);
        final boolean preservePip = PluginsController.getInstance().isPreservingPipReplacementExecution(trialToken);
        String result;
        try {
            if (trace != null) {
                trace.beforePython();
            }
            result = loader.callAttr("load_plugin", plugin.path, plugin.id, trialToken, restoreTrial, preservePip).toJava(String.class);
            if (trace != null) {
                trace.afterPython(result);
            }
        } catch (Throwable t) {
            watchdog.handlePluginError(plugin.id, t);
            return "{\"ok\":false,\"error\":" + quote(t.getMessage()) + "}";
        } finally {
            PluginsController.getInstance().endReplacementExecution(trialToken);
            watchdog.notePluginExit(plugin.id);
        }
        rememberInstance(plugin.id);
        return result;
    }

    private void rememberInstance(String pluginId) {
        try {
            // The loader's dictionary presence is authoritative. Never ask a
            // plugin instance to stringify itself to decide if it exists:
            // a legitimate __str__ can return "None" or raise.
            PyObject loaded = loader.callAttr("is_loaded", pluginId);
            PyObject value = loaded != null && Boolean.TRUE.equals(loaded.toJava(Boolean.class))
                    ? loader.callAttr("get_plugin_instance", pluginId) : null;
            publishSettingsRuntime(pluginId, value);
        } catch (Throwable t) {
            retireSettingsRuntime(pluginId);
            FileLog.e("PluginsEngine: cannot cache instance of " + pluginId, t);
        }
    }

    /**
     * Пересканировать каталог плагинов и выполнить колбэк. У exteraGram менеджеры
     * плагинов зовут это после установки или удаления файла:
     * {@code controller.engines.get("python").loadPlugins(callback)}.
     */
    public void loadPlugins(Object callback) {
        final Runnable done = callback instanceof Runnable ? () -> {
            try {
                ((Runnable) callback).run();
            } catch (Throwable t) {
                FileLog.e("PluginsEngine.loadPlugins: callback failed", t);
            }
        } : null;
        try {
            if (isMainThread()) {
                PluginsController.getInstance().rescanPlugins(done);
                return;
            }
            PluginsController.getInstance().rescanPlugins();
        } catch (Throwable t) {
            FileLog.e("PluginsEngine.loadPlugins: rescan failed", t);
        }
        if (done != null) {
            done.run();
        }
    }

    /** Выгрузить плагин (on_plugin_unload + очистка). Синхронно. */
    public void unload(Plugin plugin) {
        if (PluginSinkGate.refuseFromPlugin("unload", true)) {
            return;
        }
        if (plugin == null) {
            return;
        }
        unloadingPlugins.put(plugin.id, plugin);
        try {
            unloadPlugin(plugin.id);
        } finally {
            unloadingPlugins.remove(plugin.id);
        }
    }

    private final java.util.concurrent.ConcurrentHashMap<String, Plugin> unloadingPlugins = new java.util.concurrent.ConcurrentHashMap<>();

    public void unloadPlugin(String pluginId) {
        if (PluginSinkGate.refuseForeign(pluginId, "unloadPlugin")) {
            return;
        }
        if (pluginId == null) {
            return;
        }
        Plugin plugin = unloadingPlugins.get(pluginId);
        if (plugin == null) {
            plugin = PluginsController.getInstance().getPlugin(pluginId);
        }
        if (plugin == null) return;
        unloadPluginInternal(pluginId, plugin, false);
    }

    /** Host deferred OFF needs an actual retirement result, not the legacy
     * void ABI's best-effort cleanup. Never allow plugin-origin cleanup. */
    boolean unloadForDisable(String id, Plugin plugin) {
        if (id == null || PluginSinkGate.refuseFromPlugin("unloadForDisable", false)
                || !PluginsController.getInstance().ownsLifecycleMutation()) return false;
        if (plugin != null) unloadingPlugins.put(id, plugin);
        try {
            return unloadPluginInternal(id, plugin, true);
        } finally {
            if (plugin != null) unloadingPlugins.remove(id, plugin);
        }
    }

    private boolean unloadPluginInternal(String id, Plugin plugin, boolean verifyRetirement) {
        retireSettingsRuntime(id);
        releaseSettingsFactories(id);
        if (!started) {
            if (verifyRetirement) {
                if (plugin != null) plugin.loaded = false;
                pluginInstances.remove(id);
            }
            return verifyRetirement;
        }
        PluginsWatchdog watchdog = PluginsController.getInstance().getWatchdog();
        watchdog.notePluginEnter(id);
        final PluginToggleTrace trace = PluginToggleTrace.current();
        try {
            if (trace != null) {
                trace.beforePython();
            }
            PyObject result = loader.callAttr("unload_plugin", id);
            if (trace != null) {
                trace.afterPython(result == null ? null : result.toString());
            }
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: unload failed for " + id, t);
        } finally {
            watchdog.notePluginExit(id);
        }
        if (verifyRetirement) {
            try {
                // Python removes the record in _unload_record before calling
                // on_plugin_unload. An exception there need not imply a live
                // plugin, but a failed bridge/verification must not report OFF
                // completed or permit an explicit enable over an unknown record.
                PyObject loaded = loader.callAttr("is_loaded", id);
                if (loaded == null || !Boolean.FALSE.equals(loaded.toJava(Boolean.class))) return false;
            } catch (Throwable t) {
                FileLog.e("PluginsEngine: cannot verify disabled plugin " + id, t);
                return false;
            }
        }
        if (plugin != null) plugin.loaded = false;
        pluginInstances.remove(id);
        // Пункты меню плагина сняты вместе с ним — подменю надо пересобрать.
        PluginsController.getInstance().notifyMenuItemsUpdated();
        return true;
    }

    /** Полная деинсталляция на Python-стороне: pip-зависимости (refcount),
     *  вычистка elyx-экстракций. Звать ПОСЛЕ unloadPlugin. */
    public void uninstallPlugin(String pluginId) {
        if (PluginSinkGate.refuseFromPlugin("uninstallPlugin", true)) {
            return;
        }
        if (!started) {
            return;
        }
        final String cleanupToken = PluginsController.getInstance().currentUninstallCleanupToken(pluginId);
        if (cleanupToken == null) return;
        try {
            loader.callAttr("uninstall_plugin", pluginId, cleanupToken);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: uninstall cleanup failed for " + pluginId, t);
        }
    }

    // ---------- события и хуки (синхронно, из потока вызывающего) ----------

    public void callAppEvent(String pluginId, String event) {
        callAppEvent(pluginId, event, PluginsController.getInstance().runtimeDispatchEpoch());
    }

    void callAppEvent(String pluginId, String event, long epoch) {
        callHookAtEpoch(pluginId, "call_app_event", epoch, null, event);
    }

    public HookResult callSendMessageHook(String pluginId, int account, Object params) {
        return callSendMessageHook(pluginId, account, params, PluginsController.getInstance().runtimeDispatchEpoch());
    }

    HookResult callSendMessageHook(String pluginId, int account, Object params, long epoch) {
        PyObject result = callHookAtEpoch(pluginId, "call_send_message_hook", epoch, PluginPermissions.MESSAGES_SEND, account, params);
        return resultOfAtEpoch(result, epoch, pluginId, PluginPermissions.MESSAGES_SEND);
    }

    public HookResult callPreRequestHook(String pluginId, int account, String requestName, Object request) {
        return callPreRequestHook(pluginId, account, requestName, request, PluginsController.getInstance().runtimeDispatchEpoch());
    }

    HookResult callPreRequestHook(String pluginId, int account, String requestName, Object request, long epoch) {
        PyObject result = callHookAtEpoch(pluginId, "call_pre_request_hook", epoch, PluginPermissions.MESSAGES_READ, account, requestName, request);
        return resultOfAtEpoch(result, epoch, pluginId, PluginPermissions.MESSAGES_READ);
    }

    public HookResult callPostRequestHook(String pluginId, int account, String requestName, Object response, Object error) {
        return callPostRequestHook(pluginId, account, requestName, response, error, PluginsController.getInstance().runtimeDispatchEpoch());
    }

    HookResult callPostRequestHook(String pluginId, int account, String requestName, Object response, Object error, long epoch) {
        PyObject result = callHookAtEpoch(pluginId, "call_post_request_hook", epoch, PluginPermissions.MESSAGES_READ, account, requestName, response, error);
        return resultOfAtEpoch(result, epoch, pluginId, PluginPermissions.MESSAGES_READ);
    }

    public HookResult callUpdateHook(String pluginId, int account, String updateName, Object update) {
        return callUpdateHook(pluginId, account, updateName, update, PluginsController.getInstance().runtimeDispatchEpoch());
    }

    HookResult callUpdateHook(String pluginId, int account, String updateName, Object update, long epoch) {
        PyObject result = callHookAtEpoch(pluginId, "call_update_hook", epoch, PluginPermissions.MESSAGES_READ, account, updateName, update);
        return resultOfAtEpoch(result, epoch, pluginId, PluginPermissions.MESSAGES_READ);
    }

    public HookResult callUpdatesHook(String pluginId, int account, String containerName, Object updates) {
        return callUpdatesHook(pluginId, account, containerName, updates, PluginsController.getInstance().runtimeDispatchEpoch());
    }

    HookResult callUpdatesHook(String pluginId, int account, String containerName, Object updates, long epoch) {
        PyObject result = callHookAtEpoch(pluginId, "call_updates_hook", epoch, PluginPermissions.MESSAGES_READ, account, containerName, updates);
        return resultOfAtEpoch(result, epoch, pluginId, PluginPermissions.MESSAGES_READ);
    }

    // ---------- экран настроек плагина ----------

    /** @return JSON-список элементов настроек (ui.settings) с текущими значениями. */
    private static final long SETTINGS_JSON_TTL_MS = 500;
    private final java.util.concurrent.ConcurrentHashMap<String, Object[]> settingsJsonCache = new java.util.concurrent.ConcurrentHashMap<>();

    public void invalidateSettingsJson(String pluginId) {
        dropSettingsJson(pluginId);
    }

    public void releaseSettings(String pluginId) {
        dropSettingsJson(pluginId);
        if (!started || loader == null || pluginId == null) {
            return;
        }
        try {
            loader.callAttr("release_settings", pluginId);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: releaseSettings failed for " + pluginId, t);
        }
    }

    private void dropSettingsJson(String pluginId) {
        if (pluginId != null) {
            settingsJsonCache.remove(pluginId);
        }
    }

    /** Direct Elyx developer reload uses the same host lifecycle token, but
     * does not call Java loadPlugin/rememberInstance. Do not retain its old
     * instance or the old settings schema. No plugin method is called here. */
    void publishDeveloperSettingsRuntime(String id, PyObject instance) {
        publishSettingsRuntime(id, instance);
    }

    private void retireSettingsRuntime(String id) {
        settingsRuntimes.remove(id);
        dropSettingsJson(id);
    }

    private void publishSettingsRuntime(String id, PyObject instance) {
        retireSettingsRuntime(id);
        if (instance == null) {
            pluginInstances.remove(id);
        } else {
            pluginInstances.put(id, instance);
            settingsRuntimes.put(id, new SettingsRuntime(instance));
        }
    }

    private boolean isSettingsRuntimeCurrent(String id, SettingsRuntime runtime, long epoch) {
        return started && runtime != null && settingsRuntimes.get(id) == runtime
                && pluginInstances.get(id) == runtime.instance
                && PluginsController.getInstance().isPluginRuntimeDispatchAllowed(id, epoch);
    }

    public String getSettingsJson(String pluginId) {
        if (pluginId == null) return null;
        final long epoch = PluginsController.getInstance().runtimeDispatchEpoch();
        final SettingsRuntime runtime = getSettingsRuntime(pluginId);
        if (!isSettingsRuntimeCurrent(pluginId, runtime, epoch)) return null;
        Object[] cached = settingsJsonCache.get(pluginId);
        long now = android.os.SystemClock.elapsedRealtime();
        if (cached != null && cached[2] == runtime && now - (Long) cached[1] < SETTINGS_JSON_TTL_MS
                && isSettingsRuntimeCurrent(pluginId, runtime, (Long) cached[3])) {
            return (String) cached[0];
        }
        PluginsWatchdog watchdog = PluginsController.getInstance().getWatchdog();
        watchdog.notePluginEnter(pluginId);
        String previous = PluginRuntime.enter(pluginId);
        try {
            if (!isSettingsRuntimeCurrent(pluginId, runtime, epoch)) return null;
            PyObject result = loader.callAttr("get_settings_json", pluginId, epoch, runtime.instance);
            String json = result == null ? null : result.toJava(String.class);
            if (!isSettingsRuntimeCurrent(pluginId, runtime, epoch)) return null;
            if (json != null && !"null".equals(json)) {
                // Even if retirement races this put, no new-generation cache
                // hit can accept the retired identity or epoch.
                settingsJsonCache.put(pluginId, new Object[]{json, now, runtime, epoch});
            }
            return json;
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: getSettingsJson failed for " + pluginId, t);
            return null;
        } finally {
            PluginRuntime.exit(previous);
            watchdog.notePluginExit(pluginId);
        }
    }

    public android.view.View getSettingsCustomView(String pluginId, String viewId,
                                                   android.content.Context context) {
        Object content = getSettingsCustomContent(pluginId, viewId, context);
        return content instanceof android.view.View ? (android.view.View) content : null;
    }

    public Object getSettingsCustomContent(String pluginId, String viewId,
                                           android.content.Context context) {
        final long epoch = PluginsController.getInstance().runtimeDispatchEpoch();
        if (!started || !PluginsController.getInstance().isPluginRuntimeDispatchAllowed(pluginId, epoch)) {
            return null;
        }
        PluginsWatchdog watchdog = PluginsController.getInstance().getWatchdog();
        watchdog.notePluginEnter(pluginId);
        String previous = PluginRuntime.enter(pluginId);
        try {
            if (!PluginsController.getInstance().isPluginRuntimeDispatchAllowed(pluginId, epoch)) return null;
            PyObject result = loader.callAttr("get_custom_setting_view", pluginId, viewId, context, epoch);
            if (!PluginsController.getInstance().isPluginRuntimeDispatchAllowed(pluginId, epoch)) return null;
            Object content = result == null ? null : result.toJava(Object.class);
            if (content instanceof CustomSetting) {
                CustomSetting setting = (CustomSetting) content;
                CustomSetting.Factory<?> factory = setting.getFactory();
                if (factory == null) {
                    return setting.getItem();
                }
                if (!PluginsController.getInstance().isPluginRuntimeDispatchAllowed(pluginId, epoch)) return null;
                registerSettingsFactory(pluginId, factory);
                UItem item = factory.create(PluginsController.getInstance().getPlugin(pluginId),
                        setting, setting.getFactoryArgs());
                if (item != null) {
                    item.settingItem = setting;
                }
                return item;
            }
            return content;
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: getSettingsCustomContent failed for " + pluginId, t);
            return null;
        } finally {
            PluginRuntime.exit(previous);
            watchdog.notePluginExit(pluginId);
        }
    }

    private final ConcurrentHashMap<String, java.util.Set<Class<?>>> settingsFactories = new ConcurrentHashMap<>();

    private void registerSettingsFactory(String pluginId, CustomSetting.Factory<?> factory) {
        if (pluginId != null) {
            settingsFactories.computeIfAbsent(pluginId, k -> ConcurrentHashMap.newKeySet()).add(factory.getClass());
        }
        UItem.UItemFactory.refresh(factory);
    }

    private void releaseSettingsFactories(String pluginId) {
        if (pluginId == null) {
            return;
        }
        java.util.Set<Class<?>> classes = settingsFactories.remove(pluginId);
        if (classes == null || classes.isEmpty()) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            for (Class<?> factoryClass : classes) {
                UItem.UItemFactory.unregister(factoryClass);
            }
        });
    }

    public boolean dispatchSettingsCustomClick(String pluginId, UItem item, View view, boolean longClick) {
        final long epoch = PluginsController.getInstance().runtimeDispatchEpoch();
        if (!started || !PluginsController.getInstance().isPluginRuntimeDispatchAllowed(pluginId, epoch)
                || item == null || !(item.settingItem instanceof CustomSetting)) {
            return false;
        }
        CustomSetting.Factory<?> factory = ((CustomSetting) item.settingItem).getFactory();
        Plugin plugin = PluginsController.getInstance().getPlugin(pluginId);
        if (factory == null || plugin == null) {
            return false;
        }
        PluginsWatchdog watchdog = PluginsController.getInstance().getWatchdog();
        watchdog.notePluginEnter(pluginId);
        String previous = PluginRuntime.enter(pluginId);
        try {
            if (!PluginsController.getInstance().isPluginRuntimeDispatchAllowed(pluginId, epoch)) return false;
            if (longClick) {
                factory.onLongClick(plugin, item, view);
            } else {
                factory.onClick(plugin, item, view);
            }
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: custom setting click failed for " + pluginId, t);
        } finally {
            PluginRuntime.exit(previous);
            watchdog.notePluginExit(pluginId);
        }
        return true;
    }

    public void notifySettingChanged(String pluginId, String key, String jsonValue) {
        dropSettingsJson(pluginId);
        callSimple(pluginId, "notify_setting_changed", key, jsonValue);
    }

    boolean tryNotifySettingChanged(PluginsController.SettingsAdmission admission, String key,
                                    String jsonValue) {
        PluginsController controller = PluginsController.getInstance();
        if (!controller.isPluginSettingsAdmissionCurrent(admission)) return false;
        dropSettingsJson(admission.id);
        try {
            PyObject result = callHookAtEpoch(admission.id, "try_notify_setting_changed",
                    admission.epoch, null, key, jsonValue, admission.runtime.instance);
            return result != null && Boolean.TRUE.equals(result.toJava(Boolean.class))
                    && controller.isPluginSettingsAdmissionCurrent(admission);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: settings edit acknowledgment failed", t);
            return false;
        } finally {
            // Callback code can read/refresh settings while changing them.
            // Rebind after it returns, including normalized or rejected writes.
            dropSettingsJson(admission.id);
        }
    }

    /** Only the authenticated host replacement lifecycle uses these private refs. */
    boolean beginPipPreserveLease(String token) {
        if (!started || PluginSinkGate.refuseFromPlugin("beginPipPreserveLease", false)) return false;
        try {
            PyObject result = loader.callAttr("begin_pip_preserve_lease", token);
            return result != null && result.toBoolean();
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: cannot acquire plugin dependency preservation lease", t);
            return false;
        }
    }

    boolean endPipPreserveLease(String token) {
        if (!started || PluginSinkGate.refuseFromPlugin("endPipPreserveLease", false)) return false;
        try {
            PyObject result = loader.callAttr("end_pip_preserve_lease", token);
            return result != null && result.toBoolean();
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: cannot release plugin dependency preservation lease", t);
            return false;
        }
    }

    String snapshotPipReferences(String pluginId) {
        if (!started || PluginSinkGate.refuseFromPlugin("snapshotPipReferences", false)) return null;
        try {
            return loader.callAttr("snapshot_pip_references", pluginId).toJava(String.class);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: cannot snapshot plugin dependencies", t);
            return null;
        }
    }

    boolean restorePipReferences(String pluginId, String snapshot) {
        if (!started || PluginSinkGate.refuseFromPlugin("restorePipReferences", false)) return false;
        try {
            loader.callAttr("restore_pip_references", pluginId, snapshot);
            return true;
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: cannot restore plugin dependencies", t);
            return false;
        }
    }

    public void invalidateSettingsMirror(String pluginId) {
        dropSettingsJson(pluginId);
        if (!started) {
            return;
        }
        try {
            loader.callAttr("invalidate_settings_mirror", pluginId);
        } catch (Throwable t) {
            FileLog.e("PluginsEngine: cannot invalidate the settings mirror of " + pluginId, t);
        }
    }

    public void dispatchSettingClick(String pluginId, String callbackId, android.view.View view) {
        dropSettingsJson(pluginId);
        callSimple(pluginId, "dispatch_setting_click", callbackId, view);
    }

    // ---------- внутреннее ----------

    private void callSimple(String pluginId, String method, Object... args) {
        callHook(pluginId, method, args);
    }

    private PyObject callHook(String pluginId, String method, Object... args) {
        return callHookAtEpoch(pluginId, method, PluginsController.getInstance().runtimeDispatchEpoch(), null, args);
    }

    private PyObject callHookAtEpoch(String pluginId, String method, long epoch, String permission, Object... args) {
        PluginsController controller = PluginsController.getInstance();
        if (!started || !controller.isPluginRuntimeDispatchAllowed(pluginId, epoch) || !hasHookPermission(pluginId, permission) || org.telegram.ui.Wallet.WalletPluginFreeze.isFrozen()) {
            return null;
        }
        PluginsWatchdog watchdog = PluginsController.getInstance().getWatchdog();
        watchdog.notePluginEnter(pluginId);
        String previousRuntime = PluginRuntime.enter(pluginId);
        try {
            Object[] callArgs = new Object[args.length + 2];
            callArgs[0] = pluginId;
            System.arraycopy(args, 0, callArgs, 1, args.length);
            callArgs[callArgs.length - 1] = epoch;
            if (!controller.isPluginRuntimeDispatchAllowed(pluginId, epoch) || !hasHookPermission(pluginId, permission)) return null;
            PyObject result = loader.callAttr(method, callArgs);
            // An already entered callback cannot be interrupted. Do not apply a
            // late returned hook result after the user has switched the engine off.
            return controller.isPluginRuntimeDispatchAllowed(pluginId, epoch) && hasHookPermission(pluginId, permission) ? result : null;
        } catch (Throwable t) {
            if (controller.isPluginRuntimeDispatchAllowed(pluginId, epoch) && hasHookPermission(pluginId, permission)) watchdog.handlePluginError(pluginId, t);
            else FileLog.e("PluginsEngine: stale runtime callback failed for " + pluginId, t);
            return null;
        } finally {
            PluginRuntime.exit(previousRuntime);
            watchdog.notePluginExit(pluginId);
        }
    }

    private static boolean hasHookPermission(String pluginId, String permission) {
        return permission == null || PluginPermissions.has(pluginId, permission);
    }

    private static HookResult resultOfAtEpoch(PyObject result, long epoch, String pluginId, String permission) {
        PluginsController controller = PluginsController.getInstance();
        if (!controller.isPluginRuntimeDispatchAllowed(pluginId, epoch) || !hasHookPermission(pluginId, permission)) return HookResult.DEFAULT;
        HookResult parsed = resultOf(result);
        return controller.isPluginRuntimeDispatchAllowed(pluginId, epoch) && hasHookPermission(pluginId, permission) ? parsed : HookResult.DEFAULT;
    }

    private static HookResult resultOf(PyObject result) {
        if (result == null) {
            return HookResult.DEFAULT;
        }
        try {
            PyObject strategyObject = result.get("strategy");
            if (strategyObject != null) {
                HookResult.Strategy strategy = HookResult.Strategy.fromString(strategyObject.toJava(String.class));
                PyObject value = result.get("value");
                PyObject error = result.get("error");
                return new HookResult(strategy,
                        value == null ? null : value.toJava(Object.class),
                        error == null ? null : error.toJava(Object.class));
            }
            HookResult.Strategy strategy = HookResult.Strategy.fromString(result.toJava(String.class));
            return strategy == HookResult.Strategy.DEFAULT ? HookResult.DEFAULT : new HookResult(strategy);
        } catch (ClassCastException | PyException e) {
            FileLog.e("PluginsEngine: invalid hook strategy", e);
        }
        return HookResult.DEFAULT;
    }

    private static String quote(String s) {
        if (s == null) {
            return "\"unknown error\"";
        }
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
