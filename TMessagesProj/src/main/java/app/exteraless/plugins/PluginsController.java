package app.exteraless.plugins;

import android.content.Context;
import android.content.SharedPreferences;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

import app.exteraless.debug.PluginToggleTrace;

/**
 * Реестр и фасад движка плагинов. Аналог PluginsController.java exteraGram (1842 строки),
 * упрощённо: без диалогов установки из чата, без pip, без автообновлений SDK.
 *
 * Обязанности:
 *  - сканирование filesDir/plugins, чтение метаданных (через движок, AST);
 *  - установка/удаление/включение/выключение/перезагрузка;
 *  - per-plugin хранилище настроек (JSON-значения в plugin_settings_<id>);
 *  - реестры хуков (send_message, pre/post request) и меню;
 *  - диспетчер событий приложения и хуков в PythonPluginsEngine;
 *  - watchdog + safe mode.
 */
public class PluginsController extends com.exteragram.messenger.plugins.PluginsController {

    private static volatile PluginsController instance;

    public static PluginsController peekInstance() {
        return instance;
    }

    public static PluginsController getInstance() {
        if (instance == null) {
            synchronized (PluginsController.class) {
                if (instance == null) {
                    instance = new PluginsController();
                }
            }
        }
        return instance;
    }

    private Context appContext;
    private SharedPreferences preferences;
    private PluginsWatchdog watchdog;

    /**
     * ConcurrentHashMap, а не LinkedHashMap: карта отдаётся плагинам наружу
     * через шим {@code com.exteragram.messenger.plugins.PluginsController.plugins},
     * и они читают её из своих потоков параллельно с пересканированием.
     * Порядок вставки здесь не нужен — список плагинов сортируется по имени в UI.
     * У exteraGram это поле тоже ConcurrentHashMap.
     */
    public final Map<String, Plugin> plugins = new ConcurrentHashMap<>();

    private final Map<String, String> knownPaths = new ConcurrentHashMap<>();
    // Error rows are file identities, never executable plugin IDs or permission targets.
    private static final class MalformedSource {
        final String path, cleanupId, digest;
        MalformedSource(String path, String cleanupId, String digest) {
            this.path = path;
            this.cleanupId = cleanupId;
            this.digest = digest;
        }
    }
    private volatile Map<String, MalformedSource> malformedSources = Collections.emptyMap();
    private volatile Map<String, Set<String>> scannedIdentityPaths = Collections.emptyMap();
    // Retain a once-verified host path's previous ID while that file remains
    // malformed. Removing its runtime row must not erase negative ownership evidence.
    private volatile Map<String, String> verifiedSourceOwners = Collections.emptyMap();

    private static final java.util.regex.Pattern PLUGIN_ID =
            java.util.regex.Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,31}$");
    /** pluginId -> приоритет. */
    private final Map<String, Integer> sendMessageHooks = new ConcurrentHashMap<>();
    /** requestName -> список pluginId (точное совпадение). */
    private final Map<String, List<String>> requestHooks = new ConcurrentHashMap<>();
    /** подстрока -> список pluginId. */
    private final Map<String, List<String>> requestHooksSubstring = new ConcurrentHashMap<>();
    /** updateName (TL_update*) -> список pluginId. */
    private final Map<String, List<String>> updateHooks = new ConcurrentHashMap<>();
    /** имя контейнера апдейтов (TL_updates и т.п.) -> список pluginId. */
    private final Map<String, List<String>> updatesContainerHooks = new ConcurrentHashMap<>();

    private final Map<String, Integer> hookPriorities = new ConcurrentHashMap<>();
    private final HookTargetCache sendTargetsCache = new HookTargetCache();
    private final HookTargetCache requestTargetsCache = new HookTargetCache();
    private final Map<String, String> metadataJsonCache = new ConcurrentHashMap<>();
    private final HookTargetCache updateTargetsCache = new HookTargetCache();
    private final HookTargetCache updatesTargetsCache = new HookTargetCache();

    private final List<MenuItemRecord> menuItems = Collections.synchronizedList(new ArrayList<>());
    /** Слушатель открытого экрана настроек плагина. */
    private final Map<String, List<Runnable>> settingsReloadListeners = new ConcurrentHashMap<>();

    private final ExecutorService fileExecutor = Executors.newSingleThreadExecutor(r ->
            new Thread(r, "plugins-io"));
    private final Set<String> pendingMalformedUninstalls = ConcurrentHashMap.newKeySet();
    private final Set<String> pendingInstalledUninstalls = ConcurrentHashMap.newKeySet();
    private final Object reloadMonitor = new Object();
    private final Map<String, List<Utilities.Callback<ReloadResult>>> pendingReloads = new java.util.LinkedHashMap<>();
    private boolean reloadQueued;

    // User disable intent outlives a busy install/reload. Never hold this
    // monitor across arbitrary plugin code or wait for lifecycle ownership.
    private final Object disableMonitor = new Object();
    private final Map<String, PendingDisable> pendingDisables = new java.util.LinkedHashMap<>();
    private boolean disableQueued;
    private final Map<String, Long> disableGenerations = new ConcurrentHashMap<>();
    private static final class ToggleCompletion {
        final Utilities.Callback<String> callback;
        final PluginToggleTrace trace;
        ToggleCompletion(Utilities.Callback<String> callback, PluginToggleTrace trace) {
            this.callback = callback;
            this.trace = trace;
        }
    }
    private static final class PendingDisable {
        final Plugin requested;
        final List<ToggleCompletion> completions = new ArrayList<>();
        final PluginToggleTrace trace;
        PendingDisable(Plugin requested, PluginToggleTrace trace) {
            this.requested = requested;
            this.trace = trace;
        }
    }


    private volatile boolean initialized;
    // Lifecycle mutation is single-owner during replacement. UI callers never block on Python.
    private final ReentrantLock lifecycleMutation = new ReentrantLock();
    private volatile String replacingPluginId;
    private static final class InstallationTrial {
        final String id, digest;
        final boolean restoring, preservePip;
        InstallationTrial(String id, String digest) { this(id, digest, false, false); }
        InstallationTrial(String id, String digest, boolean restoring) { this(id, digest, restoring, false); }
        InstallationTrial(String id, String digest, boolean restoring, boolean preservePip) {
            this.id = id; this.digest = digest; this.restoring = restoring; this.preservePip = preservePip;
        }
    }
    private volatile InstallationTrial installationTrial;

    /** Exact staged digest for the currently authorized host install, not user approval. */
    String installationTrialDigest(String id) {
        InstallationTrial trial = installationTrial;
        return trial != null && trial.id.equals(id) ? trial.digest : null;
    }
    private final Object replacementSettingsMonitor = new Object();
    private final Object runtimeModeMonitor = new Object();
    private volatile boolean unloadPending;
    private volatile boolean unloadingAll;
    private final AtomicBoolean unloadQueued = new AtomicBoolean();
    // A single admission sequence, with separate retirement floors for
    // whole-runtime transitions and each explicitly disabled plugin.
    private final AtomicLong runtimeDispatchEpoch = new AtomicLong();
    private final AtomicLong runtimeModeEpoch = new AtomicLong();
    private volatile boolean rescanLoadPending;
    private final AtomicBoolean rescanLoadQueued = new AtomicBoolean();
    // The initial app-start event belongs to the runtime admitted at startup,
    // not to a later OFF->ON generation. Discovery itself can still be deferred.
    private final AtomicLong pendingStartupLoadEpoch = new AtomicLong(-1);
    // Interpreter startup is forbidden even before init has published its prefs.
    private volatile boolean replacementRecoveryPending = true;
    private volatile boolean replacementRecoveryBlocked;

    boolean isReplacementSourceAvailable(String pluginId) {
        return !isReplacementRecoveryUnavailable()
                && (!java.util.Objects.equals(replacingPluginId, pluginId) || lifecycleMutation.isHeldByCurrentThread());
    }

    public boolean isReplacementRecoveryUnavailable() {
        return replacementRecoveryPending || replacementRecoveryBlocked;
    }

    public boolean isReplacementRecoveryPending() {
        return replacementRecoveryPending;
    }

    private void blockReplacementRecovery(Throwable error) {
        replacementRecoveryBlocked = true;
        advanceRuntimeModeEpoch();
        FileLog.e("PluginsController: plugin replacement recovery required; plugin engine blocked until restart", error);
    }


    private PluginsController() {
    }

    // ---------- init ----------

    /** Вызывается из ApplicationLoader.onCreate. Быстрый: тяжёлое уходит в фон. */
    public synchronized void init(Context context) {
        if (PluginSinkGate.refuseFromPlugin("init", true)) {
            return;
        }
        if (initialized) {
            return;
        }
        replacementRecoveryPending = true;
        initialized = true;
        appContext = context.getApplicationContext();
        preferences = appContext.getSharedPreferences(PluginsConstants.PREFS_NAME, Context.MODE_PRIVATE);
        PluginGrantStore.get();
        watchdog = new PluginsWatchdog(preferences);
        getPluginsDir().mkdirs();
        // Never publish the engine-ready gate until the recovery scan itself
        // has verified the journal root, even on a fresh startup with no journals.
        final File journalRoot = PluginReplacementState.root(appContext);
        fileExecutor.execute(() -> {
            try {
                File parent = journalRoot.getParentFile();
                if (parent == null || !parent.isDirectory()) throw new java.io.IOException("replacement recovery directory unavailable");
                PluginReplacementJournal.recoverAll(journalRoot, getPluginsDir(), PluginReplacementState.DISK,
                        state -> PluginReplacementState.restore(appContext, state));
                PluginReplacementState.finishForcedDisableRecovery(preferences);
                PluginReplacementState.reapElyxArtifactsAtStartup(appContext);
            } catch (Throwable t) {
                blockReplacementRecovery(t);
            } finally {
                // The UI continuation still has to settle watchdog crash/safe-mode
                // decisions; the interpreter gate stays closed until that is done.
                AndroidUtilities.runOnUIThread(this::continueInitialPluginStartup);
            }
        });
    }

    private void continueInitialPluginStartup() {
        boolean startEngine = false;
        try {
            if (replacementRecoveryBlocked || preferences == null) return;
            // isEngineEnabled() intentionally reports false until THIS continuation
            // finishes. Read the stored preference without opening the gate early.
            boolean engineRequested = preferences.getBoolean(PluginsConstants.KEY_ENGINE_ENABLED, false);
            String crashed = watchdog.recoverAfterCrash();
            if (crashed != null) {
                FileLog.e("PluginsController: disabled crashed plugin " + crashed);
            }
            if (watchdog.consumeEarlyCrashLoop() && !isSafeMode()) {
                preferences.edit()
                        .putBoolean(PluginsConstants.KEY_SAFE_MODE, true)
                        .putBoolean(PluginsConstants.KEY_SAFE_MODE_AUTO, true)
                        .apply();
                FileLog.e("PluginsController: repeated crashes right after launch, starting in safe mode");
            }
            // Settle crash decisions even when the master switch is off, so a later
            // manual enable cannot bypass a previously recorded crash/safe-mode decision.
            if (!engineRequested) return;
            if (!isSafeMode() && hasEnabledPlugin()) {
                app.exteraless.plugins.xposed.XposedHooks.ensureReady();
            }
            watchdog.scheduleEarlyCrashReset();
            // Планировщик детекта зависаний живёт столько же, сколько движок.
            watchdog.start();
            startEngine = true;
        } catch (Throwable t) {
            blockReplacementRecovery(t);
        } finally {
            replacementRecoveryPending = false;
            // An already open manager must leave its recovery UI even if the
            // saved master switch is off or recovery has failed closed.
            notifyPluginsChanged();
        }
        if (!startEngine) return;
        final long startupEpoch = runtimeDispatchEpoch();
        PythonPluginsEngine.getInstance().ensureStarted(appContext, ok -> {
            if (ok) {
                if (isEngineEnabled()) {
                    pendingStartupLoadEpoch.set(startupEpoch);
                    rescanAndLoadEnabled();
                }
            } else {
                notifyPluginsChanged();
            }
        });
    }

    private boolean hasEnabledPlugin() {
        for (java.util.Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            if (entry.getKey().startsWith(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX)
                    && Boolean.TRUE.equals(entry.getValue())) {
                return true;
            }
        }
        return false;
    }

    public static void warmUpHooks(Context context) {
        PluginSinkGate.seedThreadOrigin();
        final SharedPreferences prefs = context.getSharedPreferences(PluginsConstants.PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(PluginsConstants.KEY_ENGINE_ENABLED, false) || prefs.getBoolean(PluginsConstants.KEY_SAFE_MODE, false)) {
            return;
        }
        if (hasEnabledPlugin(prefs)) {
            app.exteraless.plugins.xposed.XposedHooks.ensureReady();
        }
    }

    private static boolean hasEnabledPlugin(SharedPreferences preferences) {
        for (java.util.Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            if (entry.getKey().startsWith(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX)
                    && Boolean.TRUE.equals(entry.getValue())) {
                return true;
            }
        }
        return false;
    }

    public PluginsWatchdog getWatchdog() {
        return watchdog;
    }

    public File getPluginsDir() {
        return new File(appContext.getFilesDir(), "plugins");
    }

    // ---------- флаги движка ----------

    /**
     * Хранилище настроек движка. Имя поля и геттера совпадают с exteraGram:
     * опубликованные плагины достают его рефлексией по имени
     * ({@code get_private_field(PluginsController.getInstance(), "preferences")}).
     */
    public SharedPreferences getPreferences() {
        return preferences;
    }

    /** The user's stored master-switch choice, independent of temporary recovery gating. */
    public boolean isEngineRequested() {
        SharedPreferences prefs = preferences;
        return prefs != null && prefs.getBoolean(PluginsConstants.KEY_ENGINE_ENABLED, false);
    }

    public boolean isEngineEnabled() {
        return !isReplacementRecoveryUnavailable() && isEngineRequested();
    }

    /** Read-only runtime admission, independent of deferred resource teardown. */
    public boolean isRuntimeDispatchAllowed() {
        return !unloadPending && !unloadingAll && isEngineEnabled() && !isSafeMode();
    }

    public long runtimeDispatchEpoch() {
        return runtimeDispatchEpoch.get();
    }

    private void advanceRuntimeModeEpoch() {
        runtimeModeEpoch.accumulateAndGet(runtimeDispatchEpoch.incrementAndGet(), Math::max);
    }

    /** A pre-master-OFF queued event/result cannot enter a new runtime.
     * A later per-plugin disable alone does not retire other owners' work. */
    public boolean isRuntimeDispatchAllowed(long epoch) {
        return epoch >= runtimeModeEpoch.get() && epoch <= runtimeDispatchEpoch.get()
                && isRuntimeDispatchAllowed() && epoch >= runtimeModeEpoch.get();
    }

    /** An explicit per-plugin OFF takes effect before deferred teardown.
     * A replacement may temporarily rewrite the enabled preference; its
     * independent, durable forced-disable marker still closes this gate. */
    public boolean isPluginRuntimeDispatchAllowed(String id, long epoch) {
        return id != null && !org.telegram.ui.Wallet.WalletPluginFreeze.isFrozen() && isRuntimeDispatchAllowed(epoch)
                && epoch >= disableGenerations.getOrDefault(id, 0L)
                && isPluginRuntimeEnabled(id)
                && epoch >= disableGenerations.getOrDefault(id, 0L)
                && isRuntimeDispatchAllowed(epoch);
    }

    /** A retained, mediated listener from before this owner's OFF must not
     * silently become live after a later explicit enable. New admissions use
     * the current whole-runtime mode independently of this owner generation. */
    public boolean isPluginCallbackGenerationCurrent(String id, long createdEpoch) {
        return id != null && createdEpoch >= disableGenerations.getOrDefault(id, 0L)
                && isPluginRuntimeDispatchAllowed(id, runtimeDispatchEpoch())
                && createdEpoch >= disableGenerations.getOrDefault(id, 0L);
    }

    public boolean isPluginDisableUnfinished(String id) {
        SharedPreferences prefs = preferences;
        return id != null && prefs != null && PluginReplacementState.isForcedDisabled(prefs, id);
    }

    private boolean isPluginRuntimeEnabled(String id) {
        SharedPreferences prefs = preferences;
        return id != null && prefs != null
                && !PluginReplacementState.isForcedDisabled(prefs, id)
                && prefs.getBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, true);
    }

    public void setEngineEnabled(boolean enabled) {
        if (isReplacementRecoveryUnavailable()) return;
        if (PluginSinkGate.refuseFromPlugin("setEngineEnabled", false)) {
            return;
        }
        // Close dispatch before publishing OFF. Do not let a background
        // lifecycle owner consume the pending fence before the preference
        // has been published. This monitor never spans Python callbacks.
        synchronized (runtimeModeMonitor) {
            if (!enabled) markUnloadPending();
            preferences.edit()
                    .putBoolean(PluginsConstants.KEY_ENGINE_ENABLED, enabled)
                    .remove(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN)
                    .remove(PluginsConstants.KEY_NATIVE_HOOKS_BROKEN_STAMP)
                    .remove(PluginsConstants.KEY_NATIVE_HOOKS_STRIKES)
                    .apply();
        }
        if (enabled && initialized) {
            PythonPluginsEngine.getInstance().ensureStarted(appContext, ok -> {
                if (ok) {
                    rescanAndLoadEnabled();
                } else {
                    notifyPluginsChanged();
                }
            });
        } else if (!enabled) {
            enqueuePendingUnload();
        }
        notifyPluginsChanged();
    }

    public boolean isSafeMode() {
        return preferences != null && preferences.getBoolean(PluginsConstants.KEY_SAFE_MODE, false);
    }

    public void setSafeMode(boolean safeMode) {
        if (PluginSinkGate.refuseFromPlugin("setSafeMode", false)) {
            return;
        }
        boolean changed = isSafeMode() != safeMode;
        preferences.edit().putBoolean(PluginsConstants.KEY_SAFE_MODE, safeMode).apply();
        if (changed) advanceRuntimeModeEpoch();
    }

    public boolean isUnsafeMode() {
        Boolean cached = unsafeMode;
        if (cached != null) {
            return cached;
        }
        SharedPreferences store = PluginGrantStore.get();
        if (store == null) {
            return false;
        }
        cached = store.getBoolean(PluginsConstants.KEY_UNSAFE_MODE, false);
        unsafeMode = cached;
        return cached;
    }

    public void setUnsafeMode(boolean value) {
        if (PluginSinkGate.refuseFromPlugin("setUnsafeMode", false)) {
            return;
        }
        unsafeMode = value;
        SharedPreferences store = PluginGrantStore.get();
        if (store != null) {
            store.edit().putBoolean(PluginsConstants.KEY_UNSAFE_MODE, value).apply();
        }
        FileLog.w("PluginsController: unsafe mode " + (value ? "ON" : "off"));
        PythonPluginsEngine.getInstance().setUnsafeMode(value);
    }

    private volatile Boolean unsafeMode;

    public boolean isDeveloperMode() {
        return preferences != null && preferences.getBoolean(PluginsConstants.KEY_DEVELOPER_MODE, false);
    }

    public void setDeveloperMode(boolean developerMode) {
        preferences.edit().putBoolean(PluginsConstants.KEY_DEVELOPER_MODE, developerMode).apply();
    }

    // ---------- реестр плагинов ----------

    public boolean isCompactView() {
        return preferences != null && preferences.getBoolean(PluginsConstants.KEY_COMPACT_VIEW, false);
    }

    public void setCompactView(boolean value) {
        preferences.edit().putBoolean(PluginsConstants.KEY_COMPACT_VIEW, value).apply();
    }

    public PluginSortMode getSortMode() {
        return PluginSortMode.fromName(preferences == null ? null : preferences.getString(PluginsConstants.KEY_SORT_MODE, null));
    }

    public void setSortMode(PluginSortMode mode) {
        preferences.edit().putString(PluginsConstants.KEY_SORT_MODE, mode.name()).apply();
    }

    public boolean isSortReversed() {
        return preferences != null && preferences.getBoolean(PluginsConstants.KEY_SORT_REVERSED, false);
    }

    public void setSortReversed(boolean value) {
        preferences.edit().putBoolean(PluginsConstants.KEY_SORT_REVERSED, value).apply();
    }

    /**
     * Режим совместимости. ART Profile Saver со временем перекомпилирует методы
     * и сбивает установленные хуки; exteraGram лечит это вызовом
     * {@code XposedBridge.disableProfileSaver()} при инициализации движка.
     * Требует перезапуска — на живых хуках вызывать поздно.
     */
    public boolean isCompatibilityMode() {
        return preferences != null
                && preferences.getBoolean(PluginsConstants.KEY_COMPATIBILITY_MODE, false);
    }

    public void setCompatibilityMode(boolean value) {
        preferences.edit().putBoolean(PluginsConstants.KEY_COMPATIBILITY_MODE, value).apply();
    }

    /**
     * Закреплённые плагины идут в списке первыми.
     *
     * Ключ на плагин, а не общий список: плагины удаляются и ставятся заново, и
     * общий список пришлось бы чистить от исчезнувших id вручную.
     */
    public static boolean isPluginPinned(String id) {
        SharedPreferences prefs = getInstance().preferences;
        return id != null && prefs != null && prefs.getBoolean("plugin_pinned_" + id, false);
    }

    public static void setPluginPinned(String id, boolean pinned) {
        // Keep the existing void SDK entry point. User UI uses the result-aware
        // variant, so a busy operation cannot be reported as a successful pin.
        getInstance().trySetPluginPinned(id, pinned);
    }

    public boolean trySetPluginPinned(String id, boolean pinned) {
        SharedPreferences prefs = preferences;
        if (!isMetadataIdentity(id) || prefs == null || isReplacementRecoveryUnavailable() || !lifecycleMutation.tryLock()) {
            return false;
        }
        try {
            // The rollback snapshot owns this key until finalization. A pin
            // accepted now could otherwise be silently undone on failed install.
            if (isReplacementRecoveryUnavailable() || replacingPluginId != null) return false;
            if (pinned) {
                prefs.edit().putBoolean("plugin_pinned_" + id, true).apply();
            } else {
                prefs.edit().remove("plugin_pinned_" + id).apply();
            }
            return true;
        } finally {
            unlockLifecycleMutation();
        }
    }

    public static boolean isPluginNew(String id) {
        SharedPreferences prefs = getInstance().preferences;
        return id != null && prefs != null && prefs.getBoolean(PluginsConstants.KEY_PLUGIN_NEW_PREFIX + id, false);
    }

    public static void setPluginNew(String id, boolean isNew) {
        SharedPreferences prefs = getInstance().preferences;
        if (!isMetadataIdentity(id) || prefs == null) {
            return;
        }
        if (isNew) {
            prefs.edit().putBoolean(PluginsConstants.KEY_PLUGIN_NEW_PREFIX + id, true).apply();
        } else {
            prefs.edit().remove(PluginsConstants.KEY_PLUGIN_NEW_PREFIX + id).apply();
        }
    }

    private static boolean hasPluginExtension(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(PluginsConstants.PLUGIN_EXT)
                || lower.endsWith(PluginsConstants.PLUGIN_EXT_PY)
                || lower.endsWith(PluginsConstants.PLUGIN_EXT_ELYX)
                || lower.endsWith(PluginsConstants.PLUGIN_EXT_EAF);
    }

    public static boolean isPlugin(File file, MessageObject message) {
        return file != null && file.exists() && file.length() > 0
                && hasPluginExtension(file.getName());
    }

    public static boolean isPlugin(MessageObject message) {
        if (message == null || !hasPluginExtension(message.getDocumentName())) {
            return false;
        }
        try {
            File path = FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner);
            return path != null && hasPluginExtension(path.getName());
        } catch (Throwable t) {
            return false;
        }
    }

    public List<Plugin> getPluginsSnapshot() {
        return new ArrayList<>(plugins.values());
    }

    /**
     * Живая карта id → плагин, как {@code getPlugins()} эталона: dex-модули берут
     * её рефлексией и зовут у результата {@code values()}.
     */
    @Override
    public Map<String, Plugin> getPlugins() {
        return plugins;
    }

    public Map<String, Plugin> getPluginsMap() {
        return plugins;
    }

    public Plugin getPlugin(String id) {
        return plugins.get(id);
    }

    /** Сканировать каталог и перечитать метаданные всех файлов. Нужен запущенный движок. */
    /**
     * Перечитать каталог плагинов с диска.
     *
     * Рантайм-состояние ({@code loaded}, {@code hasSettings}) живёт в Python и
     * этим сканом не восстанавливается, поэтому объекты уже загруженных
     * плагинов переиспользуются, а не создаются заново. Прежняя версия делала
     * {@code plugins.clear()} и клала свежие объекты с {@code loaded = false} —
     * из-за чего каждый заход на экран «Плагины» (updateRows зовёт rescan)
     * гасил кнопку настроек у работающего плагина, будто он упал.
     */
    /**
     * Установленный плагин обязан лежать как {@code <id>.py}: под этим именем
     * его ищут плагины каталога (zwylib читает исходник соседа по такому пути).
     * {@code .plugin} — расширение для передачи файла, а не для хранения.
     */
    private File normalizeInstalledName(File file) {
        String name = file.getName();
        if (!name.endsWith(PluginsConstants.PLUGIN_EXT)) {
            return file;
        }
        File renamed = new File(file.getParentFile(),
                name.substring(0, name.length() - PluginsConstants.PLUGIN_EXT.length())
                        + PluginsConstants.PLUGIN_EXT_PY);
        if (renamed.exists() || !file.renameTo(renamed)) {
            return file;
        }
        return renamed;
    }

    private void markUnconsented(String id) {
        PluginTrustLevel.setLevel(id, PluginTrustLevel.ISOLATED);
        PluginDenialNotice.noteUnconsented(id);
    }

    private static final String[] PLUGIN_FILE_EXTS = {
            PluginsConstants.PLUGIN_EXT_PY, PluginsConstants.PLUGIN_EXT,
            PluginsConstants.PLUGIN_EXT_ELYX, PluginsConstants.PLUGIN_EXT_EAF};

    /** Both strict parsers produce these literal IDs; filenames with suffixes never qualify. */
    private static boolean isMetadataIdentity(String id) {
        return id != null && (PLUGIN_ID.matcher(id).matches() || id.matches("[A-Za-z0-9_]{2,32}"));
    }

    public boolean isMalformedPluginSource(String rowId) {
        return rowId != null && (!isMetadataIdentity(rowId) || malformedSources.containsKey(rowId));
    }

    public String getMalformedCleanupId(String rowId) {
        MalformedSource source = rowId == null ? null : malformedSources.get(rowId);
        return source == null ? null : source.cleanupId;
    }

    public String getMalformedSourceDigest(String rowId) {
        MalformedSource source = rowId == null ? null : malformedSources.get(rowId);
        return source == null ? null : source.digest;
    }

    public boolean hasVerifiedMalformedIdentity(String rowId) {
        return getMalformedCleanupId(rowId) != null;
    }

    /** Canonical managed source namespace, not an ID supplied by malformed content. */
    private static String canonicalManagedId(File file) {
        String name = file.getName();
        for (String extension : PLUGIN_FILE_EXTS) {
            if (name.endsWith(extension)) {
                String stem = name.substring(0, name.length() - extension.length());
                // The durable host installer has always used this stricter ID namespace.
                return PLUGIN_ID.matcher(stem).matches() ? stem : null;
            }
        }
        return null;
    }

    private boolean isDirectManagedSource(File file) throws java.io.IOException {
        if (!new File(getPluginsDir().getAbsoluteFile(), file.getName()).equals(file.getAbsoluteFile())) return false;
        return file.getCanonicalFile().equals(new File(getPluginsDir().getCanonicalFile(), file.getName()));
    }

    /** lstat distinguishes unreadable/missing entries from real non-files and
     * rejected symlinks. File.isFile() alone silently folds all these together. */
    private boolean isRegularDirectManagedSource(File file) throws java.io.IOException {
        try {
            return OsConstants.S_ISREG(Os.lstat(file.getAbsolutePath()).st_mode)
                    && isDirectManagedSource(file);
        } catch (ErrnoException e) {
            throw new java.io.IOException("cannot inspect plugin source " + file.getName(), e);
        }
    }

    private boolean matchesScannedSource(File file, String digest) throws java.io.IOException {
        return digest != null && isRegularDirectManagedSource(file)
                && PluginVersionRequirements.matchesReview(file, digest);
    }

    private static void addIdentityPath(Map<String, Set<String>> paths, String id, String path) {
        if (isMetadataIdentity(id)) paths.computeIfAbsent(id, key -> new HashSet<>()).add(path);
    }

    private static boolean isCanonicalFile(File file, String id) {
        String name = file.getName();
        for (String ext : PLUGIN_FILE_EXTS) {
            if (name.equals(id + ext)) {
                return true;
            }
        }
        return false;
    }

    /** The mutable Plugin.path exposed to SDK clients is not source authority. */
    File registeredPluginSourceForReview(String id) {
        if (id == null || isReplacementRecoveryUnavailable()) return null;
        String path = knownPaths.get(id);
        if (path == null) return null;
        File file = new File(path);
        try {
            if (!file.getCanonicalFile().equals(new File(getPluginsDir().getCanonicalFile(), file.getName()))) return null;
            return file.isFile() ? file : null;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** Count every directory entry, even a directory or dangling symlink, as a conflict. */
    private static boolean hasCanonicalEntry(File directory, String id) throws java.io.IOException {
        String[] entries = directory.list();
        if (entries == null) throw new java.io.IOException("cannot inspect installed plugin names");
        Set<String> names = new HashSet<>(java.util.Arrays.asList(entries));
        for (String extension : PLUGIN_FILE_EXTS) if (names.contains(id + extension)) return true;
        return false;
    }

    private boolean hasCanonicalFile(String id) {
        for (String ext : PLUGIN_FILE_EXTS) {
            if (new File(getPluginsDir(), id + ext).isFile()) {
                return true;
            }
        }
        return false;
    }

    public synchronized void rescanPlugins() {
        if (isReplacementRecoveryUnavailable() || replacingPluginId != null || !lifecycleMutation.tryLock()) return;
        try {
            rescanPluginsLocked();
        } finally {
            unlockLifecycleMutation();
        }
    }

    private boolean incompleteSourceScan() {
        // Keep the last visible rows but revoke their destructive authority.
        // A later successful scan may establish fresh proof.
        malformedSources = Collections.emptyMap();
        return false;
    }

    private boolean rescanPluginsLocked() {
        if (!PythonPluginsEngine.getInstance().isStarted()) return incompleteSourceScan();
        File[] files = getPluginsDir().listFiles();
        if (files == null) return incompleteSourceScan();
        Set<String> expectedEntries = new HashSet<>();
        for (File file : files) expectedEntries.add(file.getName());
        Map<String, String> sourceDigests = new HashMap<>();
        Set<String> inspectedPaths = new HashSet<>();
        Set<String> uncertainPaths = new HashSet<>();
        Set<String> nonSourcePaths = new HashSet<>();
        boolean complete = true;
        Set<String> seen = new HashSet<>();
        Map<String, String> priorRegistration = new HashMap<>(verifiedSourceOwners);
        for (Map.Entry<String, String> entry : knownPaths.entrySet()) {
            if (isMetadataIdentity(entry.getKey())) priorRegistration.putIfAbsent(entry.getValue(), entry.getKey());
        }
        Map<String, String> verifiedOwners = new HashMap<>();
        Map<String, String> normalizedPaths = new HashMap<>();
        Map<String, Set<String>> owners = new HashMap<>();
        List<Plugin> candidates = new ArrayList<>();
        // Pre-scan every candidate before deciding which malformed canonical file
        // can own state. Directory iteration order must not hide a valid/legacy rival.
        for (File f : files) {
            String name = f.getName();
            if (name.startsWith(".") || (!name.endsWith(PluginsConstants.PLUGIN_EXT_PY)
                    && !name.endsWith(PluginsConstants.PLUGIN_EXT)
                    && !name.endsWith(PluginsConstants.PLUGIN_EXT_ELYX)
                    && !name.endsWith(PluginsConstants.PLUGIN_EXT_EAF))) continue;
            String originalPath = f.getAbsolutePath();
            try {
                // Non-files and symlinks count as canonical ambiguity below,
                // but an uninspectable entry makes the ownership scan incomplete.
                if (!isRegularDirectManagedSource(f)) {
                    nonSourcePaths.add(originalPath);
                    continue;
                }
            } catch (java.io.IOException e) {
                FileLog.e("PluginsController: cannot inspect source", e);
                uncertainPaths.add(originalPath);
                complete = false;
                continue;
            }
            // Do not normalize on top of a preexisting non-file or dangling
            // canonical alternate, which File.exists() would miss.
            if (!name.endsWith(PluginsConstants.PLUGIN_EXT)
                    || !expectedEntries.contains(name.substring(0, name.length() - PluginsConstants.PLUGIN_EXT.length())
                    + PluginsConstants.PLUGIN_EXT_PY)) {
                f = normalizeInstalledName(f);
            }
            if (!name.equals(f.getName())) {
                expectedEntries.remove(name);
                expectedEntries.add(f.getName());
                name = f.getName();
            }
            normalizedPaths.put(originalPath, f.getAbsolutePath());
            MetadataRead read = readPluginMetadataForScan(f);
            String path = f.getAbsolutePath();
            inspectedPaths.add(path);
            Plugin fresh;
            if (read == null) {
                // Keep unrelated valid plugins discoverable in normal scans,
                // but an unproven candidate prevents all destructive authority.
                complete = false;
                fresh = parsePluginMetadata(f, null);
            } else {
                fresh = read.plugin;
                sourceDigests.put(path, read.digest);
            }
            addIdentityPath(owners, canonicalManagedId(f), path);
            if (read != null && !read.invalidSource) {
                addIdentityPath(owners, fresh.id, path);
                verifiedOwners.put(path, fresh.id);
            } else {
                // Both malformed and temporarily unavailable sources are inert
                // rows. Only the former can obtain deletion authority below.
                fresh.id = name;
                fresh.name = name;
                fresh.enabled = false;
                fresh.loaded = false;
                if (fresh.loadError == null) fresh.loadError = "invalid plugin metadata";
            }
            candidates.add(fresh);
        }
        // Verify the whole directory and all parsed source bytes before deciding
        // sole ownership. In particular a repaired or changed legacy source
        // cannot be silently ignored during a destructive revalidation.
        String[] canonicalEntries = getPluginsDir().list();
        if (canonicalEntries == null || !expectedEntries.equals(new HashSet<>(java.util.Arrays.asList(canonicalEntries)))) {
            return incompleteSourceScan();
        }
        for (Map.Entry<String, String> entry : sourceDigests.entrySet()) {
            try {
                if (!matchesScannedSource(new File(entry.getKey()), entry.getValue())) return incompleteSourceScan();
            } catch (java.io.IOException e) {
                FileLog.e("PluginsController: source changed during scan", e);
                return incompleteSourceScan();
            }
        }
        // A non-file can be replaced by a regular legacy source without any
        // directory-entry name changing. Do not ignore that ownership race.
        for (String path : nonSourcePaths) {
            try {
                if (isRegularDirectManagedSource(new File(path))) return incompleteSourceScan();
            } catch (java.io.IOException e) {
                return incompleteSourceScan();
            }
        }
        canonicalEntries = getPluginsDir().list();
        if (canonicalEntries == null || !expectedEntries.equals(new HashSet<>(java.util.Arrays.asList(canonicalEntries)))) {
            return incompleteSourceScan();
        }
        // All canonical directory entries are negative ambiguity evidence,
        // never trusted sources. This includes directories/dangling symlinks.
        for (String name : canonicalEntries) {
            File entry = new File(getPluginsDir(), name);
            addIdentityPath(owners, canonicalManagedId(entry), entry.getAbsolutePath());
        }
        // A previously registered legacy source can still own the real ID if it
        // now fails parsing. Existing exact host paths only; no mtime cache claims.
        for (Map.Entry<String, String> entry : priorRegistration.entrySet()) {
            String path = normalizedPaths.getOrDefault(entry.getKey(), entry.getKey());
            // Retain negative ownership evidence when this exact prior path
            // could not be inspected, so a failed scan cannot erase it.
            if (inspectedPaths.contains(path) || uncertainPaths.contains(path)) {
                String id = verifiedOwners.get(path);
                if (id == null) {
                    id = entry.getValue();
                    verifiedOwners.put(path, id);
                }
                addIdentityPath(owners, id, path);
            }
        }
        Map<String, MalformedSource> malformed = new HashMap<>();
        for (Plugin fresh : candidates) {
            if (isMetadataIdentity(fresh.id)) continue;
            File file = new File(fresh.path);
            String stem = canonicalManagedId(file);
            Set<String> paths = stem == null ? null : owners.get(stem);
            // Only a sole direct canonical source can own real state. Unknown
            // legacy filenames and competing identities are source-only removal.
            String previousOwner = verifiedOwners.get(fresh.path);
            String cleanupId = complete && paths != null && paths.size() == 1 && paths.contains(fresh.path)
                    && (previousOwner == null || stem.equals(previousOwner)) ? stem : null;
            malformed.put(fresh.id, new MalformedSource(fresh.path, cleanupId,
                    complete ? sourceDigests.get(fresh.path) : null));
        }
        malformedSources = Collections.unmodifiableMap(malformed);
        scannedIdentityPaths = Collections.unmodifiableMap(owners);
        verifiedSourceOwners = Collections.unmodifiableMap(verifiedOwners);
        for (Plugin fresh : candidates) {
            File f = new File(fresh.path);
            if (malformed.containsKey(fresh.id)) {
                seen.add(fresh.id);
                knownPaths.put(fresh.id, fresh.path);
                plugins.put(fresh.id, fresh);
                continue; // no defaults, fake consent, or executable state
            }
            if (!isCanonicalFile(f, fresh.id) && hasCanonicalFile(fresh.id)) {
                FileLog.w("PluginsController: " + f.getName() + " claims the id of an installed plugin "
                        + fresh.id + ", skipped");
                continue;
            }
            seen.add(fresh.id);
            if (!PluginPermissions.hasRecord(fresh.id)) {
                markUnconsented(fresh.id);
            }
            boolean enabled = preferences.getBoolean(
                    PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + fresh.id, true);
            Plugin existing = plugins.get(fresh.id);
            String freshPath = f.getAbsolutePath();
            if (existing != null && existing.loaded && !freshPath.equals(existing.path)
                    && existing.path != null && new File(existing.path).exists()) {
                continue;
            }
            if (existing != null && existing.loaded) {
                existing.path = freshPath;
                knownPaths.put(fresh.id, freshPath);
                // Тот же файл, плагин исполняется — обновляем метаданные,
                // рантайм-состояние сохраняем.
                existing.name = fresh.name;
                existing.description = fresh.description;
                existing.author = fresh.author;
                existing.version = fresh.version;
                existing.icon = fresh.icon;
                existing.appVersion = fresh.appVersion;
                existing.sdkVersion = fresh.sdkVersion;
                existing.beta = fresh.beta;
                existing.requirements = fresh.requirements;
                existing.permissions = fresh.permissions;
                existing.permissionsDeclared = fresh.permissionsDeclared;
                existing.loadError = fresh.loadError;
                existing.enabled = enabled;
                continue;
            }
            fresh.enabled = enabled;
            knownPaths.put(fresh.id, freshPath);
            plugins.put(fresh.id, fresh);
        }
        // Файлы, которых больше нет: выгрузить и забыть.
        for (Iterator<Map.Entry<String, Plugin>> it = plugins.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Plugin> entry = it.next();
            if (seen.contains(entry.getKey())) {
                continue;
            }
            Plugin gone = entry.getValue();
            if (gone.loaded) {
                unregisterPluginHooks(gone.id);
                PythonPluginsEngine.getInstance().unload(gone);
            }
            knownPaths.remove(entry.getKey());
            it.remove();
        }
        return complete;
    }

    private SharedPreferences metadataPrefs;

    private SharedPreferences metadataPrefs() {
        SharedPreferences prefs = metadataPrefs;
        if (prefs == null && appContext != null) {
            prefs = appContext.getSharedPreferences(PluginsConstants.PREFS_NAME + "_metadata", Context.MODE_PRIVATE);
            metadataPrefs = prefs;
        }
        return prefs;
    }

    private String readPersistedMetadata(String path, String cacheKey) {
        SharedPreferences prefs = metadataPrefs();
        if (prefs == null) {
            return null;
        }
        String stored = prefs.getString(path, null);
        if (stored == null) {
            return null;
        }
        String prefix = cacheKey + "\n";
        return stored.startsWith(prefix) ? stored.substring(prefix.length()) : null;
    }

    private void persistMetadata(String path, String cacheKey, String json) {
        SharedPreferences prefs = metadataPrefs();
        if (prefs != null) {
            prefs.edit().putString(path, cacheKey + "\n" + json).apply();
        }
    }

    private static String metadataCacheKey(String path, String digest) {
        return path + "|literal-policy-v6|" + digest;
    }

    private static final class MetadataRead {
        final Plugin plugin;
        final String digest;
        final boolean invalidSource;
        MetadataRead(Plugin plugin, String digest, boolean invalidSource) {
            this.plugin = plugin;
            this.digest = digest;
            this.invalidSource = invalidSource;
        }
    }

    private Plugin readPluginMetadata(File f) {
        MetadataRead read = readPluginMetadataForScan(f);
        return read == null ? parsePluginMetadata(f, null) : read.plugin;
    }

    /** Migration owns a private staged source and deliberately bypasses metadata caches. */
    private Plugin readPluginMetadata(File f, boolean cache) {
        if (cache) return readPluginMetadata(f);
        final String path = f.getAbsolutePath();
        return parsePluginMetadata(f, PythonPluginsEngine.getInstance().readMigrationMetadataJson(path));
    }

    /** Null denotes unavailable/raced/indeterminate, not malformed source. */
    private MetadataRead readPluginMetadataForScan(File f) {
        final String path = f.getAbsolutePath();
        File snapshot = null;
        try {
            String digest = PluginVersionRequirements.fingerprint(f);
            String cacheKey = metadataCacheKey(path, digest);
            String json = metadataJsonCache.get(cacheKey);
            if (json == null) json = readPersistedMetadata(path, cacheKey);
            boolean newlyParsed = json == null;
            if (newlyParsed) {
                // The digest belongs to the bytes the parser actually sees, not two
                // observations of a mutable path (which permit A -> B -> A races).
                snapshot = PluginReplacementState.snapshotFile(appContext, ".metadata-", pluginFileExtension(f));
                copyFile(f, snapshot);
                digest = PluginVersionRequirements.fingerprint(snapshot);
                cacheKey = metadataCacheKey(path, digest);
                json = PythonPluginsEngine.getInstance().readMetadataJsonUncached(snapshot.getAbsolutePath());
                if (!PluginVersionRequirements.matchesReview(snapshot, digest)) return null;
            }
            if (json == null || !PluginVersionRequirements.matchesReview(f, digest)) return null;
            JSONObject root = new JSONObject(json);
            boolean ok = root.optBoolean("ok");
            boolean invalidSource = !ok && root.optBoolean("invalid_source", false);
            if (!ok && !invalidSource) return null;
            Plugin plugin = parsePluginMetadata(f, json);
            if (ok != isMetadataIdentity(plugin.id)) return null;
            // Do not cache indeterminate parser/bridge failures.
            if (ok && newlyParsed) persistMetadata(path, cacheKey, json);
            metadataJsonCache.keySet().removeIf(k -> k.startsWith(path + "|"));
            metadataJsonCache.put(cacheKey, json);
            return new MetadataRead(plugin, digest, invalidSource);
        } catch (Exception e) {
            FileLog.e("PluginsController: metadata snapshot failed for " + f.getName(), e);
            return null;
        } finally {
            if (snapshot != null && !snapshot.delete()) FileLog.w("PluginsController: could not delete metadata snapshot");
        }
    }

    private Plugin parsePluginMetadata(File f, String json) {
        if (json == null) {
            Plugin p = new Plugin();
            p.id = f.getName();
            p.name = f.getName();
            p.path = f.getAbsolutePath();
            p.loadError = "engine not ready";
            return p;
        }
        try {
            JSONObject root = new JSONObject(json);
            Plugin p = new Plugin();
            p.path = f.getAbsolutePath();
            if (!root.optBoolean("ok")) {
                p.id = f.getName();
                p.name = f.getName();
                p.loadError = root.optString("error", "unknown error");
                p.loadDebug = root.optString("debug", null);
                return p;
            }
            JSONObject meta = root.getJSONObject("meta");
            p.id = meta.optString("id");
            p.name = meta.optString("name");
            p.description = JsonUtils.optStringOrNull(meta, "description");
            p.author = JsonUtils.optStringOrNull(meta, "author");
            p.version = meta.optString("version", "1.0");
            p.icon = JsonUtils.optStringOrNull(meta, "icon");
            p.appVersion = JsonUtils.optStringOrNull(meta, "app_version");
            p.sdkVersion = JsonUtils.optStringOrNull(meta, "sdk_version");
            p.beta = meta.optBoolean("beta", false);
            p.requirements = new ArrayList<>();
            JSONArray reqs = meta.optJSONArray("requirements");
            if (reqs != null) {
                for (int i = 0; i < reqs.length(); i++) {
                    p.requirements.add(reqs.optString(i));
                }
            }
            // __permissions__: ключи уже проверены AST-парсером, неизвестный ключ
            // приезжает как ok=false выше. permissions_declared отличает
            // «объявил пусто» от «не объявлял» — от этого зависит режим
            // совместимости в PluginPermissions.getEffective.
            p.permissions = new ArrayList<>();
            p.permissionsDeclared = meta.optBoolean("permissions_declared", false);
            JSONArray perms = meta.optJSONArray("permissions");
            if (perms != null) {
                for (int i = 0; i < perms.length(); i++) {
                    String key = perms.optString(i);
                    if (PluginPermissions.isKnown(key) && !p.permissions.contains(key)) {
                        p.permissions.add(key);
                    }
                }
            }
            // Elyx requires: {"dep_id": {"min_version": ..., "url": ...}}
            p.requires = new java.util.LinkedHashMap<>();
            JSONObject requires = meta.optJSONObject("requires");
            if (requires != null) {
                Iterator<String> keys = requires.keys();
                while (keys.hasNext()) {
                    String depId = keys.next();
                    JSONObject dep = requires.optJSONObject(depId);
                    p.requires.put(depId, new String[]{
                            dep == null ? null : JsonUtils.optStringOrNull(dep, "min_version"),
                            dep == null ? null : JsonUtils.optStringOrNull(dep, "url"),
                    });
                }
            }
            String constraintError = checkVersionConstraints(p);
            if (constraintError != null) {
                p.loadError = constraintError;
            }
            return p;
        } catch (Exception e) {
            FileLog.e("PluginsController: bad metadata json for " + f.getName(), e);
            Plugin p = new Plugin();
            p.id = f.getName();
            p.name = f.getName();
            p.path = f.getAbsolutePath();
            p.loadError = "metadata parse error";
            return p;
        }
    }

    private static final class ExecutionPolicyPatterns {
        static final java.util.regex.Pattern VERSION = java.util.regex.Pattern.compile("(?:>=|<=|==|>|<)?\\s*[0-9]{1,9}(?:\\.[0-9]{1,9}){0,3}");
        static final java.util.regex.Pattern MINIMUM = java.util.regex.Pattern.compile("[0-9]{1,9}(?:\\.[0-9]{1,9}){0,3}");
        static final java.util.regex.Pattern DIGEST = java.util.regex.Pattern.compile("[0-9a-f]{64}");
        static final java.util.regex.Pattern GENERATION_SUFFIX = java.util.regex.Pattern.compile("[0-9a-f]{32}");
    }

    private static boolean isExecutionVersionConstraint(String value) {
        return value == null || ExecutionPolicyPatterns.VERSION.matcher(value.trim()).matches();
    }

    private static boolean isElyxGenerationForDigest(String digest, String generation) {
        return digest != null && generation != null && ExecutionPolicyPatterns.DIGEST.matcher(digest).matches()
                && (generation.length() == 16 && digest.startsWith(generation)
                    || generation.length() == 97 && generation.startsWith(digest) && generation.charAt(64) == '-'
                    && ExecutionPolicyPatterns.GENERATION_SUFFIX.matcher(generation).region(65, 97).matches());
    }

    private static final class ActiveTrialExecution {
        final InstallationTrial trial;
        final String token;
        ActiveTrialExecution(InstallationTrial trial, String token) {
            this.trial = trial;
            this.token = token;
        }
    }

    private volatile ActiveTrialExecution activeTrialExecution;

    /** The actual Java install trial caller owns the lifecycle lock. Bind
     * its opaque capability to the exact staged (or authenticated restored)
     * source digest, not a later pathname re-read. */
    String beginReplacementExecution(String id) {
        InstallationTrial trial = installationTrial;
        if (id == null || trial == null || !id.equals(trial.id) || trial.digest == null
                || !lifecycleMutation.isHeldByCurrentThread()) return null;
        String token = java.util.UUID.randomUUID().toString();
        activeTrialExecution = new ActiveTrialExecution(trial, token);
        return token;
    }

    void endReplacementExecution(String token) {
        ActiveTrialExecution active = activeTrialExecution;
        if (active != null && token != null && token.equals(active.token)) activeTrialExecution = null;
    }

    boolean isRestoringReplacementExecution(String token) {
        ActiveTrialExecution active = activeTrialExecution;
        return active != null && token != null && token.equals(active.token)
                && active.trial == installationTrial && active.trial.restoring;
    }

    boolean isPreservingPipReplacementExecution(String token) {
        ActiveTrialExecution active = activeTrialExecution;
        return active != null && token != null && token.equals(active.token)
                && active.trial == installationTrial && active.trial.preservePip;
    }

    /** Read-only, cross-thread fence: no pip mutation may race an authenticated
     * no-pip trial that could not snapshot the unavailable dependency ledger. */
    boolean isPipMutationBlocked() {
        InstallationTrial trial = installationTrial;
        return trial != null && trial.preservePip;
    }

    String getElyxGeneration(String id) {
        if (id == null || PluginSinkGate.refuseFromPlugin("getElyxGeneration", false)) return null;
        return PluginGrantStore.getElyxGeneration(id);
    }

    boolean commitElyxGeneration(String id, String digest, String generation, String token) {
        if (id == null || digest == null || generation == null
                || PluginSinkGate.refuseFromPlugin("commitElyxGeneration", false)
                || !canLoadPlugin(getPlugin(id)) || !isElyxGenerationForDigest(digest, generation)) return false;
        InstallationTrial trial = installationTrial;
        if (trial != null && id.equals(trial.id) || id.equals(replacingPluginId)) {
            ActiveTrialExecution active = activeTrialExecution;
            if (trial == null || active == null || active.trial != trial || token == null
                    || !token.equals(active.token) || !digest.equals(trial.digest)) return false;
        } else if (token != null) return false;
        String path = knownPaths.get(id);
        if (path == null || !(path.endsWith(PluginsConstants.PLUGIN_EXT_ELYX) || path.endsWith(PluginsConstants.PLUGIN_EXT_EAF))
                || !PluginVersionRequirements.matchesReview(new File(path), digest)) return false;
        // The signed pointer must identify an actual canonical generation and
        // its complete marker, not a mutable symlink/foreign path.
        try {
            File pluginRoot = new File(new File(getPluginsDir().getCanonicalFile(), ".elyx_extracted"), id);
            File generationDir = new File(pluginRoot, generation);
            File marker = new File(generationDir, ".elyx_complete");
            if (!pluginRoot.getCanonicalFile().equals(pluginRoot.getAbsoluteFile())
                    || !generationDir.isDirectory() || !generationDir.getCanonicalFile().equals(generationDir.getAbsoluteFile())
                    || !marker.isFile() || !marker.getCanonicalFile().equals(marker.getAbsoluteFile())
                    || marker.length() != 64) return false;
            byte[] data = new byte[64];
            try (java.io.FileInputStream stream = new java.io.FileInputStream(marker)) {
                int off = 0;
                while (off < data.length) {
                    int count = stream.read(data, off, data.length - off);
                    if (count < 0) return false;
                    off += count;
                }
                if (stream.read() != -1) return false;
            }
            if (!digest.equals(new String(data, java.nio.charset.StandardCharsets.US_ASCII))) return false;
        } catch (java.io.IOException e) {
            return false;
        }
        return PluginGrantStore.setElyxGeneration(id, digest + ":" + generation);
    }

    private static final class DeveloperMutation {
        final String id, token;
        DeveloperMutation(String id, String token) {
            this.id = id;
            this.token = token;
        }
    }

    private final ThreadLocal<java.util.ArrayDeque<DeveloperMutation>> developerMutationTokens =
            ThreadLocal.withInitial(java.util.ArrayDeque::new);

    String beginDeveloperMutation(String id) {
        if (PluginSinkGate.refuseFromPlugin("beginDeveloperMutation", false) || !isDeveloperMode()
                || id == null || replacingPluginId != null || installationTrial != null
                || isReplacementRecoveryUnavailable() || !lifecycleMutation.tryLock()) return null;
        if (replacingPluginId != null || installationTrial != null || !canLoadPlugin(getPlugin(id))) {
            unlockLifecycleMutation();
            return null;
        }
        String token = java.util.UUID.randomUUID().toString();
        developerMutationTokens.get().push(new DeveloperMutation(id, token));
        return token;
    }

    void endDeveloperMutation(String token) {
        finishDeveloperMutation(token, null, null, false);
    }

    /** Elyx live sync loads directly in Python while owning this host lease.
     * Publish its actual record identity before admitting a fresh settings
     * screen. The legacy token-only end stays available for SDK compatibility. */
    boolean endDeveloperMutationWithRuntime(String token, String id, com.chaquo.python.PyObject instance) {
        return finishDeveloperMutation(token, id, instance, true);
    }

    private boolean finishDeveloperMutation(String token, String id,
                                            com.chaquo.python.PyObject instance, boolean publishRuntime) {
        if (token == null || PluginSinkGate.refuseFromPlugin("endDeveloperMutation", false)
                || !lifecycleMutation.isHeldByCurrentThread()) return false;
        java.util.ArrayDeque<DeveloperMutation> stack = developerMutationTokens.get();
        DeveloperMutation mutation = stack.peek();
        if (mutation == null || !token.equals(mutation.token)
                || publishRuntime && !mutation.id.equals(id)) return false;
        stack.pop();
        if (stack.isEmpty()) developerMutationTokens.remove();
        try {
            if (publishRuntime) {
                PythonPluginsEngine.getInstance().publishDeveloperSettingsRuntime(id, instance);
                Plugin p = getPlugin(id);
                if (p != null) p.loaded = instance != null;
            }
        } finally {
            unlockLifecycleMutation();
        }
        if (publishRuntime) notifyPluginsChanged();
        return true;
    }

    /** Read-only execution-time policy for Python's exact source snapshot. Never calls Python. */
    String checkExecutionPolicy(String id, String path, String digest, boolean managed,
                                boolean lifecycle, String app, String sdk, boolean beta, String requires,
                                String trialToken) {
        return checkExecutionPolicyInternal(id, path, digest, managed, lifecycle, app, sdk, beta, requires, trialToken, false);
    }

    /** Only for a previously initialized exact module in the active Elyx
     * namespace. Its Python caller verifies object identity, static imports,
     * and an unchanged source stat captured at the signed generation commit.
     * Never use this path to authorize a new module, source or execution. */
    String checkCachedElyxExecutionPolicy(String id, String path, String digest, String generation,
                                         long epoch, String app, String sdk, boolean beta, String requires) {
        if (!isPluginRuntimeDispatchAllowed(id, epoch)) return "plugin runtime generation changed";
        if (id == null || path == null || digest == null || generation == null
                || !(path.endsWith(PluginsConstants.PLUGIN_EXT_ELYX) || path.endsWith(PluginsConstants.PLUGIN_EXT_EAF))
                || !isElyxGenerationForDigest(digest, generation)) {
            return "invalid cached Elyx source";
        }
        Plugin registered = getPlugin(id);
        if (registered == null || !registered.loaded) return "cached Elyx runtime not loaded";
        // The signed committed generation identifies the exact extracted
        // runtime; an old namespace cannot borrow a new source's approval.
        if (!(digest + ":" + generation).equals(PluginGrantStore.getElyxGeneration(id))) {
            return "cached Elyx generation changed; reload plugin";
        }
        String error = checkExecutionPolicyInternal(id, path, digest, true, false, app, sdk, beta, requires, null, true);
        return error != null ? error : isPluginRuntimeDispatchAllowed(id, epoch) && getPlugin(id) == registered
                && registered.loaded && canLoadPlugin(registered) ? null : "plugin runtime generation changed";
    }

    /** Re-admit an already initialized, still-registered cached namespace
     * only after a global epoch change (e.g. Safe Mode on then off). This is
     * intentionally a full exact-source check, not a cheap epoch renewal. */
    long refreshCachedElyxExecutionEpoch(String id, String path, String digest, String generation,
                                         long oldEpoch, String app, String sdk, boolean beta, String requires) {
        long current = runtimeDispatchEpoch();
        // A genuine per-owner OFF retires that namespace permanently.
        // Only a global mode epoch can be revalidated for retained code.
        if (id == null || oldEpoch < 0 || oldEpoch >= current || oldEpoch < disableGenerations.getOrDefault(id, 0L)
                || isPluginRuntimeDispatchAllowed(id, oldEpoch) || !isPluginRuntimeDispatchAllowed(id, current)) return -1;
        Plugin registered = getPlugin(id);
        if (registered == null || !registered.loaded
                || checkCachedElyxExecutionPolicy(id, path, digest, generation, current, app, sdk, beta, requires) != null) return -1;
        if (checkExecutionPolicyInternal(id, path, digest, true, false, app, sdk, beta, requires, null, false) != null) return -1;
        return getPlugin(id) == registered && registered.loaded
                && checkCachedElyxExecutionPolicy(id, path, digest, generation, current, app, sdk, beta, requires) == null
                && getPlugin(id) == registered && oldEpoch >= disableGenerations.getOrDefault(id, 0L) ? current : -1;
    }

    private String checkExecutionPolicyInternal(String id, String path, String digest, boolean managed,
                                boolean lifecycle, String app, String sdk, boolean beta, String requires,
                                String trialToken, boolean cachedElyx) {
        if (!isRuntimeDispatchAllowed()) return "plugin engine disabled, in safe mode or unloading";
        if (id == null || path == null) return "invalid plugin source";
        InstallationTrial trial = installationTrial;
        boolean installing = trial != null && id.equals(trial.id);
        if (installing || id.equals(replacingPluginId)) {
            ActiveTrialExecution active = activeTrialExecution;
            if (!installing || active == null || active.trial != trial
                    || trialToken == null || !trialToken.equals(active.token)) {
                return "plugin installation or replacement is in progress";
            }
            // Even normally compatible reviewed plugins must execute the exact
            // bytes whose permission/capability review was displayed. Checking
            // only the current destination hash permits an ABA/source swap.
            if (!trial.digest.equals(digest)) return "plugin file changed; review it again";
        }
        File file = new File(path);
        try {
            if (!getPluginsDir().getCanonicalFile().equals(file.getCanonicalFile().getParentFile())) {
                return "plugin source is outside the installed directory";
            }
        } catch (java.io.IOException e) {
            return "invalid plugin source path";
        }
        if (!cachedElyx && !PluginVersionRequirements.matchesReview(file, digest)) return "plugin source changed; reload it";
        String known = knownPaths.get(id);
        if (managed && (!canLoadPlugin(getPlugin(id)) || known == null)) {
            return "plugin disabled or not registered";
        }
        if (lifecycle && !managed) return "plugin metadata is missing";
        if (!managed) {
            // A disabled/uninstalled managed identity cannot evade its tombstone
            // by deleting its metadata and masquerading as a headerless helper.
            if (known != null || preferences.contains(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id)
                    || PluginPermissions.hasRecord(id) || PluginGrantStore.getAppVersionApproval(id) != null) {
                return "installed plugin metadata is missing";
            }
            return null;  // genuine headerless sibling helper
        }
        if (known != null && !new File(known).getAbsoluteFile().equals(file.getAbsoluteFile())) {
            return "plugin source does not match the registered file";
        }
        if (!isExecutionVersionConstraint(app) || !isExecutionVersionConstraint(sdk)) {
            return "invalid plugin version constraint";
        }
        String versionError = PluginVersionRequirements.error(app, sdk, false);
        if (versionError != null && !(PluginVersionRequirements.canApproveAppMinimum(app, sdk)
                && isCanonicalFile(file, id) && digest.equals(PluginGrantStore.getAppVersionApproval(id)))) {
            return versionError;
        }
        // A compatible source (or an error no approval can override) has no
        // reason to query signed app-minimum consent. The exact current
        // Elyx generation is still verified on every cached admission.
        if ("{}".equals(requires)) return null;
        try {
            JSONObject dependencies = new JSONObject(requires);
            Iterator<String> keys = dependencies.keys();
            while (keys.hasNext()) {
                String dependency = keys.next();
                Plugin required = getPlugin(dependency);
                JSONObject requirement = dependencies.optJSONObject(dependency);
                if (requirement == null || required == null || !required.enabled) {
                    return "requires enabled plugin " + dependency;
                }
                String minimum = JsonUtils.optStringOrNull(requirement, "min_version");
                if (minimum != null && (!ExecutionPolicyPatterns.MINIMUM.matcher(minimum).matches()
                        || !checkVersionConstraint(">=" + minimum, required.version))) {
                    return "requires plugin " + dependency + " >= " + minimum;
                }
            }
        } catch (Exception e) {
            return "invalid plugin dependency metadata";
        }
        return null;
    }

    /** Проверка __app_version__/__sdk_version__ (операторы >=, <=, ==, >, <; без оператора — >=). */
    private String checkVersionConstraints(Plugin p) {
        boolean approved = false;
        if (p.id != null
                && PluginVersionRequirements.canApproveAppMinimum(p.appVersion, p.sdkVersion)) {
            File file = new File(p.path);
            if (isCanonicalFile(file, p.id)) {
                approved = PluginVersionRequirements.matchesReview(file,
                        PluginGrantStore.getAppVersionApproval(p.id));
            }
        }
        return PluginVersionRequirements.error(p.appVersion, p.sdkVersion, approved);
    }

    public static boolean checkVersionConstraint(String constraint, String current) {
        if (constraint == null || constraint.isEmpty()) {
            return true;
        }
        String op = ">=";
        String version = constraint.trim();
        // Ограничение без единой цифры — это не версия: пустая строка, "null",
        // мусор из метаданных. Считать такое невыполненным нельзя, иначе плагин
        // отвергается на ровном месте.
        boolean hasDigit = false;
        for (int i = 0; i < version.length(); i++) {
            if (Character.isDigit(version.charAt(i))) {
                hasDigit = true;
                break;
            }
        }
        if (!hasDigit) {
            return true;
        }
        for (String candidate : new String[]{">=", "<=", "==", ">", "<"}) {
            if (version.startsWith(candidate)) {
                op = candidate;
                version = version.substring(candidate.length()).trim();
                break;
            }
        }
        int cmp = compareVersions(current, version);
        switch (op) {
            case ">=": return cmp >= 0;
            case "<=": return cmp <= 0;
            case ">": return cmp > 0;
            case "<": return cmp < 0;
            default: return cmp == 0;
        }
    }

    private static int compareVersions(String a, String b) {
        String[] pa = a.split("[.-]");
        String[] pb = b.split("[.-]");
        for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
            int va = i < pa.length ? parseVersionPart(pa[i]) : 0;
            int vb = i < pb.length ? parseVersionPart(pb[i]) : 0;
            if (va != vb) {
                return va < vb ? -1 : 1;
            }
        }
        return 0;
    }

    private static int parseVersionPart(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9].*$", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---------- загрузка/выгрузка ----------

    /** Request discovery and loading on plugins-engine, even if ensureStarted
     * invoked its already-started callback inline on the manager UI thread. */
    public void rescanAndLoadEnabled() {
        if (!isEngineEnabled()) return;
        // Publish before testing the lifecycle fence: its owner may release
        // concurrently and must be able to schedule the deferred request.
        rescanLoadPending = true;
        enqueuePendingRescan();
    }

    private void enqueuePendingRescan() {
        if (!rescanLoadPending || !isEngineEnabled() || unloadPending || unloadingAll
                || replacingPluginId != null || !rescanLoadQueued.compareAndSet(false, true)) return;
        try {
            PythonPluginsEngine.getInstance().runOnEngine(() -> {
                // Clear the queue marker before trying the lifecycle lock. If
                // another owner wins, its unlock can enqueue the pending request;
                // there is no busy retry loop and no lost wake after unlock.
                rescanLoadQueued.set(false);
                rescanAndLoadEnabledOnEngine();
            });
        } catch (RuntimeException e) {
            rescanLoadQueued.set(false);
            FileLog.e("PluginsController: cannot queue plugin discovery", e);
            notifyPluginsChanged();
        }
    }

    private void rescanAndLoadEnabledOnEngine() {
        if (!rescanLoadPending || !isEngineEnabled() || unloadPending || unloadingAll
                || replacingPluginId != null || !lifecycleMutation.tryLock()) return;
        boolean scanned = false;
        long startupEpoch = -1;
        try {
            if (!rescanLoadPending || !isEngineEnabled() || unloadPending || unloadingAll || replacingPluginId != null) return;
            rescanLoadPending = false;
            scanned = true;
            startupEpoch = pendingStartupLoadEpoch.getAndSet(-1);
            if (startupEpoch >= 0) PluginGrantStore.warmUp();
            rescanAndLoadEnabledLocked();
        } finally {
            unlockLifecycleMutation();
            // Includes delayed scans that were queued behind a replacement.
            // Observers update their snapshots, never start another scan here.
            if (scanned) notifyPluginsChanged();
        }
        if (startupEpoch >= 0 && isRuntimeDispatchAllowed(startupEpoch)) {
            executeOnAppEvent(PluginsConstants.EVENT_APP_START);
        }
    }

    private void rescanAndLoadEnabledLocked() {
        rescanPlugins();
        if (!isRuntimeDispatchAllowed()) {
            FileLog.d("PluginsController: runtime dispatch disabled, no plugins loaded");
            return;
        }
        List<Plugin> snapshot = loadOrder(getPluginsSnapshot());
        for (Plugin p : snapshot) {
            if (p.enabled && !p.loaded && p.loadError == null) {
                loadPluginInternal(p);
            }
        }
    }

    private static List<Plugin> loadOrder(List<Plugin> snapshot) {
        List<Plugin> ranked = new ArrayList<>(snapshot);
        ranked.sort(Comparator.comparingInt(p -> isStructuredPlugin(p) ? 0 : 1));
        Map<String, Plugin> byId = new HashMap<>();
        for (Plugin p : ranked) {
            if (p.id != null) {
                byId.put(p.id, p);
            }
        }
        java.util.LinkedHashSet<Plugin> ordered = new java.util.LinkedHashSet<>();
        for (Plugin p : ranked) {
            addAfterRequired(p, byId, ordered, new HashSet<>());
        }
        return new ArrayList<>(ordered);
    }

    private static void addAfterRequired(Plugin p, Map<String, Plugin> byId, Set<Plugin> ordered,
                                         Set<Plugin> visiting) {
        if (ordered.contains(p) || !visiting.add(p)) {
            return;
        }
        if (p.requires != null) {
            for (String dependency : p.requires.keySet()) {
                Plugin required = byId.get(dependency);
                if (required != null) {
                    addAfterRequired(required, byId, ordered, visiting);
                }
            }
        }
        ordered.add(p);
    }

    private static boolean isStructuredPlugin(Plugin p) {
        String path = p.path == null ? "" : p.path.toLowerCase(Locale.ROOT);
        return path.endsWith(PluginsConstants.PLUGIN_EXT_ELYX) || path.endsWith(PluginsConstants.PLUGIN_EXT_EAF);
    }

    /**
     * Elyx {@code requires}: требуемый плагин должен быть установлен, включён и
     * не старше объявленной версии. Проверяем перед загрузкой — иначе плагин
     * падает уже внутри своего кода, и причина теряется.
     */
    private String checkRequiredPlugins(Plugin p) {
        if (p.requires == null || p.requires.isEmpty()) {
            return null;
        }
        for (Map.Entry<String, String[]> entry : p.requires.entrySet()) {
            String depId = entry.getKey();
            String minVersion = entry.getValue() == null ? null : entry.getValue()[0];
            Plugin dep = getPlugin(depId);
            if (dep == null) {
                return "requires plugin " + depId + " (not installed)";
            }
            if (!dep.enabled) {
                return "requires plugin " + depId + " (disabled)";
            }
            if (minVersion != null && !checkVersionConstraint(">=" + minVersion, dep.version)) {
                return "requires plugin " + depId + " >= " + minVersion
                        + " (installed " + dep.version + ")";
            }
        }
        return null;
    }

    boolean canLoadPlugin(Plugin plugin) {
        return plugin != null && isMetadataIdentity(plugin.id) && plugin.enabled && isRuntimeDispatchAllowed()
                && isPluginRuntimeEnabled(plugin.id);
    }

    private boolean loadPluginInternal(Plugin p) {
        if (isReplacementRecoveryUnavailable() || !canLoadPlugin(p)) return false;
        String knownPath = p.id == null ? null : knownPaths.get(p.id);
        if (knownPath == null) {
            p.loaded = false;
            p.loadError = "unknown plugin";
            return false;
        }
        if (!knownPath.equals(p.path)) {
            FileLog.w("PluginsController: path of " + p.id + " was changed outside the engine, restored");
            p.path = knownPath;
        }
        // A manual enable, an install and a cold start must enforce the same checks.
        // Read the registered file, not version fields on the exposed Plugin object.
        Plugin metadata = readPluginMetadata(new File(knownPath));
        if (!p.id.equals(metadata.id) || metadata.loadError != null) {
            p.loaded = false;
            p.loadError = metadata.loadError != null ? metadata.loadError : "plugin id changed";
            p.loadDebug = metadata.loadDebug;
            return false;
        }
        String missingDependency = checkRequiredPlugins(p);
        if (missingDependency != null) {
            p.loaded = false;
            p.loadError = missingDependency;
            return false;
        }
        if (!canLoadPlugin(p)) return false;
        String result = PythonPluginsEngine.getInstance().loadPlugin(p);
        try {
            JSONObject root = new JSONObject(result);
            if (root.optBoolean("blockedByMode")) return false;
            if (root.optBoolean("ok")) {
                p.loaded = true;
                p.loadError = null;
                p.loadDebug = null;
                p.hasSettings = root.optBoolean("has_settings", false);
                JSONObject handles = root.optJSONObject("handles");
                p.handlesAppEvent = handles == null || handles.optBoolean("app_event", true);
                p.handlesPreRequest = handles == null || handles.optBoolean("pre_request", true);
                p.handlesPostRequest = handles == null || handles.optBoolean("post_request", true);
                p.handlesUpdate = handles == null || handles.optBoolean("update", true);
                p.handlesUpdates = handles == null || handles.optBoolean("updates", true);
                p.handlesSendMessage = handles == null || handles.optBoolean("send_message", true);
                notifyPluginSettings(p.id, p.hasSettings);
                return true;
            }
            p.loaded = false;
            p.loadError = root.optString("error", "load failed");
            p.loadDebug = root.optString("debug", null);
            return false;
        } catch (Exception e) {
            p.loaded = false;
            p.loadError = "load failed";
            return false;
        }
    }

    /** Group user permission/trust edits under the same ownership as installation. */
    public boolean runPluginPolicyMutation(Runnable change) {
        if (PluginSinkGate.refuseFromPlugin("pluginPolicyMutation", false)
                || isReplacementRecoveryUnavailable() || !lifecycleMutation.tryLock()) return false;
        try {
            change.run();
            return true;
        } finally {
            unlockLifecycleMutation();
        }
    }

    private void unlockLifecycleMutation() {
        lifecycleMutation.unlock();
        if (lifecycleMutation.isHeldByCurrentThread()) return;
        enqueuePendingUnload();
        enqueuePendingDisables();
        // Safe mode still needs discovery for the manager; the actual scan
        // returns before any plugin loads. Do not strand recovery's deferred scan.
        enqueuePendingRescan();
        enqueuePendingReloads();
    }

    /** Called with runtimeModeMonitor held, before the state becomes visible. */
    private void markUnloadPending() {
        unloadPending = true;
        advanceRuntimeModeEpoch();
    }

    private void enqueuePendingUnload() {
        if (!unloadPending || unloadingAll || replacingPluginId != null
                || !unloadQueued.compareAndSet(false, true)) return;
        try {
            PythonPluginsEngine.getInstance().runOnEngine(() -> {
                unloadQueued.set(false);
                unloadAllPending();
            });
        } catch (RuntimeException e) {
            unloadQueued.set(false);
            FileLog.e("PluginsController: cannot queue plugin teardown", e);
            notifyPluginsChanged();
        }
    }

    /** Internal synchronous teardown, including a failed replacement rollback.
     * UI master toggles/restart use the engine queue instead. */
    private void unloadAll() {
        synchronized (runtimeModeMonitor) {
            markUnloadPending();
        }
        unloadAllPending();
    }

    private void unloadAllPending() {
        if (!unloadPending || !lifecycleMutation.tryLock()) return;
        boolean performed = false;
        try {
            synchronized (runtimeModeMonitor) {
                if (!unloadPending || unloadingAll) return;
                // Keep dispatch closed through actual teardown, even if the
                // stored master preference has already been enabled again.
                unloadingAll = true;
                unloadPending = false;
            }
            performed = true;
            boolean completed = false;
            try {
                unloadAllLocked();
                completed = true;
            } finally {
                synchronized (runtimeModeMonitor) {
                    // Requests made during this teardown are already satisfied:
                    // no plugin could load while unloadingAll was true.
                    if (completed) unloadPending = false;
                    advanceRuntimeModeEpoch();
                    unloadingAll = false;
                }
            }
        } finally {
            unlockLifecycleMutation();
            if (performed) notifyPluginsChanged();
        }
    }

    private void unloadAllLocked() {
        List<Plugin> snapshot = getPluginsSnapshot();
        for (Plugin p : snapshot) {
            if (p.loaded) {
                unregisterPluginHooks(p.id);
                PythonPluginsEngine.getInstance().unload(p);
            }
        }
        sendMessageHooks.clear();
        requestHooks.clear();
        requestHooksSubstring.clear();
        updateHooks.clear();
        updatesContainerHooks.clear();
        hookPriorities.clear();
        invalidateHookTargets();
        synchronized (menuItems) {
            menuItems.clear();
        }
    }

    public boolean setPluginEnabled(String id, boolean enabled) {
        if (isReplacementRecoveryUnavailable() || replacingPluginId != null || !lifecycleMutation.tryLock()) return false;
        try {
            return setPluginEnabledLocked(id, enabled, null);
        } finally {
            unlockLifecycleMutation();
        }
    }

    private boolean setPluginEnabledLocked(String id, boolean enabled, Long enableGeneration) {
        if (!isMetadataIdentity(id) || PluginSinkGate.refuseFromPlugin("setPluginEnabled", true)) {
            return false;
        }
        Plugin p = getPlugin(id);
        if (p == null) {
            return false;
        }
        synchronized (disableMonitor) {
            // An earlier accepted disable owns the ID through actual teardown.
            // A new explicit enable may retry after it completes.
            if (enabled && (pendingDisables.containsKey(id)
                    || PluginReplacementState.isForcedDisabled(preferences, id)
                    || enableGeneration != null && !enableGeneration.equals(disableGenerations.getOrDefault(id, 0L)))) return false;
            if (enabled) {
                preferences.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, true).apply();
            } else {
                if (!preferences.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, false).commit()) return false;
                disableGenerations.put(id, runtimeDispatchEpoch.incrementAndGet());
            }
            p.enabled = enabled;
        }
        if (!PythonPluginsEngine.getInstance().isStarted()) return true;
        if (enabled && !p.loaded && !isSafeMode()) {
            return loadPluginInternal(p);
        } else if (!enabled && p.loaded) {
            unregisterPluginHooks(id);
            final PluginToggleTrace trace = PluginToggleTrace.current();
            if (trace != null) trace.mark("hooks removed");
            PythonPluginsEngine.getInstance().unload(p);
        }
        return true;
    }

    public void setPluginEnabled(String id, boolean enabled, Utilities.Callback<String> callback) {
        final PluginToggleTrace trace = PluginToggleTrace.start(id, enabled);
        // Validate the actual caller before handing work to the engine thread.
        if (!isMetadataIdentity(id) || PluginSinkGate.refuseFromPlugin("setPluginEnabled", true)) {
            deliverToggleResult(callback, trace, id, false);
            return;
        }
        if (!enabled && PluginSinkGate.callingPlugin() == null) {
            requestPluginDisable(id, callback, trace);
            return;
        }
        // Keep the synchronous SDK/dev toggle contract for trusted plugin
        // callers; only host user intent can arm the restart-safe marker.
        final Long enableGeneration;
        final boolean enableBlocked;
        synchronized (disableMonitor) {
            enableGeneration = enabled ? disableGenerations.getOrDefault(id, 0L) : null;
            enableBlocked = enabled && (pendingDisables.containsKey(id)
                    || preferences != null && PluginReplacementState.isForcedDisabled(preferences, id));
        }
        if (enableBlocked) {
            deliverToggleResult(callback, trace, id, false);
            return;
        }
        try {
            PythonPluginsEngine.getInstance().runOnEngine(() -> {
                trace.enterEngine();
                boolean ok = false;
                try {
                    if (!isReplacementRecoveryUnavailable() && replacingPluginId == null && lifecycleMutation.tryLock()) {
                        try { ok = setPluginEnabledLocked(id, enabled, enableGeneration); }
                        finally { unlockLifecycleMutation(); }
                    }
                } finally {
                    trace.leaveEngine();
                    deliverToggleResult(callback, trace, id, ok);
                }
            });
        } catch (RuntimeException e) {
            FileLog.e("PluginsController: cannot queue plugin toggle", e);
            deliverToggleResult(callback, trace, id, false);
        }
    }

    private static void deliverToggleResult(Utilities.Callback<String> callback, PluginToggleTrace trace,
                                            String id, boolean ok) {
        if (callback != null) {
            AndroidUtilities.runOnUIThread(() -> {
                try { callback.run(ok ? null : id); }
                finally { trace.finish(ok); }
            });
        } else trace.finish(ok);
    }

    private void requestPluginDisable(String id, Utilities.Callback<String> callback, PluginToggleTrace trace) {
        Plugin requested = getPlugin(id);
        if ((requested == null && !knownPaths.containsKey(id)) || isReplacementRecoveryUnavailable() || preferences == null) {
            deliverToggleResult(callback, trace, id, false);
            return;
        }
        boolean accepted = false;
        synchronized (disableMonitor) {
            try {
                // Commit outside lifecycleMutation: a journal captures only
                // ordinary enabled state, never this user override. Recovery
                // and rollback must honor it even if the process dies now.
                PendingDisable pending = pendingDisables.get(id);
                if (pending == null) {
                    PluginReplacementState.recordForcedDisable(preferences, id);
                    disableGenerations.put(id, runtimeDispatchEpoch.incrementAndGet());
                    pending = new PendingDisable(requested, trace);
                    pendingDisables.put(id, pending);
                }
                pending.completions.add(new ToggleCompletion(callback, trace));
                accepted = true;
            } catch (java.io.IOException | RuntimeException e) {
                FileLog.e("PluginsController: cannot persist plugin disable", e);
            }
        }
        if (!accepted) {
            deliverToggleResult(callback, trace, id, false);
            return;
        }
        // The durable marker already closes this owner's admission, even
        // while another lifecycle operation delays its actual teardown.
        notifyPluginsChanged();
        enqueuePendingDisables();
    }

    private void enqueuePendingDisables() {
        synchronized (disableMonitor) {
            if (pendingDisables.isEmpty() || disableQueued || lifecycleMutation.isLocked()
                    || replacingPluginId != null) return;
            disableQueued = true;
        }
        try {
            PythonPluginsEngine.getInstance().runOnEngine(this::drainPendingDisable);
        } catch (RuntimeException e) {
            Map<String, PendingDisable> failed;
            synchronized (disableMonitor) {
                failed = new java.util.LinkedHashMap<>(pendingDisables);
                pendingDisables.clear();
                disableQueued = false;
            }
            // Leave durable overrides intact for a retry or the next startup.
            FileLog.e("PluginsController: cannot queue plugin disable", e);
            for (Map.Entry<String, PendingDisable> entry : failed.entrySet()) {
                finishPluginDisable(entry.getKey(), entry.getValue(), false);
            }
        }
    }

    private void drainPendingDisable() {
        if (PluginSinkGate.refuseFromPlugin("drainPendingDisable", false)) return;
        if (!lifecycleMutation.tryLock()) {
            synchronized (disableMonitor) { disableQueued = false; }
            enqueuePendingDisables();
            return;
        }
        String id = null;
        PendingDisable pending = null;
        boolean ok = false;
        try {
            synchronized (disableMonitor) {
                Iterator<Map.Entry<String, PendingDisable>> iterator = pendingDisables.entrySet().iterator();
                if (iterator.hasNext()) {
                    Map.Entry<String, PendingDisable> entry = iterator.next();
                    id = entry.getKey();
                    pending = entry.getValue();
                }
            }
            if (pending != null && !isReplacementRecoveryUnavailable()) {
                pending.trace.enterEngine();
                try {
                    Plugin p = getPlugin(id);
                    if (p == null) p = pending.requested; // detached during discovery
                    if (p != null) p.enabled = false;
                    unregisterPluginHooks(id);
                    pending.trace.mark("hooks removed");
                    // A previous failed bridge call may have left a live Python
                    // record even if Java's row appears unloaded. Retry by ID and
                    // verify retirement before clearing the durable OFF fence.
                    if (!PythonPluginsEngine.getInstance().unloadForDisable(id, p)) {
                        throw new java.io.IOException("plugin teardown could not be verified");
                    }
                    // If the original row disappeared, the durable OFF
                    // tombstone is still intentional. Never recreate the row.
                    synchronized (disableMonitor) {
                        PluginReplacementState.finishForcedDisable(preferences, id);
                        pendingDisables.remove(id);
                        ok = true;
                    }
                } finally {
                    pending.trace.leaveEngine();
                }
            }
        } catch (Throwable t) {
            FileLog.e("PluginsController: plugin disable failed", t);
        } finally {
            synchronized (disableMonitor) {
                if (id != null && !ok) pendingDisables.remove(id);
                disableQueued = false;
            }
            unlockLifecycleMutation();
        }
        if (pending != null) finishPluginDisable(id, pending, ok);
        enqueuePendingDisables();
    }

    private void finishPluginDisable(String id, PendingDisable pending, boolean ok) {
        notifyPluginsChanged();
        AndroidUtilities.runOnUIThread(() -> {
            for (ToggleCompletion completion : pending.completions) {
                try {
                    if (completion.callback != null) completion.callback.run(ok ? null : id);
                } catch (Throwable t) {
                    FileLog.e("PluginsController: plugin disable callback failed", t);
                } finally { completion.trace.finish(ok); }
            }
        });
    }

    private Plugin restoreDetached(String id) {
        String path = knownPaths.get(id);
        if (path == null || !new File(path).isFile()) {
            return null;
        }
        Plugin fresh = readPluginMetadata(new File(path));
        if (fresh == null || !id.equals(fresh.id)) {
            return null;
        }
        fresh.enabled = preferences.getBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, true);
        synchronized (this) {
            Plugin raced = plugins.get(id);
            if (raced != null) {
                return raced;
            }
            plugins.put(id, fresh);
            return fresh;
        }
    }

    public void rescanPlugins(Runnable onDone) {
        final String caller = PluginSinkGate.callingPlugin();
        PythonPluginsEngine.getInstance().runOnEngine(() -> {
            try {
                runRescanAsCaller(caller, this::rescanPlugins);
            } catch (Throwable t) {
                FileLog.e("PluginsController: rescan failed", t);
            } finally {
                if (onDone != null) {
                    AndroidUtilities.runOnUIThread(() -> runRescanAsCaller(caller, onDone));
                }
            }
        });
    }

    private static void runRescanAsCaller(String caller, Runnable work) {
        if (caller == null) {
            work.run();
            return;
        }
        String previous = PluginRuntime.enter(caller);
        try {
            work.run();
        } finally {
            PluginRuntime.exit(previous);
        }
    }

    public enum ReloadResult { RELOADED, DISABLED, MODE_BLOCKED, FAILED, NOT_FOUND }

    /** Compatibility callback still runs once, but only after a real terminal
     * reload attempt or an explicit blocked/error result. */
    public void reloadPlugin(String id, Runnable onDone) {
        reloadPluginWithResult(id, onDone == null ? null : result -> onDone.run());
    }

    /** Retain requests that lose to a concurrent lifecycle transaction.
     * Coalesce only requests for the same ID which have not started yet. */
    public void reloadPluginWithResult(String id, Utilities.Callback<ReloadResult> onDone) {
        if (!isMetadataIdentity(id)) {
            deliverReloadResult(onDone, ReloadResult.NOT_FOUND);
            return;
        }
        // Check the actual caller before transferring work to the engine thread.
        if (PluginSinkGate.refuseForeign(id, "reloadPlugin")) {
            deliverReloadResult(onDone, ReloadResult.FAILED);
            return;
        }
        synchronized (reloadMonitor) {
            List<Utilities.Callback<ReloadResult>> callbacks = pendingReloads.computeIfAbsent(id, key -> new ArrayList<>());
            if (onDone != null) callbacks.add(onDone);
        }
        enqueuePendingReloads();
    }

    private static void deliverReloadResult(Utilities.Callback<ReloadResult> callback, ReloadResult result) {
        if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(result));
    }

    private void enqueuePendingReloads() {
        synchronized (reloadMonitor) {
            if (pendingReloads.isEmpty() || reloadQueued || lifecycleMutation.isLocked() || replacingPluginId != null) return;
            reloadQueued = true;
        }
        try {
            PythonPluginsEngine.getInstance().runOnEngine(this::drainPendingReload);
        } catch (RuntimeException e) {
            List<Utilities.Callback<ReloadResult>> failed = new ArrayList<>();
            synchronized (reloadMonitor) {
                for (List<Utilities.Callback<ReloadResult>> callbacks : pendingReloads.values()) failed.addAll(callbacks);
                pendingReloads.clear();
                reloadQueued = false;
            }
            FileLog.e("PluginsController: cannot queue plugin reload", e);
            for (Utilities.Callback<ReloadResult> callback : failed) deliverReloadResult(callback, ReloadResult.FAILED);
        }
    }

    private void drainPendingReload() {
        if (!lifecycleMutation.tryLock()) {
            // The winning owner will enqueue again when it releases the lock.
            // Recheck after clearing the queue flag to cover an unlock racing
            // this failed tryLock, without spinning while another owner works.
            synchronized (reloadMonitor) { reloadQueued = false; }
            enqueuePendingReloads();
            return;
        }
        List<Utilities.Callback<ReloadResult>> callbacks = Collections.emptyList();
        ReloadResult result = ReloadResult.FAILED;
        String id = null;
        try {
            synchronized (reloadMonitor) {
                Iterator<Map.Entry<String, List<Utilities.Callback<ReloadResult>>>> iterator = pendingReloads.entrySet().iterator();
                if (iterator.hasNext()) {
                    Map.Entry<String, List<Utilities.Callback<ReloadResult>>> request = iterator.next();
                    id = request.getKey();
                    callbacks = request.getValue();
                    iterator.remove();
                }
            }
            if (id != null) result = reloadPluginLocked(id);
        } catch (Throwable t) {
            FileLog.e("PluginsController: plugin reload failed", t);
        } finally {
            unlockLifecycleMutation();
            synchronized (reloadMonitor) { reloadQueued = false; }
        }
        try {
            if (id != null) notifyPluginsChanged();
            for (Utilities.Callback<ReloadResult> callback : callbacks) deliverReloadResult(callback, result);
        } finally {
            enqueuePendingReloads();
        }
    }

    /** Synchronous legacy entry: defer rather than lose a busy request. */
    public void reloadPlugin(String id) {
        if (!isMetadataIdentity(id) || PluginSinkGate.refuseForeign(id, "reloadPlugin")) return;
        if (replacingPluginId != null || !lifecycleMutation.tryLock()) {
            reloadPluginWithResult(id, null);
            return;
        }
        try {
            reloadPluginLocked(id);
        } finally {
            unlockLifecycleMutation();
        }
    }

    private ReloadResult reloadPluginLocked(String id) {
        if (PluginSinkGate.refuseForeign(id, "reloadPlugin")) return ReloadResult.FAILED;
        Plugin p = getPlugin(id);
        if (p == null && (!isRuntimeDispatchAllowed() || !PythonPluginsEngine.getInstance().isStarted())) {
            return knownPaths.containsKey(id) ? ReloadResult.MODE_BLOCKED : ReloadResult.NOT_FOUND;
        }
        if (p == null) p = restoreDetached(id);
        if (p == null) return ReloadResult.NOT_FOUND;
        if (!p.enabled || !preferences.getBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, p.enabled)) {
            return ReloadResult.DISABLED;
        }
        // A saved permission change is already enforced at callback boundaries.
        // Do not execute code in Safe Mode/OFF; normal startup will load it using
        // the saved state. Do not claim that a reload happened in this mode.
        if (!isRuntimeDispatchAllowed() || !PythonPluginsEngine.getInstance().isStarted()) return ReloadResult.MODE_BLOCKED;
        if (!canLoadPlugin(p)) return ReloadResult.MODE_BLOCKED;
        if (p.loaded) {
            unregisterPluginHooks(id);
            PythonPluginsEngine.getInstance().unload(p);
        }
        String path = knownPaths.get(id);
        if (path == null) return ReloadResult.NOT_FOUND;
        p.path = path;
        Plugin fresh = readPluginMetadata(new File(path));
        if (fresh == null || !id.equals(fresh.id) || fresh.loadError != null) {
            p.loadError = fresh != null && fresh.loadError != null ? fresh.loadError : "plugin metadata unavailable or ID changed";
            return ReloadResult.FAILED;
        }
        p.name = fresh.name;
        p.description = fresh.description;
        p.author = fresh.author;
        p.version = fresh.version;
        p.icon = fresh.icon;
        p.appVersion = fresh.appVersion;
        p.sdkVersion = fresh.sdkVersion;
        p.beta = fresh.beta;
        p.requires = fresh.requires;
        p.requirements = fresh.requirements;
        p.permissions = fresh.permissions;
        p.permissionsDeclared = fresh.permissionsDeclared;
        p.loadError = null;
        if (loadPluginInternal(p)) return ReloadResult.RELOADED;
        return isRuntimeDispatchAllowed() ? ReloadResult.FAILED : ReloadResult.MODE_BLOCKED;
    }

    // ---------- установка/удаление ----------

    public interface InstallCallback {
        void onResult(boolean ok, String error, Plugin plugin);
    }

    private boolean awaitEngineStarted() {
        if (isReplacementRecoveryUnavailable()) return false;
        PythonPluginsEngine engine = PythonPluginsEngine.getInstance();
        if (Thread.currentThread().isInterrupted()) {
            return false;
        }
        if (engine.isStarted()) {
            return true;
        }

        // Measure the deadline before submitting startup, not after it.
        final long deadline = android.os.SystemClock.elapsedRealtime() + 30_000L;
        final java.util.concurrent.CountDownLatch delivered = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicReference<Boolean> result = new java.util.concurrent.atomic.AtomicReference<>();
        engine.ensureStarted(appContext, ok -> {
            // Only the first receipt counts, and a late success cannot revive
            // this wait. A timely callback remains valid if the waiter is
            // scheduled after the deadline.
            boolean timelySuccess = ok && android.os.SystemClock.elapsedRealtime() < deadline;
            if (result.compareAndSet(null, timelySuccess)) {
                delivered.countDown();
            }
        });
        try {
            long remaining = Math.max(0L, deadline - android.os.SystemClock.elapsedRealtime());
            delivered.await(remaining, java.util.concurrent.TimeUnit.MILLISECONDS);
            return Boolean.TRUE.equals(result.get());
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Прочитать метаданные файла, не устанавливая его. Разбор идёт AST-парсером,
     * без выполнения кода плагина — можно показывать пользователю до согласия.
     * Колбэк зовётся в потоке файловых операций.
     */
    public void readMetadataAsync(File source, org.telegram.messenger.Utilities.Callback<Plugin> callback) {
        fileExecutor.execute(() -> {
            Plugin plugin = null;
            try {
                if (awaitEngineStarted()) {
                    // Every review (not only experimental compatibility consent) binds
                    // metadata and scan evidence to the same sealed source snapshot.
                    File reviewed = PluginReplacementState.snapshotFile(appContext, ".plugin-review-", pluginFileExtension(source));
                    try {
                        copyFile(source, reviewed);
                        String digest = PluginVersionRequirements.fingerprint(reviewed);
                        String json = PythonPluginsEngine.getInstance().readMetadataJsonUncached(reviewed.getAbsolutePath());
                        Plugin preview = parsePluginMetadata(reviewed, json);
                        preview.path = source.getAbsolutePath();
                        if (json != null && new JSONObject(json).optBoolean("ok") && PLUGIN_ID.matcher(preview.id).matches()) {
                            preview.reviewedCapabilities = PluginCapabilityScan.scan(reviewed);
                            if (!PluginVersionRequirements.matchesReview(reviewed, digest)
                                    || !PluginVersionRequirements.matchesReview(source, digest)) {
                                preview.loadError = "plugin file changed; review it again";
                            } else {
                                preview.reviewedFileDigest = digest;
                                if (PluginVersionRequirements.canApproveAppMinimum(preview.appVersion, preview.sdkVersion)) {
                                    preview.appVersionReviewDigest = digest;
                                }
                            }
                        }
                        plugin = preview;
                    } finally {
                        if (!reviewed.delete()) FileLog.w("PluginsController: could not delete review copy");
                    }
                }
            } catch (Throwable t) {
                FileLog.e("PluginsController: metadata preview failed", t);
            }
            if (callback != null) {
                callback.run(plugin);
            }
        });
    }

    public static final String MIGRATION_ALREADY_PRESENT = "migration_already_present";
    public static final String MIGRATION_ENGINE_UNAVAILABLE = "Python engine failed to start";

    /**
     * First-launch migration installs new code only, always disabled and
     * isolated. Does not copy any grant/settings/enabled state from a backup.
     * The same file executor as ordinary installs serializes the duplicate
     * check and registration; the synchronized section also excludes a
     * concurrent rescan seeing a half-installed or default-enabled file.
     */
    public void installPluginForMigration(File source, String expectedId, InstallCallback callback) {
        if (PluginSinkGate.refuseFromPlugin("installPluginForMigration", false)
                || source == null || !source.isFile() || preferences == null) {
            deliver(callback, false, "migration unavailable", null);
            return;
        }
        fileExecutor.execute(() -> {
            File staged = null;
            String reservedId = null;
            boolean published = false;
            boolean lockHeld = false;
            try {
                boolean engineReady;
                try {
                    engineReady = awaitEngineStarted();
                } catch (RuntimeException startupError) {
                    // Startup could not be scheduled. No candidate metadata,
                    // source copy or reservation has been touched yet.
                    FileLog.e("PluginsController: migration engine startup unavailable", startupError);
                    engineReady = false;
                }
                if (!engineReady) {
                    deliver(callback, false, MIGRATION_ENGINE_UNAVAILABLE, null);
                    return;
                }
                String sourceName = source.getName().toLowerCase(java.util.Locale.ROOT);
                final String ext;
                if (sourceName.endsWith(PluginsConstants.PLUGIN_EXT_ELYX)) {
                    ext = PluginsConstants.PLUGIN_EXT_ELYX;
                } else if (sourceName.endsWith(PluginsConstants.PLUGIN_EXT_EAF)) {
                    ext = PluginsConstants.PLUGIN_EXT_EAF;
                } else if (sourceName.endsWith(PluginsConstants.PLUGIN_EXT)
                        || sourceName.endsWith(PluginsConstants.PLUGIN_EXT_PY)) {
                    ext = PluginsConstants.PLUGIN_EXT_PY;
                } else {
                    deliver(callback, false, "unsupported plugin format", null);
                    return;
                }
                // Stage exact bytes before either metadata reader. The hidden
                // file is ignored by discovery, and the migration path never
                // populates metadata caches for staging paths.
                staged = File.createTempFile(".migration-", ext, getPluginsDir());
                copyFile(source, staged);
                try (FileOutputStream durable = new FileOutputStream(staged, true)) {
                    durable.getFD().sync();
                }
                final String stagedDigest = PluginVersionRequirements.fingerprint(staged);
                // Preserve migration's stricter existing data-only archive policy.
                if (!PluginsConstants.PLUGIN_EXT_PY.equals(ext)
                        && !PythonPluginsEngine.getInstance().isMigrationSafeArchive(staged.getAbsolutePath())) {
                    deliver(callback, false, "archive metadata is not safe for migration", null);
                    return;
                }
                Plugin plugin = readPluginMetadata(staged, false);
                if (!PluginVersionRequirements.matchesReview(staged, stagedDigest)
                        || plugin == null || plugin.loadError != null || plugin.id == null
                        || !PLUGIN_ID.matcher(plugin.id).matches()
                        || (expectedId != null && !expectedId.equals(plugin.id))) {
                    deliver(callback, false, "invalid or incompatible plugin metadata", null);
                    return;
                }
                final String id = plugin.id;
                final String enabledKey = PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id;
                final String pendingKey = "migration_pending_" + id;
                if (!lifecycleMutation.tryLock()) {
                    deliver(callback, false, "plugin operation in progress; try again", null);
                    return;
                }
                lockHeld = true;
                if (isReplacementRecoveryUnavailable() || replacingPluginId != null) {
                    deliver(callback, false, "plugin operation in progress; try again", null);
                    return;
                }
                synchronized (this) {
                    // Only remove an orphan reservation created by this migration protocol.
                    // Never clear a real installed plugin or an existing grant.
                    boolean hasGrant = PluginPermissions.hasRecord(id);
                    java.util.List<String> storedGrants = hasGrant ? PluginPermissions.getStored(id) : null;
                    boolean recoverReservation = preferences.getBoolean(pendingKey, false)
                            && !preferences.getBoolean(enabledKey, true)
                            && (!hasGrant || storedGrants != null && storedGrants.isEmpty()
                                    && PluginTrustLevel.getLevel(id) == PluginTrustLevel.ISOLATED);
                    // The disk check also covers an installed plugin whose
                    // metadata was not scanned because its engine was off. An
                    // owned reservation is retryable without clearing its marker
                    // or disabled flag before the replacement is safely published.
                    if (getPlugin(id) != null || knownPaths.containsKey(id)
                            || hasCanonicalEntry(getPluginsDir(), id)
                            || !recoverReservation && (preferences.contains(enabledKey) || hasGrant)) {
                        deliver(callback, false, MIGRATION_ALREADY_PRESENT, null);
                        return;
                    }
                    File dest = new File(getPluginsDir(), id + ext);
                    if (!PluginVersionRequirements.matchesReview(staged, stagedDigest)) {
                        deliver(callback, false, "migration source changed; try again", null);
                        return;
                    }
                    reservedId = id;
                    // Persist disabled before the plugin file becomes visible.
                    // rescanPlugins defaults missing enabled keys to true.
                    if (!preferences.edit().putBoolean(enabledKey, false).putBoolean(pendingKey, true).commit()) {
                        throw new java.io.IOException("could not save disabled state");
                    }
                    markUnconsented(id); // isolated level, no granted permissions
                    java.util.List<String> granted = PluginPermissions.getStored(id);
                    if (granted == null || !granted.isEmpty()
                            || PluginTrustLevel.getLevel(id) != PluginTrustLevel.ISOLATED
                            || !PluginVersionRequirements.matchesReview(staged, stagedDigest)) {
                        throw new java.io.IOException("could not establish isolated migration state");
                    }
                    // Initial publication is exclusive; a late target can never
                    // be overwritten by renameTo. Do not remove the disabled
                    // reservation if another canonical entry has appeared.
                    if (hasCanonicalEntry(getPluginsDir(), id)
                            || !PluginReplacementState.DISK.publishMigration(staged, dest)) {
                        deliver(callback, false, MIGRATION_ALREADY_PRESENT, null);
                        return;
                    }
                    published = true;
                    PluginReplacementState.DISK.syncDirectory(getPluginsDir());
                    if (!PluginVersionRequirements.matchesReview(dest, stagedDigest)) {
                        throw new java.io.IOException("migrated plugin source changed; left disabled for review");
                    }
                    preferences.edit().remove(pendingKey).commit();
                    plugin.path = dest.getAbsolutePath();
                    plugin.enabled = false;
                    knownPaths.put(id, plugin.path);
                    plugins.put(id, plugin);
                    // Do not call loadPluginInternal, even when the engine is enabled.
                }
                deliver(callback, true, null, plugin);
            } catch (Exception e) {
                FileLog.e("PluginsController: migration install failed", e);
                deliver(callback, false, "migration install failed", null);
            } finally {
                if (staged != null) {
                    staged.delete();
                }
                try {
                    if (!published && reservedId != null && !hasCanonicalEntry(getPluginsDir(), reservedId)) {
                        // Only remove this failed migration's own reservation.
                        // If a target appeared, keep it conservatively disabled.
                        PluginPermissions.clear(reservedId);
                        PluginTrustLevel.clear(reservedId);
                        preferences.edit().remove(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + reservedId)
                                .remove("migration_pending_" + reservedId).commit();
                    }
                } catch (Exception e) {
                    FileLog.e("PluginsController: could not safely clear migration reservation", e);
                } finally {
                    if (lockHeld) unlockLifecycleMutation();
                }
            }
        });
    }

    /**
     * Установить плагин из .py/.plugin-файла. Асинхронно, колбэк на UI-потоке.
     * Валидация метаданных — до копирования; при совпадении id — перезапись.
     */
    public void installPlugin(File source, InstallCallback callback) {
        installPlugin(source, true, callback);
    }

    public void installPlugin(File source, boolean enable, InstallCallback callback) {
        installPlugin(source, enable, false, callback);
    }

    public void installPlugin(File source, boolean enable, boolean keepEnabledState, InstallCallback callback) {
        installPlugin(source, enable, keepEnabledState, null, null, null, null, false, callback);
    }

    /** Static identity/version/dependency evidence from one exact backup source. */
    static final class BackupSourceMetadata {
        final String id, version;
        final Map<String, String> requires;

        BackupSourceMetadata(String id, String version, Map<String, String> requires) {
            this.id = id;
            this.version = version;
            this.requires = Collections.unmodifiableMap(new java.util.LinkedHashMap<>(requires));
        }
    }

    static final class BackupSourceRequest {
        final File source;
        final String id, digest;
        BackupSourceRequest(File source, String id, String digest) {
            this.source = source;
            this.id = id;
            this.digest = digest;
        }
    }

    static final class BackupSourceInspection {
        final BackupSourceMetadata metadata;
        final String error;
        BackupSourceInspection(BackupSourceMetadata metadata, String error) {
            this.metadata = metadata;
            this.error = error;
        }
    }

    /** Static preflight shares the controller's existing IO queue, so a cold
     * Python startup cannot stall the global backup/file worker or UI. */
    void inspectBackupSources(List<BackupSourceRequest> requests,
                              org.telegram.messenger.Utilities.Callback<List<BackupSourceInspection>> callback) {
        if (PluginSinkGate.refuseFromPlugin("inspectBackupSources", false) || callback == null) {
            throw new IllegalStateException("backup preflight is host-only");
        }
        List<BackupSourceRequest> sources = new ArrayList<>(requests);
        fileExecutor.execute(() -> {
            List<BackupSourceInspection> results = new ArrayList<>();
            for (BackupSourceRequest item : sources) {
                try {
                    results.add(new BackupSourceInspection(readBackupSourceMetadata(item.source, item.id, item.digest), null));
                } catch (Throwable t) {
                    FileLog.e("PluginsController: backup metadata preflight failed", t);
                    results.add(new BackupSourceInspection(null, t.getMessage() == null
                            ? "cannot verify backup source" : t.getMessage()));
                }
            }
            callback.run(Collections.unmodifiableList(results));
        });
    }

    private BackupSourceMetadata readBackupSourceMetadata(File source, String expectedId, String digest) throws Exception {
        if (PluginSinkGate.refuseFromPlugin("readBackupSourceMetadata", false) || isReplacementRecoveryUnavailable()
                || !awaitEngineStarted()) throw new java.io.IOException("Python engine failed to start");
        if (!PluginVersionRequirements.matchesReview(source, digest)) throw new java.io.IOException("backup source changed; review it again");
        String json = PythonPluginsEngine.getInstance().readMetadataJsonUncached(source.getAbsolutePath());
        if (!PluginVersionRequirements.matchesReview(source, digest)) throw new java.io.IOException("backup source changed; review it again");
        if (json == null) throw new java.io.IOException("failed to read metadata");
        JSONObject root = new JSONObject(json);
        if (!root.optBoolean("ok")) throw new java.io.IOException(root.optString("error", "invalid plugin"));
        JSONObject meta = root.getJSONObject("meta");
        String id = meta.optString("id");
        if (!PLUGIN_ID.matcher(id).matches() || !id.equals(expectedId)) throw new java.io.IOException("backup source ID does not match manifest");
        // Backup restores never obtain experimental app-minimum approval.
        String versionError = PluginVersionRequirements.error(JsonUtils.optStringOrNull(meta, "app_version"),
                JsonUtils.optStringOrNull(meta, "sdk_version"), false);
        if (versionError != null) throw new java.io.IOException(versionError);
        Map<String, String> requires = new java.util.LinkedHashMap<>();
        JSONObject deps = meta.optJSONObject("requires");
        if (deps != null) {
            Iterator<String> keys = deps.keys();
            while (keys.hasNext()) {
                String dependency = keys.next();
                JSONObject requirement = deps.optJSONObject(dependency);
                String min = requirement == null ? null : JsonUtils.optStringOrNull(requirement, "min_version");
                if (!isMetadataIdentity(dependency) || requirement == null
                        || min != null && !min.matches("[0-9]{1,9}(?:\\.[0-9]{1,9}){0,3}")) {
                    throw new java.io.IOException("invalid plugin dependency metadata");
                }
                requires.put(dependency, min);
            }
        }
        return new BackupSourceMetadata(id, meta.optString("version", "1.0"), requires);
    }

    /** Read actual registered dependency bytes, not a mutable SDK Plugin.version. */
    String checkBackupInstalledDependency(String id, String minVersion) {
        if (PluginSinkGate.refuseFromPlugin("checkBackupInstalledDependency", false)
                || isReplacementRecoveryUnavailable() || !lifecycleMutation.tryLock()) {
            return "cannot verify required plugin " + id + "; plugin operation in progress";
        }
        try {
            Plugin current = getPlugin(id);
            File file = registeredPluginSourceForReview(id);
            if (current == null && !isRuntimeDispatchAllowed()) {
                // A cold master-OFF/Safe Mode manager may not have discovered
                // its installed sources yet. A deferred new restore can use a
                // sole direct canonical dependency, but never guess an
                // arbitrary legacy filename or register/load code here.
                try {
                    file = soleCanonicalBackupDependency(id);
                } catch (java.io.IOException e) {
                    return "requires plugin " + id + " (ambiguous or invalid canonical source)";
                }
            } else if (current == null) {
                return "requires plugin " + id + " (not installed or registered)";
            }
            if (file == null) return "requires plugin " + id + " (not installed or registered)";
            if ((current != null && !current.enabled)
                    || !preferences.getBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, current == null || current.enabled)) {
                return "requires plugin " + id + " (disabled)";
            }
            MetadataRead read = readPluginMetadataForScan(file);
            if (read == null || read.invalidSource || !id.equals(read.plugin.id) || read.plugin.loadError != null) {
                return "required plugin " + id + " metadata or compatibility unavailable";
            }
            if (current == null) {
                if (isRuntimeDispatchAllowed()) return "requires plugin " + id + " (not registered)";
                try {
                    if (!file.equals(soleCanonicalBackupDependency(id)) || !PluginVersionRequirements.matchesReview(file, read.digest)) {
                        return "requires plugin " + id + " (canonical source changed)";
                    }
                } catch (java.io.IOException e) {
                    return "requires plugin " + id + " (ambiguous or invalid canonical source)";
                }
            }
            if (minVersion != null && !checkVersionConstraint(">=" + minVersion, read.plugin.version)) {
                return "requires plugin " + id + " >= " + minVersion + " (installed " + read.plugin.version + ")";
            }
            return null;
        } finally {
            unlockLifecycleMutation();
        }
    }

    private File soleCanonicalBackupDependency(String id) throws java.io.IOException {
        if (!isMetadataIdentity(id)) return null;
        File directory = getPluginsDir();
        String[] entries = directory.list();
        if (entries == null) throw new java.io.IOException("cannot inspect installed plugin names");
        Set<String> names = new HashSet<>(java.util.Arrays.asList(entries));
        File source = null;
        for (String extension : PLUGIN_FILE_EXTS) {
            String name = id + extension;
            if (!names.contains(name)) continue;
            File candidate = new File(directory, name);
            // Even a directory/dangling symlink at another canonical name is
            // ambiguity evidence. Do not select one of several variants.
            if (source != null || !isRegularDirectManagedSource(candidate)) throw new java.io.IOException("ambiguous canonical dependency");
            source = candidate;
        }
        return source;
    }

    static final class BackupIdentityProof {
        static final class Source {
            final String path, digest;
            Source(String path, String digest) { this.path = path; this.digest = digest; }
        }
        final Set<String> ids, conflicts, names, nonSources;
        final Map<String, Source> sources;
        final Map<String, String> digests;
        final boolean complete;
        BackupIdentityProof(Set<String> ids, Set<String> conflicts, Map<String, Source> sources, boolean complete) {
            this(ids, conflicts, sources, complete, Collections.emptySet(), Collections.emptyMap(), Collections.emptySet());
        }
        BackupIdentityProof(Set<String> ids, Set<String> conflicts, Map<String, Source> sources, boolean complete,
                            Set<String> names, Map<String, String> digests, Set<String> nonSources) {
            this.ids = Collections.unmodifiableSet(new HashSet<>(ids));
            this.conflicts = Collections.unmodifiableSet(new HashSet<>(conflicts));
            this.sources = Collections.unmodifiableMap(new HashMap<>(sources));
            this.complete = complete;
            this.names = Collections.unmodifiableSet(new HashSet<>(names));
            this.digests = Collections.unmodifiableMap(new HashMap<>(digests));
            this.nonSources = Collections.unmodifiableSet(new HashSet<>(nonSources));
        }
    }

    private boolean hasRegisteredOrCanonicalBackupSource(String id) {
        return getPlugin(id) != null || knownPaths.containsKey(id) || hasCanonicalFile(id);
    }

    /** Recheck all directory names and candidate types/bytes, not just paths
     * whose metadata matched a requested ID. A new or edited legacy source
     * can otherwise claim that ID between static parsing and journal creation. */
    private boolean matchesBackupDirectoryFacts(File directory, Set<String> names,
                                                Map<String, String> digests, Set<String> nonSources) {
        try {
            String[] current = directory.list();
            if (current == null || !names.equals(new HashSet<>(java.util.Arrays.asList(current)))) return false;
            for (Map.Entry<String, String> entry : digests.entrySet()) {
                if (!matchesScannedSource(new File(entry.getKey()), entry.getValue())) return false;
            }
            for (String path : nonSources) {
                if (isRegularDirectManagedSource(new File(path))) return false;
            }
            current = directory.list();
            return current != null && names.equals(new HashSet<>(java.util.Arrays.asList(current)));
        } catch (Exception e) {
            FileLog.e("PluginsController: cannot recheck backup source identities", e);
            return false;
        }
    }

    /**
     * Even with the runtime ON, initial discovery may not have registered a
     * legacy source yet. Prove installed identity for every backup target,
     * enabled or disabled, without normalizing files, registering rows,
     * granting consent or loading. Call only on the controller IO worker (or
     * from its held install transaction). A noncanonical source can be
     * replaced only once its exact path is registered and journalled.
     */
    BackupIdentityProof inspectOfflineBackupIdentities(List<String> targetIds) {
        Set<String> requested = new HashSet<>(targetIds);
        Set<String> ids = new HashSet<>(), conflicts = new HashSet<>();
        Map<String, BackupIdentityProof.Source> sources = new HashMap<>();
        if (requested.isEmpty()) return new BackupIdentityProof(ids, conflicts, sources, true);
        if (PluginSinkGate.refuseFromPlugin("inspectOfflineBackupIdentities", false)
                || isReplacementRecoveryUnavailable() || !lifecycleMutation.tryLock()) {
            return new BackupIdentityProof(ids, conflicts, sources, false);
        }
        try {
            File directory = getPluginsDir();
            File[] files = directory.listFiles();
            if (files == null) return new BackupIdentityProof(ids, conflicts, sources, false);
            Set<String> names = new HashSet<>();
            for (File file : files) names.add(file.getName());
            Map<String, String> digests = new HashMap<>(), verifiedOwners = new HashMap<>();
            Map<String, Set<String>> ownership = new HashMap<>();
            Set<String> nonSources = new HashSet<>();
            for (File file : files) {
                String name = file.getName();
                if (name.startsWith(".") || (!name.endsWith(PluginsConstants.PLUGIN_EXT_PY)
                        && !name.endsWith(PluginsConstants.PLUGIN_EXT)
                        && !name.endsWith(PluginsConstants.PLUGIN_EXT_ELYX)
                        && !name.endsWith(PluginsConstants.PLUGIN_EXT_EAF))) continue;
                String path = file.getAbsolutePath();
                // Canonical names, including non-files, are collision evidence
                // only. Metadata, not the filename, verifies actual ownership.
                String canonicalId = canonicalManagedId(file);
                if (requested.contains(canonicalId)) ownership.computeIfAbsent(canonicalId, key -> new HashSet<>()).add(path);
                if (!isRegularDirectManagedSource(file)) {
                    nonSources.add(path);
                    // A previously verified legacy owner is still ambiguity
                    // evidence if its path has become a non-file/symlink.
                    String previous = verifiedSourceOwners.get(path);
                    if (requested.contains(previous)) ownership.computeIfAbsent(previous, key -> new HashSet<>()).add(path);
                    continue;
                }
                MetadataRead read = readPluginMetadataForScan(file);
                if (read == null) return new BackupIdentityProof(ids, conflicts, sources, false);
                digests.put(path, read.digest);
                if (!read.invalidSource && isMetadataIdentity(read.plugin.id)) {
                    verifiedOwners.put(path, read.plugin.id);
                    if (requested.contains(read.plugin.id)) ownership.computeIfAbsent(read.plugin.id, key -> new HashSet<>()).add(path);
                } else {
                    // Previously verified ownership is negative evidence only;
                    // never trust a malformed source's claimed metadata ID.
                    String previous = verifiedSourceOwners.get(path);
                    if (requested.contains(previous)) ownership.computeIfAbsent(previous, key -> new HashSet<>()).add(path);
                }
            }
            if (!matchesBackupDirectoryFacts(directory, names, digests, nonSources)) {
                return new BackupIdentityProof(ids, conflicts, sources, false);
            }
            for (String id : requested) {
                Set<String> paths = ownership.get(id);
                Plugin existing = getPlugin(id);
                String registered = knownPaths.get(id);
                if (paths == null || paths.isEmpty()) {
                    // A stale row/path is not proof of a first install either.
                    if (existing != null || registered != null) conflicts.add(id);
                    continue;
                }
                ids.add(id);
                if (paths.size() != 1) {
                    conflicts.add(id);
                    continue;
                }
                String path = paths.iterator().next();
                if (!id.equals(verifiedOwners.get(path))
                        || (existing != null || registered != null) && !path.equals(registered)
                        || !id.equals(canonicalManagedId(new File(path))) && existing == null) {
                    // A wrong/malformed canonical occupant, ambiguous source,
                    // or unregistered legacy file cannot be safely replaced by
                    // the normal install journal. Hold rather than shadow it.
                    conflicts.add(id);
                } else {
                    sources.put(id, new BackupIdentityProof.Source(path, digests.get(path)));
                }
            }
            return new BackupIdentityProof(ids, conflicts, sources, true, names, digests, nonSources);
        } catch (Exception e) {
            FileLog.e("PluginsController: cannot verify backup identities", e);
            return new BackupIdentityProof(ids, conflicts, sources, false);
        } finally {
            unlockLifecycleMutation();
        }
    }

    void inspectOfflineBackupIdentitiesAsync(List<String> targetIds,
                                              org.telegram.messenger.Utilities.Callback<BackupIdentityProof> callback) {
        if (PluginSinkGate.refuseFromPlugin("inspectOfflineBackupIdentities", false) || callback == null) {
            throw new IllegalStateException("backup preflight is host-only");
        }
        List<String> ids = new ArrayList<>(targetIds);
        fileExecutor.execute(() -> callback.run(inspectOfflineBackupIdentities(ids)));
    }

    /** Backup sources are external replacements; an enabled replacement must
     * have a real runtime trial. Disabled or new sources may be installed off
     * only once their ownership is verified. */
    PluginsBackup.StopKind backupTrialBlock(String id, boolean enabled, BackupIdentityProof proof) {
        if (isReplacementRecoveryUnavailable()) return PluginsBackup.StopKind.RECOVERY;
        if (proof == null || !proof.complete) return PluginsBackup.StopKind.OTHER;
        Plugin existing = getPlugin(id);
        boolean replacement = hasRegisteredOrCanonicalBackupSource(id) || proof.ids.contains(id);
        if (!isRuntimeDispatchAllowed() && (enabled && replacement || existing != null && existing.loaded)) {
            if (isSafeMode()) return PluginsBackup.StopKind.SAFE_MODE;
            if (!isEngineRequested()) return PluginsBackup.StopKind.ENGINE_OFF;
            return PluginsBackup.StopKind.ENGINE_BUSY;
        }
        if (proof.conflicts.contains(id)) return PluginsBackup.StopKind.SOURCE_CONFLICT;
        return PluginsBackup.StopKind.NONE;
    }

    void installPluginFromBackup(File source, String expectedId, String reviewedFileDigest,
                                 boolean enable, String settings, InstallCallback callback) {
        if (PluginSinkGate.refuseFromPlugin("installPluginFromBackup", false)
                || expectedId == null || reviewedFileDigest == null) {
            deliver(callback, false, "backup source could not be verified", null);
            return;
        }
        // Backup restores do not grant compatibility overrides or new consent.
        // They do bind the manifest settings/enable to the exact staged bytes.
        installPlugin(source, enable, false, expectedId, reviewedFileDigest, null,
                settings == null ? null : () -> applyBackupSettings(expectedId, settings), true, callback);
    }

    private void applyBackupSettings(String pluginId, String json) {
        if (PluginSinkGate.refuseFromPlugin("applyBackupSettings", false)
                || !lifecycleMutation.isHeldByCurrentThread() || !java.util.Objects.equals(replacingPluginId, pluginId)) {
            throw new IllegalStateException("backup settings require a host install transaction");
        }
        try {
            JSONObject obj = new JSONObject(json);
            synchronized (replacementSettingsMonitor) {
                requireSettingsMutation(pluginId);
                SharedPreferences.Editor editor = pluginPrefs(pluginId).edit().clear();
                Iterator<String> keys = obj.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    editor.putString(key, obj.optString(key));
                }
                if (!editor.commit()) throw new IllegalStateException("failed to restore plugin settings");
            }
            PythonPluginsEngine.getInstance().invalidateSettingsMirror(pluginId);
        } catch (Exception e) {
            // The authenticated install journal restores the previous settings
            // and source on error instead of reporting a partial backup success.
            throw new IllegalStateException("failed to restore plugin settings", e);
        }
    }

    void installReviewedPlugin(File source, boolean enable, String reviewedPluginId, String reviewedFileDigest,
                               String approvedAppVersionDigest,
                               Runnable applyReviewedPermissions, InstallCallback callback) {
        if (PluginSinkGate.refuseFromPlugin("installReviewedPlugin", false)) {
            deliver(callback, false, "not allowed", null);
            return;
        }
        if (reviewedPluginId == null || reviewedFileDigest == null
                || approvedAppVersionDigest != null && !approvedAppVersionDigest.equals(reviewedFileDigest)) {
            deliver(callback, false, "plugin file changed; review it again", null);
            return;
        }
        installPlugin(source, enable, false, reviewedPluginId, reviewedFileDigest, approvedAppVersionDigest,
                applyReviewedPermissions, false, callback);
    }

    private java.util.Set<String> elyxArtifactSourcePaths(String id, String previousPath) {
        java.util.Set<String> paths = new java.util.HashSet<>();
        for (String ext : PLUGIN_FILE_EXTS) paths.add(new File(getPluginsDir(), id + ext).getAbsolutePath());
        if (previousPath != null) paths.add(previousPath);
        return paths;
    }

    private static String pluginFileExtension(File source) {
        // .elyx/.eaf are ZIP archives and must keep their extension for the metadata parser.
        String name = source.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(PluginsConstants.PLUGIN_EXT_ELYX)) return PluginsConstants.PLUGIN_EXT_ELYX;
        if (name.endsWith(PluginsConstants.PLUGIN_EXT_EAF)) return PluginsConstants.PLUGIN_EXT_EAF;
        return PluginsConstants.PLUGIN_EXT_PY;
    }

    private void installPlugin(File source, boolean enable, boolean keepEnabledState, String reviewedPluginId,
                               String reviewedFileDigest, String approvedAppVersionDigest, Runnable applyReviewedPermissions,
                               boolean backupRestore, InstallCallback callback) {
        final String installer = PluginSinkGate.callingPlugin();
        final boolean installerTrusted = installer != null
                && PluginPermissions.has(installer, PluginPermissions.HOOKS);
        fileExecutor.execute(() -> {
            final PythonPluginsEngine engine;
            try {
                engine = PythonPluginsEngine.getInstance();
                if (!awaitEngineStarted()) {
                    deliver(callback, false, "Python engine failed to start", null);
                    return;
                }
            } catch (Throwable t) {
                FileLog.e("PluginsController: install engine startup failed", t);
                deliver(callback, false, "Python engine failed to start", null);
                return;
            }
            File staged = null;
            PluginReplacementJournal journal = null;
            Plugin existing = null;
            String registeredPath = null;
            boolean previousLoaded = false, managerReview = false, inPlace = false, lockHeld = false, firstInstall = false;
            boolean previousUnloaded = false, preservePip = false;
            Plugin attempted = null;
            BackupIdentityProof backupProof = null;
            BackupIdentityProof.Source backupPrior = null;
            String pipPreserveLease = null;
            try {
                String ext = pluginFileExtension(source);
                File directory = getPluginsDir();
                staged = PluginReplacementState.snapshotFile(appContext, ".plugin-install-", ext);
                copyFile(source, staged);
                String stagedDigest = PluginVersionRequirements.fingerprint(staged);
                if (reviewedFileDigest != null && !reviewedFileDigest.equals(stagedDigest)) {
                    deliver(callback, false, "plugin file changed; review it again", null);
                    return;
                }
                String json = engine.readMetadataJsonUncached(staged.getAbsolutePath());
                if (!PluginVersionRequirements.matchesReview(staged, stagedDigest)) {
                    throw new java.io.IOException("plugin file changed; review it again");
                }
                if (json == null) {
                    deliver(callback, false, "failed to read metadata", null);
                    return;
                }
                JSONObject root = new JSONObject(json);
                if (!root.optBoolean("ok")) {
                    deliver(callback, false, root.optString("error", "invalid plugin"), null);
                    return;
                }
                JSONObject meta = root.getJSONObject("meta");
                String id = meta.optString("id");
                if (!PLUGIN_ID.matcher(id).matches()) {
                    deliver(callback, false, "invalid plugin id", null);
                    return;
                }
                String app = JsonUtils.optStringOrNull(meta, "app_version");
                String sdk = JsonUtils.optStringOrNull(meta, "sdk_version");
                if (reviewedPluginId != null && !reviewedPluginId.equals(id)
                        || approvedAppVersionDigest != null && !PluginVersionRequirements.matchesReview(staged, approvedAppVersionDigest)) {
                    deliver(callback, false, "plugin file changed; review it again", null);
                    return;
                }
                boolean approved = installer == null && id.equals(reviewedPluginId)
                        && approvedAppVersionDigest != null && PluginVersionRequirements.canApproveAppMinimum(app, sdk);
                String versionError = PluginVersionRequirements.error(app, sdk, approved);
                if (versionError != null) {
                    deliver(callback, false, versionError, null);
                    return;
                }
                if (!lifecycleMutation.tryLock()) {
                    deliver(callback, false, "plugin operation in progress; try again", null);
                    return;
                }
                lockHeld = true;
                // Permission changes may have happened while the source was queued/parsing.
                if (installerTrusted && !PluginPermissions.has(installer, PluginPermissions.HOOKS)) {
                    deliver(callback, false, "installer permission changed; try again", null);
                    return;
                }
                if (isReplacementRecoveryUnavailable()) {
                    deliver(callback, false, "plugin replacement recovery required; restart the app", null);
                    return;
                }
                if (backupRestore) {
                    // The mode/installed identity may have changed since the
                    // batch preflight. Recheck under the lifecycle lock before
                    // publishing a journal, unloading, or changing any state.
                    backupProof = inspectOfflineBackupIdentities(Collections.singletonList(id));
                    PluginsBackup.StopKind block = backupTrialBlock(id, enable, backupProof);
                    if (block != PluginsBackup.StopKind.NONE) {
                        deliver(callback, false, PluginsBackup.blockReason(block, id), null);
                        return;
                    }
                    backupPrior = backupProof.sources.get(id);
                }
                // C's execution gate must authorize only the exact staged digest while
                // this host transaction is active, including a first-time installation.
                installationTrial = new InstallationTrial(id, stagedDigest);
                existing = getPlugin(id);
                registeredPath = knownPaths.get(id);
                previousLoaded = existing != null && existing.loaded;
                managerReview = installer == null && id.equals(reviewedPluginId)
                        && existing != null && registeredPath != null
                        && source.getCanonicalFile().equals(new File(registeredPath).getCanonicalFile());
                // A legacy registered filename cannot carry an experimental approval:
                // canonicalize the exact reviewed bytes in the durable transaction, not
                // by weakening the approval/path checks or renaming outside the journal.
                boolean canonicalizeReview = managerReview && approved && !isCanonicalFile(new File(registeredPath), id);
                inPlace = managerReview && !canonicalizeReview;
                File dest = inPlace ? new File(registeredPath) : new File(directory, id + ext);
                if (managerReview && !PluginVersionRequirements.matchesReview(new File(registeredPath), stagedDigest)) {
                    deliver(callback, false, "plugin file changed; review it again", null);
                    return;
                }
                if (canonicalizeReview && hasCanonicalEntry(directory, id)) {
                    deliver(callback, false, "canonical plugin source already exists; rescan and review it", null);
                    return;
                }
                firstInstall = existing == null && !hasCanonicalFile(id);
                if (backupRestore && firstInstall != (backupPrior == null)) {
                    deliver(callback, false, PluginsBackup.blockReason(PluginsBackup.StopKind.SOURCE_CONFLICT, id), null);
                    return;
                }
                if (firstInstall && hasCanonicalEntry(directory, id)) {
                    deliver(callback, false, "canonical plugin source already exists; rescan and review it", null);
                    return;
                }
                final boolean enabled = keepEnabledState && existing != null ? existing.enabled : enable;
                // Reject an experimental update that cannot be tried before
                // authorizing any state/source mutation.
                if (!firstInstall && !managerReview && approved && (!enabled || isSafeMode() || !isEngineEnabled())) {
                    throw new java.io.IOException("experimental replacement must be enabled for a safe trial");
                }
                // Both initial installations and replacements now have a durable
                // authenticated rollback boundary before any installed source appears.
                {
                    replacingPluginId = id;
                    Set<String> affectedNames = new java.util.LinkedHashSet<>();
                    // An initial install has exactly one absent destination. A legacy
                    // review relocates exact bytes. Neither may touch shadow variants.
                    if (firstInstall || canonicalizeReview) affectedNames.add(dest.getName());
                    else for (String extension : PLUGIN_FILE_EXTS) affectedNames.add(id + extension);
                    if (existing != null) {
                        if (registeredPath == null) throw new java.io.IOException("existing plugin path unavailable; replacement refused");
                        File previousFile = new File(registeredPath);
                        if (!previousFile.getCanonicalFile().equals(new File(directory.getCanonicalFile(), previousFile.getName()))) {
                            throw new java.io.IOException("existing plugin source is outside the managed directory or is a symlink");
                        }
                        affectedNames.add(previousFile.getName());
                    }
                    if (!inPlace && previousLoaded && (!isEngineEnabled() || isSafeMode())) {
                        throw new java.io.IOException("plugin engine is not available for a safe replacement");
                    }
                    // The authenticated backup is complete before changing approval, unloading,
                    // replacing source or applying any newly reviewed settings/permissions.
                    String pipRefs = engine.snapshotPipReferences(id);
                    if (pipRefs == null) {
                        // A damaged global dependency ledger must not block a
                        // provably dependency-free transaction. Never infer an
                        // empty prior ref set: the signed journal will preserve
                        // the entire unknown dependency state unchanged.
                        JSONArray requirements = meta.optJSONArray("requirements");
                        String ledgerError = "Plugin dependency data could not be verified. Restore a valid dependency manifest before changing plugins that require packages. Existing dependency data was preserved.";
                        if (requirements == null || requirements.length() != 0) {
                            deliver(callback, false, ledgerError, null);
                            return;
                        }
                        if (!backupRestore) backupProof = inspectOfflineBackupIdentities(Collections.singletonList(id));
                        if (backupProof == null || !backupProof.complete || backupProof.conflicts.contains(id)) {
                            deliver(callback, false, ledgerError + " Rescan to verify the installed source.", null);
                            return;
                        }
                        backupPrior = backupProof.sources.get(id);
                        if (firstInstall != (backupPrior == null)) {
                            deliver(callback, false, ledgerError + " Rescan to verify the installed source.", null);
                            return;
                        }
                        if (backupPrior != null) {
                            File priorSource = new File(backupPrior.path);
                            MetadataRead prior = readPluginMetadataForScan(priorSource);
                            if (!affectedNames.contains(priorSource.getName()) || prior == null || prior.invalidSource
                                    || !id.equals(prior.plugin.id) || !java.util.Objects.equals(backupPrior.digest, prior.digest)
                                    || prior.plugin.requirements == null || !prior.plugin.requirements.isEmpty()) {
                                deliver(callback, false, ledgerError, null);
                                return;
                            }
                        }
                        // Drain all previously admitted pip operations under the
                        // Python mutation lock BEFORE publishing the no-pip bit.
                        // The lease stays owned until commit/rollback finishes.
                        pipPreserveLease = java.util.UUID.randomUUID().toString();
                        if (!engine.beginPipPreserveLease(pipPreserveLease)) {
                            deliver(callback, false, "Cannot safely preserve plugin dependency data; restart the app and retry.", null);
                            return;
                        }
                        preservePip = true;
                        installationTrial = new InstallationTrial(id, stagedDigest, false, true);
                    }
                    String priorState;
                    synchronized (replacementSettingsMonitor) {
                        priorState = PluginReplacementState.snapshot(appContext, id, directory, affectedNames, pipRefs, preservePip);
                    }
                    File replacementRoot = PluginReplacementState.root(appContext);
                    try {
                        journal = firstInstall
                                ? PluginReplacementJournal.beginInitial(replacementRoot, directory, id, dest.getName(),
                                        priorState, PluginReplacementState.DISK, stagedDigest)
                                : PluginReplacementJournal.begin(replacementRoot, directory, id, affectedNames,
                                        priorState, PluginReplacementState.DISK);
                    } catch (Exception e) {
                        if (new File(replacementRoot, "active-" + id).exists()) blockReplacementRecovery(e);
                        throw e;
                    }
                    if (backupRestore || preservePip) {
                        PluginReplacementJournal untouched = journal;
                        journal = null; // no mutation was authorized; never run live rollback
                        boolean exact = false;
                        try {
                            exact = true;
                            if (backupPrior != null) {
                                // The authenticated backup must contain the same sole
                                // installed source established by the static proof.
                                String priorName = new File(backupPrior.path).getName();
                                exact = affectedNames.contains(priorName)
                                        && java.util.Objects.equals(backupPrior.digest, untouched.expectedSourceDigest(priorName));
                                for (String name : affectedNames) {
                                    if (!name.equals(priorName) && untouched.expectedSourceDigest(name) != null) exact = false;
                                }
                            }
                            // Journal preparation can take time. Even a source outside
                            // affectedNames may now claim this ID. Recheck the entire
                            // static proof before any prefs, runtime or source mutation.
                            exact = exact && matchesBackupDirectoryFacts(directory, backupProof.names, backupProof.digests, backupProof.nonSources);
                        } catch (Throwable failure) {
                            exact = false;
                            FileLog.e("PluginsController: backup identity changed during journal preparation", failure);
                        }
                        if (!exact) {
                            try {
                                untouched.finish();
                            } catch (Throwable failure) {
                                blockReplacementRecovery(failure);
                                unloadAll();
                                deliver(callback, false, "plugin replacement recovery required; restart the app", null);
                                return;
                            }
                            deliver(callback, false, PluginsBackup.blockReason(PluginsBackup.StopKind.SOURCE_CONFLICT, id), null);
                            return;
                        }
                        journal = untouched;
                    }
                    if ((firstInstall || canonicalizeReview) && hasCanonicalEntry(directory, id)) {
                        journal.finish(); // still PREPARED, no source or state mutation
                        journal = null;
                        deliver(callback, false, "canonical plugin source already exists; rescan and review it", null);
                        return;
                    }
                    if (managerReview && !stagedDigest.equals(journal.expectedSourceDigest(new File(registeredPath).getName()))) {
                        journal.finish(); // still PREPARED, preserve raced source bytes
                        journal = null;
                        deliver(callback, false, "plugin file changed; review it again", null);
                        return;
                    }
                    // Every path, including an in-place review, an initial
                    // disabled-pref commit, and a legacy canonical reservation,
                    // must durably authenticate STARTED before any mutation.
                    try {
                        journal.startMutation();
                    } catch (Throwable failure) {
                        journal = null; // uncertain marker: no live rollback
                        blockReplacementRecovery(failure);
                        unloadAll();
                        deliver(callback, false, "plugin replacement recovery required; restart the app", null);
                        return;
                    }
                    if (firstInstall) {
                        // Persist explicit OFF before publishing the first source.
                        if (!preferences.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, false).commit()) {
                            throw new java.io.IOException("cannot persist disabled initial plugin state");
                        }
                        if (!journal.publishInitial(staged, dest)) {
                            journal.abortInitialCollision(state -> PluginReplacementState.restore(appContext, state));
                            journal = null;
                            deliver(callback, false, "canonical plugin source already exists; rescan and review it", null);
                            return;
                        }
                        staged = null;
                    }
                    if (canonicalizeReview && !journal.reserveNewDestination(dest)) {
                        // The exclusive reservation lost to an independent file.
                        // No managed source or prefs were changed. Do not roll
                        // it back; even on cold recovery MLP3 cannot delete it.
                        PluginReplacementJournal collision = journal;
                        journal = null;
                        try {
                            collision.finish();
                        } catch (Throwable failure) {
                            blockReplacementRecovery(failure);
                            unloadAll();
                            deliver(callback, false, "plugin replacement recovery required; restart the app", null);
                            return;
                        }
                        deliver(callback, false, "canonical plugin source already exists; rescan and review it", null);
                        return;
                    }
                }
                if (previousLoaded) {
                    unregisterPluginHooks(id);
                    engine.unload(existing);
                    previousUnloaded = true;
                }
                if (approved && !PluginGrantStore.setAppVersionApproval(id, approvedAppVersionDigest)) {
                    throw new java.io.IOException("failed to save plugin compatibility approval");
                }
                if (managerReview && !PluginVersionRequirements.matchesReview(new File(registeredPath), stagedDigest)) {
                    throw new java.io.IOException("plugin file changed; review it again");
                }
                if (!inPlace && !firstInstall) {
                    journal.promote(staged, dest);
                    staged = null;
                    journal.removeOldSourcesExcept(dest);
                }
                if (inPlace && !PluginVersionRequirements.matchesReview(dest, stagedDigest)) {
                    throw new java.io.IOException("plugin file changed; review it again");
                }
                if (installer != null && !installerTrusted && !installer.equals(id)) {
                    PluginPermissions.clear(id);
                    PluginTrustLevel.clear(id);
                }
                if (!firstInstall) preferences.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, enabled).apply();
                if (!approved && !PluginGrantStore.setAppVersionApproval(id, null) && firstInstall) {
                    throw new java.io.IOException("failed to clear previous plugin compatibility approval");
                }

                if (!PluginVersionRequirements.matchesReview(dest, stagedDigest)) {
                    throw new java.io.IOException("plugin file changed; review it again");
                }
                String path = dest.getAbsolutePath();
                String cacheKey = metadataCacheKey(path, stagedDigest);
                metadataJsonCache.keySet().removeIf(k -> k.startsWith(path + "|"));
                metadataJsonCache.put(cacheKey, json);
                persistMetadata(path, cacheKey, json);
                Plugin p = parsePluginMetadata(dest, json);
                attempted = p;
                p.enabled = enabled;
                if (applyReviewedPermissions != null) applyReviewedPermissions.run();
                if (!PluginPermissions.hasRecord(id)) markUnconsented(id);
                if (firstInstall) {
                    // Flush the exact source's reviewed grants, settings, approval and
                    // metadata while its durable state is still OFF. Only then authorize
                    // the requested trial load. The live journal is the cold-start gate
                    // until final commit, so death during on_load still rolls everything back.
                    PluginReplacementState.commit(appContext, id);
                    if (!preferences.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, enabled).commit()) {
                        throw new java.io.IOException("cannot persist initial plugin enabled state");
                    }
                }
                synchronized (this) {
                    knownPaths.put(id, path);
                    plugins.put(id, p);
                }
                if (enabled && !isSafeMode() && isEngineEnabled()) {
                    if (!loadPluginInternal(p) && p.loadError == null) {
                        p.loadError = "plugin could not be enabled";
                    }
                }
                if (p.loadError != null) throw new java.io.IOException(p.loadError);
                if (!firstInstall && !managerReview && enabled && !p.loaded) {
                    throw new java.io.IOException("plugin replacement could not be tried in the current engine mode");
                }
                if (journal != null) {
                    PluginReplacementState.commit(appContext, id);
                    journal.finish();
                    journal = null;
                }
                PluginReplacementState.cleanupElyxArtifacts(appContext, id, elyxArtifactSourcePaths(id, registeredPath));
                deliver(callback, true, null, p);
            } catch (Throwable e) {
                FileLog.e("PluginsController: install failed", e);
                String error = e.getMessage() != null ? e.getMessage() : "plugin installation failed";
                if (journal != null && !journal.hasStartedMutation()) {
                    // An error before STARTED never authorizes a live restore,
                    // registry rewrite, or source cleanup. Cold recovery can
                    // also discard its authenticated PREPARED manifest.
                    try {
                        journal.finish();
                        deliver(callback, false, error, null);
                    } catch (Throwable failure) {
                        blockReplacementRecovery(failure);
                        unloadAll();
                        deliver(callback, false, "plugin replacement recovery required; restart the app", null);
                    }
                } else if (journal != null) {
                    try {
                        if (attempted != null) {
                            unregisterPluginHooks(journal.id);
                            engine.unload(attempted);
                        }
                        final boolean failedManagerReview = managerReview;
                        final String previousDigest = registeredPath == null ? null
                                : journal.expectedSourceDigest(new File(registeredPath).getName());
                        journal.rollback(state -> {
                            PluginReplacementState.restore(appContext, state);
                            if (failedManagerReview && !preferences.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + state.id, false).commit()) {
                                throw new java.io.IOException("cannot persist disabled reviewed plugin");
                            }
                        });
                        // Drop derived metadata/settings mirrors before recovering the old object.
                        if (attempted != null && attempted.path != null) {
                            final String prefix = attempted.path + "|";
                            metadataJsonCache.keySet().removeIf(k -> k.startsWith(prefix));
                        }
                        if (registeredPath != null) {
                            final String prefix = registeredPath + "|";
                            metadataJsonCache.keySet().removeIf(k -> k.startsWith(prefix));
                        }
                        engine.invalidateSettingsMirror(journal.id);
                        synchronized (this) {
                            if (existing == null) {
                                knownPaths.remove(journal.id);
                                plugins.remove(journal.id);
                            } else {
                                knownPaths.put(journal.id, registeredPath);
                                existing.path = registeredPath;
                                existing.enabled = preferences.getBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + journal.id, existing.enabled);
                                plugins.put(journal.id, existing);
                            }
                        }
                        // Switch the token's identity and digest only after authenticated
                        // restoration. Never rehash a mutable path to authorize rollback load.
                        installationTrial = previousDigest == null ? null : new InstallationTrial(journal.id, previousDigest, true, preservePip);
                        // Failed manager review preserves the old plugin and leaves it off.
                        if (managerReview && existing != null) {
                            existing.enabled = false;
                            existing.loaded = false;
                            Plugin restoredMetadata = readPluginMetadata(new File(registeredPath));
                            existing.loadError = restoredMetadata.loadError != null ? restoredMetadata.loadError : error;
                            existing.loadDebug = attempted == null ? null : attempted.loadDebug;
                        } else if (existing != null && existing.enabled && previousLoaded && previousUnloaded && isEngineEnabled() && !isSafeMode()) {
                            if (previousDigest != null) loadPluginInternal(existing);
                            else existing.loadError = "previous plugin source could not be verified; reload manually";
                        }
                        // rollback() returned after authenticated journal finalization;
                        // the restored pointer (including any successful old reload)
                        // now identifies the one generation that must survive.
                        PluginReplacementState.cleanupElyxArtifacts(appContext, journal.id,
                                elyxArtifactSourcePaths(journal.id, registeredPath));
                        deliver(callback, false, error, attempted);
                    } catch (Throwable rollbackFailure) {
                        blockReplacementRecovery(rollbackFailure);
                        // Leave the journal for recovery before the next interpreter startup.
                        unloadAll();
                        deliver(callback, false, "plugin replacement recovery required; restart the app", null);
                    }
                } else {
                    // No authenticated transaction was published, or the committed
                    // journal has already finalized. Do not uninstall unrelated state.
                    deliver(callback, false, error, attempted);
                }
            } finally {
                if (lockHeld) {
                    installationTrial = null;
                    // Clearing the Java fence first is safe: the Python lease
                    // still blocks all mutations until this exact token ends.
                    // Attempt release even if acquisition's response was lost.
                    if (pipPreserveLease != null && !engine.endPipPreserveLease(pipPreserveLease)) {
                        blockReplacementRecovery(new java.io.IOException("cannot release plugin dependency preservation lease"));
                        unloadAll();
                    }
                    replacingPluginId = null;
                    unlockLifecycleMutation();
                }
                if (staged != null && !staged.delete()) FileLog.w("PluginsController: could not delete staged copy");
                notifyPluginsChanged();
            }
        });
    }

    boolean ownsLifecycleMutation() {
        return lifecycleMutation.isHeldByCurrentThread();
    }

    private static final class ActiveUninstallCleanup {
        final String id, token;
        ActiveUninstallCleanup(String id) { this.id = id; this.token = java.util.UUID.randomUUID().toString(); }
    }
    private volatile ActiveUninstallCleanup activeUninstallCleanup;

    /** Engine cleanup is the final stage of a controller-owned actual removal,
     * not a public independent Python unload/refcount operation. */
    String currentUninstallCleanupToken(String id) {
        ActiveUninstallCleanup cleanup = activeUninstallCleanup;
        return lifecycleMutation.isHeldByCurrentThread() && cleanup != null
                && isUninstallCleanupAuthorized(id, cleanup.token) ? cleanup.token : null;
    }

    boolean isUninstallCleanupAuthorized(String id, String token) {
        ActiveUninstallCleanup cleanup = activeUninstallCleanup;
        return cleanup != null && id != null && token != null && id.equals(cleanup.id) && token.equals(cleanup.token)
                && !isReplacementRecoveryUnavailable() && replacingPluginId == null && !isPipMutationBlocked();
    }

    private void cleanupUninstalledPlugin(String id) {
        ActiveUninstallCleanup previous = activeUninstallCleanup;
        activeUninstallCleanup = new ActiveUninstallCleanup(id);
        try {
            PythonPluginsEngine.getInstance().uninstallPlugin(id);
        } finally {
            activeUninstallCleanup = previous;
        }
    }

    public boolean uninstallPlugin(String id) {
        if (isReplacementRecoveryUnavailable() || replacingPluginId != null || !lifecycleMutation.tryLock()) return false;
        try {
            return uninstallPluginLocked(id);
        } finally {
            unlockLifecycleMutation();
        }
    }

    /** Host-owned authority for one confirmation, not the SDK-mutable Plugin.path. */
    public static final class InstalledUninstallReview {
        private final String id, path, digest, displayName;
        private final Plugin row;
        private final AtomicBoolean submitted = new AtomicBoolean();

        private InstalledUninstallReview(String id, String path, String digest, String displayName, Plugin row) {
            this.id = id;
            this.path = path;
            this.digest = digest;
            this.displayName = displayName;
            this.row = row;
        }

        public String getDisplayName() { return displayName; }
    }

    public boolean isInstalledUninstallPending(String id) {
        return id != null && pendingInstalledUninstalls.contains(id);
    }

    /** Read the exact current source before offering an ordinary delete
     * confirmation. Static metadata and hashing belong on plugins-io. */
    public boolean prepareInstalledUninstallReview(String id, Plugin displayed, Utilities.Callback<InstalledUninstallReview> callback) {
        if (!isMetadataIdentity(id) || displayed == null || callback == null
                || PluginSinkGate.refuseFromPlugin("prepareInstalledUninstallReview", false)
                || isReplacementRecoveryUnavailable() || replacingPluginId != null
                || getPlugin(id) != displayed || malformedSources.containsKey(id)
                || !pendingInstalledUninstalls.add(id)) return false;
        try {
            fileExecutor.execute(() -> {
                InstalledUninstallReview result = null;
                try {
                    result = inspectInstalledUninstallReview(id, displayed);
                } catch (Exception e) {
                    FileLog.e("PluginsController: cannot review installed source", e);
                } finally {
                    final InstalledUninstallReview review = result;
                    pendingInstalledUninstalls.remove(id);
                    AndroidUtilities.runOnUIThread(() -> callback.run(review));
                }
            });
            return true;
        } catch (RuntimeException e) {
            pendingInstalledUninstalls.remove(id);
            FileLog.e("PluginsController: cannot queue installed source review", e);
            return false;
        }
    }

    private InstalledUninstallReview inspectInstalledUninstallReview(String id, Plugin displayed) throws java.io.IOException {
        if (isReplacementRecoveryUnavailable() || replacingPluginId != null || !lifecycleMutation.tryLock()) return null;
        try {
            if (getPlugin(id) != displayed || !id.equals(displayed.id) || malformedSources.containsKey(id)) return null;
            String path = knownPaths.get(id);
            if (path == null) return null;
            File source = new File(path);
            if (!isRegularDirectManagedSource(source)) return null;
            MetadataRead read = readPluginMetadataForScan(source);
            if (read == null || read.invalidSource || !id.equals(read.plugin.id) || !matchesScannedSource(source, read.digest)) return null;
            if (getPlugin(id) != displayed || !path.equals(knownPaths.get(id))) return null;
            return new InstalledUninstallReview(id, path, read.digest, read.plugin.getDisplayName(), displayed);
        } finally {
            unlockLifecycleMutation();
        }
    }

    /** Ordinary manager deletion is asynchronous too. The confirmation can
     * never authorize a new registration or changed bytes under the same ID. */
    public boolean uninstallInstalledSourceAsync(InstalledUninstallReview review, Utilities.Callback<Boolean> callback) {
        if (review == null || PluginSinkGate.refuseFromPlugin("uninstallInstalledSource", false)
                || isReplacementRecoveryUnavailable() || replacingPluginId != null
                || getPlugin(review.id) != review.row || !review.path.equals(knownPaths.get(review.id))
                || malformedSources.containsKey(review.id) || !pendingInstalledUninstalls.add(review.id)) return false;
        if (!review.submitted.compareAndSet(false, true)) {
            pendingInstalledUninstalls.remove(review.id);
            return false;
        }
        try {
            fileExecutor.execute(() -> {
                boolean removed = false;
                try {
                    removed = uninstallReviewedInstalledSource(review);
                } catch (Exception e) {
                    FileLog.e("PluginsController: installed uninstall failed", e);
                } finally {
                    final boolean result = removed;
                    pendingInstalledUninstalls.remove(review.id);
                    notifyPluginsChanged();
                    if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(result));
                }
            });
            return true;
        } catch (RuntimeException e) {
            pendingInstalledUninstalls.remove(review.id);
            FileLog.e("PluginsController: cannot queue installed uninstall", e);
            return false;
        }
    }

    private boolean uninstallReviewedInstalledSource(InstalledUninstallReview review) throws java.io.IOException {
        if (isReplacementRecoveryUnavailable() || replacingPluginId != null || !lifecycleMutation.tryLock()) return false;
        try {
            if (getPlugin(review.id) != review.row || !review.id.equals(review.row.id)
                    || !review.path.equals(knownPaths.get(review.id)) || malformedSources.containsKey(review.id)
                    || !matchesScannedSource(new File(review.path), review.digest)) return false;
            return uninstallRegisteredSource(review.id, review.id, review.path, review.row, review.digest);
        } finally {
            unlockLifecycleMutation();
        }
    }

    public boolean isMalformedUninstallPending(String rowId) {
        return rowId != null && pendingMalformedUninstalls.contains(rowId);
    }

    /** Enqueue a host-confirmed exact file/state review. Hashing and all source
     * mutations happen on plugins-io, never on the manager's UI thread. */
    public boolean uninstallMalformedSourceAsync(String rowId, String reviewedCleanupId, String reviewedDigest,
                                                 Utilities.Callback<Boolean> callback) {
        // Check the calling origin BEFORE crossing into the host worker.
        if (rowId == null || reviewedDigest == null || PluginSinkGate.refuseFromPlugin("uninstallMalformedSource", false)
                || isReplacementRecoveryUnavailable() || replacingPluginId != null) return false;
        MalformedSource expected = malformedSources.get(rowId);
        if (expected == null || !java.util.Objects.equals(reviewedCleanupId, expected.cleanupId)
                || !reviewedDigest.equals(expected.digest) || !expected.path.equals(knownPaths.get(rowId))
                || !pendingMalformedUninstalls.add(rowId)) return false;
        try {
            fileExecutor.execute(() -> {
                boolean removed = false;
                try {
                    removed = uninstallMalformedSource(rowId, reviewedCleanupId, reviewedDigest);
                } catch (Exception e) {
                    FileLog.e("PluginsController: malformed uninstall failed", e);
                } finally {
                    final boolean result = removed;
                    pendingMalformedUninstalls.remove(rowId);
                    // A fresh scan may have changed the registry even on failure.
                    notifyPluginsChanged();
                    if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(result));
                }
            });
            return true;
        } catch (RuntimeException e) {
            pendingMalformedUninstalls.remove(rowId);
            FileLog.e("PluginsController: cannot queue malformed uninstall", e);
            return false;
        }
    }

    /** Worker-only fresh locked revalidation; stale or changed confirmation
     * never acquires authority to erase real plugin state. */
    private boolean uninstallMalformedSource(String rowId, String reviewedCleanupId, String reviewedDigest) {
        if (rowId == null || reviewedDigest == null || PluginSinkGate.refuseFromPlugin("uninstallMalformedSource", false)
                || isReplacementRecoveryUnavailable() || replacingPluginId != null || !lifecycleMutation.tryLock()) return false;
        try {
            MalformedSource expected = malformedSources.get(rowId);
            if (expected == null || !java.util.Objects.equals(reviewedCleanupId, expected.cleanupId)
                    || !reviewedDigest.equals(expected.digest)
                    || !expected.path.equals(knownPaths.get(rowId))) return false;
            // A successful full fresh ownership scan, not stale rows or an
            // unavailable parser, is required even for source-only deletion.
            if (!rescanPluginsLocked()) return false;
            Plugin row = getPlugin(rowId);
            MalformedSource actual = malformedSources.get(rowId);
            if (row == null || actual == null || !expected.path.equals(actual.path)
                    || !reviewedDigest.equals(actual.digest)
                    || !java.util.Objects.equals(expected.cleanupId, actual.cleanupId)
                    || !actual.path.equals(knownPaths.get(rowId))) return false;
            return uninstallRegisteredSource(rowId, actual.cleanupId, actual.path, row, reviewedDigest);
        } finally {
            unlockLifecycleMutation();
        }
    }

    private boolean uninstallPluginLocked(String id) {
        if (!isMetadataIdentity(id) || PluginSinkGate.refuseFromPlugin("uninstallPlugin", true)) return false;
        Plugin row = getPlugin(id);
        if (row == null || malformedSources.containsKey(id)) return false;
        String registeredPath = knownPaths.get(id);
        if (registeredPath == null) return false;
        return uninstallRegisteredSource(id, id, registeredPath, row, null);
    }

    private boolean hasOtherInstalledSource(String id, File source) throws java.io.IOException {
        String[] entries = getPluginsDir().list();
        if (entries == null) throw new java.io.IOException("cannot verify alternate plugin sources");
        Set<String> names = new HashSet<>(java.util.Arrays.asList(entries));
        for (String extension : PLUGIN_FILE_EXTS) {
            String name = id + extension;
            if (!name.equals(source.getName()) && names.contains(name)) return true;
        }
        Set<String> paths = scannedIdentityPaths.get(id);
        if (paths != null) for (String path : paths) {
            if (!source.getAbsolutePath().equals(path) && new File(path).isFile()) return true;
        }
        return false;
    }

    private boolean deleteRegisteredSource(File file) {
        if (file.delete()) return true;
        // File.exists() is false both for an absent file and inaccessible storage.
        // Treat a failed delete as complete only when the parent confirms absence.
        String[] remaining = file.getParentFile().list();
        if (remaining == null || java.util.Arrays.asList(remaining).contains(file.getName())) {
            FileLog.w("PluginsController: unable to delete plugin source " + file.getName());
            return false;
        }
        return true;
    }

    private void forgetRemovedSource(String rowId, String registeredPath) {
        metadataJsonCache.keySet().removeIf(k -> k.startsWith(registeredPath + "|"));
        SharedPreferences metadata = metadataPrefs();
        if (metadata != null) metadata.edit().remove(registeredPath).apply();
        synchronized (this) {
            plugins.remove(rowId);
            knownPaths.remove(rowId);
        }
        if (malformedSources.containsKey(rowId)) {
            Map<String, MalformedSource> remaining = new HashMap<>(malformedSources);
            remaining.remove(rowId);
            malformedSources = Collections.unmodifiableMap(remaining);
        }
        if (verifiedSourceOwners.containsKey(registeredPath)) {
            Map<String, String> remaining = new HashMap<>(verifiedSourceOwners);
            remaining.remove(registeredPath);
            verifiedSourceOwners = Collections.unmodifiableMap(remaining);
        }
    }

    private boolean clearInstalledSettings(String id) {
        // Unlinking the XML leaves Android's cached named preference instance
        // populated. Clear that very instance and require a durable commit.
        synchronized (replacementSettingsMonitor) {
            SharedPreferences settings = appContext.getSharedPreferences(
                    PluginsConstants.SETTINGS_PREFS_PREFIX + id, Context.MODE_PRIVATE);
            if (!settings.edit().clear().commit() || !settings.getAll().isEmpty()) return false;
        }
        PythonPluginsEngine.getInstance().invalidateSettingsMirror(id);
        return true;
    }

    private boolean uninstallRegisteredSource(String rowId, String id, String registeredPath, Plugin row, String verifiedDigest) {
        final File file = new File(registeredPath);
        final boolean malformed = malformedSources.containsKey(rowId);
        try {
            if (!isDirectManagedSource(file) || (verifiedDigest != null && !matchesScannedSource(file, verifiedDigest))) return false;
            if (malformed && id != null && hasOtherInstalledSource(id, file)) return false;
            if (id == null) {
                // Unknown/ambiguous malformed files have no authority over real
                // plugin state. Delete only this exact registered source.
                if (!malformed || !deleteRegisteredSource(file)) return false;
                forgetRemovedSource(rowId, registeredPath);
                AndroidUtilities.runOnUIThread(() -> rescanPlugins(this::notifyPluginsChanged));
                return true;
            }
            // Persist user intent BEFORE unloading, deleting consent or touching
            // files. Keep the disabled tombstone after successful removal too.
            if (!preferences.edit().putBoolean(PluginsConstants.KEY_PLUGIN_ENABLED_PREFIX + id, false).commit()) return false;
            row.enabled = false;
            unregisterPluginHooks(id);
            if (row.loaded) PythonPluginsEngine.getInstance().unload(row);
            row.loaded = false;
            // A reviewed ordinary source may have changed outside the host
            // lifecycle lock during on_unload. Retain its disabled tombstone,
            // but don't clear consent/settings for the changed file.
            if (!malformed && verifiedDigest != null && !matchesScannedSource(file, verifiedDigest)) return false;
            cleanupUninstalledPlugin(id);
            if (!malformed && verifiedDigest != null && !matchesScannedSource(file, verifiedDigest)) return false;
            if (!PluginGrantStore.clearForUninstall(id)) return false;
            PluginPermissions.forgetClearedConsent(id);
            // For a final source only, clear the actual preference object before
            // deletion. A failed durable clear keeps the disabled source for retry.
            // If deletion then fails, settings were cleared by explicit uninstall
            // intent; never report success. Partial same-ID removal retains settings.
            if (!hasOtherInstalledSource(id, file) && !clearInstalledSettings(id)) return false;
            if (verifiedDigest != null && !matchesScannedSource(file, verifiedDigest)) return false;
            if (!deleteRegisteredSource(file)) return false;
            if (hasOtherInstalledSource(id, file)) {
                metadataJsonCache.keySet().removeIf(k -> k.startsWith(registeredPath + "|"));
                SharedPreferences metadata = metadataPrefs();
                if (metadata != null) metadata.edit().remove(registeredPath).apply();
                // Keep the disabled row until the host rescans the alternate source.
                AndroidUtilities.runOnUIThread(() -> rescanPlugins(this::notifyPluginsChanged));
                return false;
            }
            forgetRemovedSource(rowId, registeredPath);
            PluginCapabilityScan.clear(id);
            setPluginPinned(id, false);
            setPluginNew(id, false);
            PythonPluginsEngine.getInstance().forgetAudit(id);
            return true;
        } catch (java.io.IOException e) {
            FileLog.e("PluginsController: cannot verify uninstall source", e);
            return false;
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
    }

    private static void deliver(InstallCallback callback, boolean ok, String error, Plugin plugin) {
        if (callback == null) {
            return;
        }
        org.telegram.messenger.AndroidUtilities.runOnUIThread(() ->
                callback.onResult(ok, error, plugin));
    }

    // ---------- настройки плагинов (хранилище, зовётся из PythonBridge) ----------

    public boolean isPluginSettingsMutationAvailable(String pluginId) {
        return !isReplacementRecoveryUnavailable()
                && (!java.util.Objects.equals(replacingPluginId, pluginId) || lifecycleMutation.isHeldByCurrentThread());
    }

    private void requireSettingsMutation(String pluginId) {
        if (!isPluginSettingsMutationAvailable(pluginId)) throw new IllegalStateException("plugin operation in progress; setting was not changed");
    }


    private SharedPreferences pluginPrefs(String pluginId) {
        String caller = PluginSinkGate.callingPlugin();
        if (caller != null && !caller.equals(pluginId)
                && !PluginPermissions.has(caller, PluginPermissions.HOOKS)) {
            FileLog.w("PluginsController: plugin " + caller + " asked for the settings of " + pluginId);
            SharedPreferences foreign = appContext.getSharedPreferences(FOREIGN_SETTINGS_PREFS, Context.MODE_PRIVATE);
            foreign.edit().clear().commit();
            return foreign;
        }
        return appContext.getSharedPreferences(
                PluginsConstants.SETTINGS_PREFS_PREFIX + pluginId, Context.MODE_PRIVATE);
    }

    private static final String FOREIGN_SETTINGS_PREFS = "exteraless_plugin_foreign_settings";

    public String getPluginSettingJson(String pluginId, String key) {
        if (appContext == null) {
            return null;
        }
        return pluginPrefs(pluginId).getString(key, null);
    }

    public void setPluginSettingJson(String pluginId, String key, String jsonValue, boolean reloadSettings) {
        if (appContext == null) {
            return;
        }
        synchronized (replacementSettingsMonitor) {
            requireSettingsMutation(pluginId);
            pluginPrefs(pluginId).edit().putString(key, jsonValue).apply();
        }
        PythonPluginsEngine.getInstance().invalidateSettingsMirror(pluginId);
        if (reloadSettings) {
            reloadSettingsScreen(pluginId);
        }
    }

    /**
     * Result-aware storage used by a setting editor's synchronous SDK write.
     * Standalone SDK writes keep their original void/apply API. A checked
     * write never claims persistence on a failed commit or retired owner.
     */
    boolean setPluginSettingJsonChecked(String pluginId, String key, String jsonValue,
                                        boolean reloadSettings, long epoch) {
        return key != null && commitPluginSettingsChecked(pluginId, reloadSettings, epoch,
                editor -> editor.putString(key, jsonValue));
    }

    boolean writePluginSettingsJsonChecked(String pluginId, String json, boolean replace,
                                           boolean reloadSettings, long epoch) {
        final JSONObject values;
        try {
            values = new JSONObject(json);
        } catch (JSONException e) {
            return false;
        }
        return commitPluginSettingsChecked(pluginId, reloadSettings, epoch, editor -> {
            if (replace) editor.clear();
            Iterator<String> keys = values.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                editor.putString(key, values.optString(key));
            }
        });
    }

    private boolean commitPluginSettingsChecked(String pluginId, boolean reloadSettings, long epoch,
                                                java.util.function.Consumer<SharedPreferences.Editor> write) {
        Plugin expected = getPlugin(pluginId);
        if (appContext == null || expected == null || !expected.loaded
                || PluginSinkGate.refuseForeign(pluginId, "commitPluginSettingsChecked")
                || !isPluginRuntimeDispatchAllowed(pluginId, epoch)) return false;
        boolean committed;
        synchronized (replacementSettingsMonitor) {
            requireSettingsMutation(pluginId);
            if (getPlugin(pluginId) != expected || !expected.loaded
                    || !isPluginRuntimeDispatchAllowed(pluginId, epoch)) return false;
            SharedPreferences.Editor editor = pluginPrefs(pluginId).edit();
            write.accept(editor);
            if (!isPluginRuntimeDispatchAllowed(pluginId, epoch)) return false;
            committed = editor.commit();
        }
        // Even a failed commit may have updated SharedPreferences' in-memory
        // map. Never leave an optimistic SDK mirror behind.
        PythonPluginsEngine.getInstance().invalidateSettingsMirror(pluginId);
        if (committed && reloadSettings) reloadSettingsScreen(pluginId);
        return committed && getPlugin(pluginId) == expected
                && expected.loaded && isPluginRuntimeDispatchAllowed(pluginId, epoch);
    }

    /** Есть ли у плагина сохранённые настройки (кнопка сброса показывается только тогда). */
    private static void notifyPluginSettings(String pluginId, boolean hasSettings) {
        if (pluginId == null || pluginId.isEmpty()) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> NotificationCenter.getGlobalInstance().postNotificationName(
                hasSettings ? NotificationCenter.pluginSettingsRegistered
                        : NotificationCenter.pluginSettingsUnregistered, pluginId));
    }

    public boolean hasPluginSettingsPreferences(String pluginId) {
        return appContext != null && pluginId != null && !pluginPrefs(pluginId).getAll().isEmpty();
    }

    /** Сброс настроек плагина: значения стираются, открытый экран пересобирается. */
    public void clearPluginSettingsPreferences(String pluginId) {
        clearPluginSettingsPreferences(pluginId, true);
    }

    public String exportPluginSettings(String pluginId) {
        if (appContext == null) {
            return "{}";
        }
        JSONObject obj = new JSONObject();
        for (Map.Entry<String, ?> e : pluginPrefs(pluginId).getAll().entrySet()) {
            try {
                obj.put(e.getKey(), e.getValue());
            } catch (Exception ignored) {
            }
        }
        return obj.toString();
    }

    /** Переписывает настройки плагина целиком: ключи, которых нет в json, исчезают. */
    public void replacePluginSettings(String pluginId, String json) {
        if (appContext == null) {
            return;
        }
        try {
            JSONObject obj = new JSONObject(json);
            synchronized (replacementSettingsMonitor) {
                requireSettingsMutation(pluginId);
                SharedPreferences.Editor editor = pluginPrefs(pluginId).edit();
            editor.clear();
            java.util.Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                editor.putString(key, obj.optString(key));
            }
                editor.apply();
            }
            PythonPluginsEngine.getInstance().invalidateSettingsMirror(pluginId);
        } catch (IllegalStateException busy) {
            throw busy;
        } catch (Exception e) {
            FileLog.e("PluginsController: replaceSettings failed for " + pluginId, e);
        }
    }

    public void addXposedHook(String pluginId, de.robv.android.xposed.XC_MethodHook.Unhook unhook) {
        if (PluginSinkGate.refuseForeign(pluginId, "addXposedHook")) {
            return;
        }
        app.exteraless.plugins.xposed.XposedHooks.addPluginUnhook(pluginId, unhook);
    }

    @Override
    public void addXposedHooks(String pluginId,
                               java.util.ArrayList<de.robv.android.xposed.XC_MethodHook.Unhook> unhooks) {
        if (PluginSinkGate.refuseForeign(pluginId, "addXposedHooks")) {
            return;
        }
        if (unhooks == null) {
            return;
        }
        for (de.robv.android.xposed.XC_MethodHook.Unhook unhook : unhooks) {
            addXposedHook(pluginId, unhook);
        }
    }

    public void removeXposedHook(String pluginId, de.robv.android.xposed.XC_MethodHook.Unhook unhook) {
        if (PluginSinkGate.refuseForeign(pluginId, "removeXposedHook")) {
            return;
        }
        app.exteraless.plugins.xposed.XposedHooks.removePluginUnhook(pluginId, unhook);
    }

    /** Имя из SDK exteraGram; у нас перерисовка экрана и есть перезагрузка настроек. */
    public void loadPluginSettings(String pluginId) {
        reloadSettingsScreen(pluginId);
    }

    /**
     * Движки по имени языка. У нас он один, но плагины каталога берут его
     * через карту: PluginUtils.get_python_engine() в zwylib.
     */
    public static Map<String, PythonPluginsEngine> getEngines() {
        Map<String, PythonPluginsEngine> engines = new ConcurrentHashMap<>();
        engines.put(PluginsConstants.PYTHON, PythonPluginsEngine.getInstance());
        return engines;
    }

    public static void openPluginSettings(String pluginId) {
        openPluginSettings(pluginId, null);
    }

    public static String settingsLink(String pluginId, String linkAlias) {
        String link = "https://t.me/exteraSettings?p=" + android.net.Uri.encode(pluginId);
        return TextUtils.isEmpty(linkAlias) ? link : link + "&s=" + android.net.Uri.encode(linkAlias);
    }

    public static boolean isSettingsLink(String path, android.net.Uri data) {
        return path != null && data != null
                && ("exterasettings".equalsIgnoreCase(path) || "exteraless".equalsIgnoreCase(path))
                && !TextUtils.isEmpty(data.getQueryParameter("p"));
    }

    public static void openSettingsLink(android.net.Uri data) {
        String pluginId = data.getQueryParameter("p");
        String linkAlias = data.getQueryParameter("s");
        AndroidUtilities.runOnUIThread(() -> {
            BaseFragment fragment = LaunchActivity.getSafeLastFragment();
            if (fragment == null) {
                return;
            }
            PluginsController controller = getInstance();
            if (!controller.isEngineEnabled()) {
                org.telegram.ui.Components.BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error,
                        AndroidUtilities.replaceTags(LocaleController.formatString(R.string.OEPluginLinkEngineDisabled, pluginId)),
                        LocaleController.getString(R.string.Enable), () -> fragment.presentFragment(new app.exteraless.plugins.ui.PluginsActivity())).show();
                return;
            }
            Plugin plugin = controller.getPlugin(pluginId);
            if (plugin == null) {
                org.telegram.ui.Components.BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error,
                        AndroidUtilities.replaceTags(LocaleController.formatString(R.string.OEPluginLinkNotFound, pluginId))).show();
                return;
            }
            if (!controller.hasPluginSettings(pluginId)) {
                org.telegram.ui.Components.BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error,
                        AndroidUtilities.replaceTags(LocaleController.formatString(R.string.OEPluginLinkNoSettings, plugin.getDisplayName()))).show();
                return;
            }
            PythonPluginsEngine.getInstance().openPluginSettings(plugin, fragment, TextUtils.isEmpty(linkAlias) ? null : linkAlias);
        });
    }

    public static void openPluginSettings(String pluginId, String targetSetting) {
        if (pluginId == null || pluginId.isEmpty()) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            Plugin plugin = getInstance().getPlugin(pluginId);
            if (plugin == null) {
                return;
            }
            BaseFragment fragment = LaunchActivity.getSafeLastFragment();
            if (fragment == null) {
                return;
            }
            PythonPluginsEngine.getInstance().openPluginSettings(plugin, fragment, targetSetting);
        });
    }

    public void importPluginSettings(String pluginId, String json, boolean reloadSettings) {
        if (appContext == null) {
            return;
        }
        try {
            JSONObject obj = new JSONObject(json);
            synchronized (replacementSettingsMonitor) {
                requireSettingsMutation(pluginId);
                SharedPreferences.Editor editor = pluginPrefs(pluginId).edit();
            java.util.Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                editor.putString(key, obj.optString(key));
            }
                editor.apply();
            }
            PythonPluginsEngine.getInstance().invalidateSettingsMirror(pluginId);
            if (reloadSettings) {
                reloadSettingsScreen(pluginId);
            }
        } catch (IllegalStateException busy) {
            throw busy;
        } catch (Exception e) {
            FileLog.e("PluginsController: importSettings failed for " + pluginId, e);
        }
    }

    // ---------- экран настроек плагина (UI <- JSON) ----------

    /** @return JSON-список элементов ui.settings с текущими значениями или null. */
    public String getPluginSettingsJson(String pluginId) {
        return PythonPluginsEngine.getInstance().getSettingsJson(pluginId);
    }

    // ---------- имена API exteraGram ----------

    public void init() {
        if (PluginSinkGate.refuseFromPlugin("init", true)) {
            return;
        }
        init(isSafeMode(), null);
    }

    public void init(Runnable onDone) {
        if (PluginSinkGate.refuseFromPlugin("init", true)) {
            return;
        }
        init(isSafeMode(), onDone);
    }

    public void init(boolean startWithSafeMode) {
        if (PluginSinkGate.refuseFromPlugin("init", true)) {
            return;
        }
        init(startWithSafeMode, null);
    }

    public void init(boolean startWithSafeMode, Runnable onDone) {
        if (PluginSinkGate.refuseFromPlugin("init", true)) {
            return;
        }
        setSafeMode(startWithSafeMode);
        if (appContext == null && ApplicationLoader.applicationContext != null) {
            init(ApplicationLoader.applicationContext);
        }
        if (onDone != null) {
            AndroidUtilities.runOnUIThread(onDone);
        }
    }

    public boolean getInitialized() {
        return initialized;
    }

    public void restart() {
        if (PluginSinkGate.refuseFromPlugin("restart", true)) {
            return;
        }
        restart(isSafeMode());
    }

    public void restart(boolean startWithSafeMode) {
        if (PluginSinkGate.refuseFromPlugin("restart", true)) {
            return;
        }
        synchronized (runtimeModeMonitor) {
            // Fence the retiring runtime before leaving Safe Mode.
            markUnloadPending();
            setSafeMode(startWithSafeMode);
        }
        enqueuePendingUnload();
        if (!isEngineEnabled() || startWithSafeMode) {
            return;
        }
        PythonPluginsEngine.getInstance().ensureStarted(appContext, ok -> {
            if (ok) {
                rescanAndLoadEnabled();
            }
        });
    }

    public void shutdown() {
        if (PluginSinkGate.refuseFromPlugin("shutdown", true)) {
            return;
        }
        shutdown(null);
    }

    public void shutdown(Runnable onDone) {
        if (PluginSinkGate.refuseFromPlugin("shutdown", true)) {
            return;
        }
        unloadAll();
        if (onDone != null) {
            AndroidUtilities.runOnUIThread(onDone);
        }
    }

    public static void runOnPluginsQueue(Runnable runnable) {
        if (runnable != null) {
            getInstance().fileExecutor.execute(runnable);
        }
    }

    public String getPluginPath(String id) {
        Plugin plugin = getPlugin(id);
        return plugin == null ? null : plugin.path;
    }

    public PythonPluginsEngine getPluginEngine(String pluginId) {
        return PythonPluginsEngine.getInstance();
    }

    public static PythonPluginsEngine engineForFile(File file) {
        if (file == null) {
            return null;
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(PluginsConstants.PLUGIN_EXT) || name.endsWith(PluginsConstants.PLUGIN_EXT_PY)
                || name.endsWith(PluginsConstants.PLUGIN_EXT_ELYX) || name.endsWith(PluginsConstants.PLUGIN_EXT_EAF)) {
            return PythonPluginsEngine.getInstance();
        }
        return null;
    }

    public boolean isPluginEngineAvailable() {
        return PythonPluginsEngine.getInstance().isStarted();
    }

    public boolean isPluginEngineSupported() {
        return true;
    }

    public void notifyPluginsChanged() {
        AndroidUtilities.runOnUIThread(() -> NotificationCenter.getGlobalInstance()
                .postNotificationName(NotificationCenter.pluginsUpdated));
    }

    public void deletePlugin(String pluginId, Utilities.Callback<String> callback) {
        boolean removed = uninstallPlugin(pluginId);
        if (callback != null) {
            AndroidUtilities.runOnUIThread(() -> callback.run(removed ? null : pluginId));
        }
    }

    public void loadPluginSettings() {
        for (Plugin plugin : getPluginsSnapshot()) {
            loadPluginSettings(plugin.id);
        }
    }

    public void invalidatePluginSettings(String pluginId) {
        reloadSettingsScreen(pluginId);
    }

    public boolean hasPluginSettings(String pluginId) {
        String json = getPluginSettingsJson(pluginId);
        return json != null && !json.isEmpty() && !"[]".equals(json.trim());
    }

    public Map<String, ?> getPluginSettingsPreferences(String pluginId) {
        if (appContext == null || pluginId == null) {
            return Collections.emptyMap();
        }
        return pluginPrefs(pluginId).getAll();
    }

    public void clearPluginSettingsPreferences(String pluginId, boolean reloadSettings) {
        if (appContext == null || pluginId == null) {
            return;
        }
        synchronized (replacementSettingsMonitor) {
            requireSettingsMutation(pluginId);
            pluginPrefs(pluginId).edit().clear().apply();
        }
        PythonPluginsEngine.getInstance().invalidateSettingsMirror(pluginId);
        if (reloadSettings) {
            reloadSettingsScreen(pluginId);
        }
    }

    public List<Object> getPluginSettingsList(String pluginId) {
        List<Object> items = new ArrayList<>();
        String json = getPluginSettingsJson(pluginId);
        if (json == null || json.isEmpty()) {
            return items;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                items.add(fromJson(array.opt(i)));
            }
        } catch (Exception e) {
            FileLog.e("PluginsController: settings list failed for " + pluginId, e);
        }
        return items;
    }

    public Map<String, List<Object>> getSettings() {
        Map<String, List<Object>> all = new ConcurrentHashMap<>();
        for (Plugin plugin : getPluginsSnapshot()) {
            all.put(plugin.id, getPluginSettingsList(plugin.id));
        }
        return all;
    }

    public boolean getPluginSettingBoolean(String pluginId, String key, boolean defaultValue) {
        Object value = readSetting(pluginId, key);
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        return defaultValue;
    }

    public int getPluginSettingInt(String pluginId, String key, int defaultValue) {
        Object value = readSetting(pluginId, key);
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1 : 0;
        }
        return defaultValue;
    }

    public String getPluginSettingString(String pluginId, String key, String defaultValue) {
        Object value = readSetting(pluginId, key);
        return value == null ? defaultValue : String.valueOf(value);
    }

    public void setPluginSetting(String pluginId, String key, Object value) {
        setPluginSettingJson(pluginId, key, toJson(value), true);
    }

    public void setPluginSettingAndTriggerOnChange(String pluginId, String key, Object value,
                                                   com.chaquo.python.PyObject onChangeCallback) {
        String json = toJson(value);
        setPluginSettingJson(pluginId, key, json, true);
        notifySettingChanged(pluginId, key, json);
        if (onChangeCallback != null) {
            try {
                onChangeCallback.call(value);
            } catch (Throwable t) {
                FileLog.e("PluginsController: on_change failed for " + pluginId + "/" + key, t);
            }
        }
    }

    private Object readSetting(String pluginId, String key) {
        String raw = getPluginSettingJson(pluginId, key);
        if (raw == null) {
            return null;
        }
        try {
            return fromJson(new JSONArray("[" + raw + "]").opt(0));
        } catch (Exception e) {
            return raw;
        }
    }

    private static String toJson(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Boolean || value instanceof Number) {
            return String.valueOf(value);
        }
        return JSONObject.quote(String.valueOf(value));
    }

    private static Object fromJson(Object value) {
        if (value == JSONObject.NULL) {
            return null;
        }
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            Map<String, Object> map = new HashMap<>();
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                map.put(key, fromJson(object.opt(key)));
            }
            return map;
        }
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            List<Object> list = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                list.add(fromJson(array.opt(i)));
            }
            return list;
        }
        return value;
    }

    public boolean dispatchSettingsCustomClick(String pluginId,
                                                org.telegram.ui.Components.UItem item,
                                                android.view.View view, boolean longClick) {
        return PythonPluginsEngine.getInstance().dispatchSettingsCustomClick(pluginId, item, view, longClick);
    }

    public Object getPluginSettingsCustomContent(String pluginId, String viewId,
                                                  android.content.Context context) {
        return PythonPluginsEngine.getInstance().getSettingsCustomContent(pluginId, viewId, context);
    }

    public android.view.View getPluginSettingsCustomView(String pluginId, String viewId,
                                                         android.content.Context context) {
        return PythonPluginsEngine.getInstance().getSettingsCustomView(pluginId, viewId, context);
    }

    /** Runtime identity of the rows/dialog which the host actually rendered.
     * An ordinary reload can reuse the Java Plugin model but not its Python
     * instance. An OFF/ON cycle can also retire an earlier owner epoch. */
    public static final class SettingsAdmission {
        final String id;
        final Plugin plugin;
        final PythonPluginsEngine.SettingsRuntime runtime;
        final long epoch;

        private SettingsAdmission(String id, Plugin plugin, PythonPluginsEngine.SettingsRuntime runtime, long epoch) {
            this.id = id;
            this.plugin = plugin;
            this.runtime = runtime;
            this.epoch = epoch;
        }
    }

    public SettingsAdmission capturePluginSettingsAdmission(String pluginId) {
        if (pluginId == null) return null;
        long epoch = runtimeDispatchEpoch();
        Plugin plugin = getPlugin(pluginId);
        SettingsAdmission admission = new SettingsAdmission(pluginId, plugin,
                PythonPluginsEngine.getInstance().getSettingsRuntime(pluginId), epoch);
        return isPluginSettingsAdmissionCurrent(admission) ? admission : null;
    }

    public boolean isPluginSettingsAdmissionCurrent(SettingsAdmission admission) {
        return admission != null && admission.plugin != null && admission.runtime != null
                && admission.plugin.loaded && admission.plugin.enabled
                && getPlugin(admission.id) == admission.plugin
                && !java.util.Objects.equals(replacingPluginId, admission.id)
                && isSettingsSourceCommitted(admission.id)
                && PythonPluginsEngine.getInstance().isStarted()
                && PythonPluginsEngine.getInstance().getSettingsRuntime(admission.id) == admission.runtime
                && PythonPluginsEngine.getInstance().getPluginInstances().get(admission.id) == admission.runtime.instance
                && isPluginRuntimeDispatchAllowed(admission.id, admission.epoch);
    }

    private boolean isSettingsSourceCommitted(String id) {
        InstallationTrial trial = installationTrial;
        return trial == null || !trial.id.equals(id);
    }

    public enum SettingEditResult { CONFIRMED, NOT_ADMITTED, NOT_CONFIRMED }

    /** Compatibility entry for a fresh host edit, not a retained screen. */
    public boolean tryNotifySettingChangedFromUi(String pluginId, String key, String jsonValue) {
        return notifyBoundSettingChangedFromUi(capturePluginSettingsAdmission(pluginId), key, jsonValue)
                == SettingEditResult.CONFIRMED;
    }

    /** Nonblocking admission and actual acknowledgment, not a void bridge call.
     * A rejected tryLock is different from an entered callback with an unknown
     * result: the UI must not invoke create_settings just to show a busy error. */
    public SettingEditResult notifyBoundSettingChangedFromUi(SettingsAdmission admission, String key, String jsonValue) {
        if (PluginSinkGate.refuseFromPlugin("changePluginSettingFromUi", false)
                || key == null || !isPluginSettingsAdmissionCurrent(admission)
                || !lifecycleMutation.tryLock()) return SettingEditResult.NOT_ADMITTED;
        try {
            if (!isPluginSettingsAdmissionCurrent(admission) || replacingPluginId != null
                    || !isPluginSettingsMutationAvailable(admission.id)) return SettingEditResult.NOT_ADMITTED;
            return PythonPluginsEngine.getInstance().tryNotifySettingChanged(admission, key, jsonValue)
                    && isPluginSettingsAdmissionCurrent(admission)
                    ? SettingEditResult.CONFIRMED : SettingEditResult.NOT_CONFIRMED;
        } finally {
            unlockLifecycleMutation();
        }
    }

    /** Из UI: пользователь изменил значение. */
    public void notifySettingChanged(String pluginId, String key, String jsonValue) {
        PythonPluginsEngine.getInstance().notifySettingChanged(pluginId, key, jsonValue);
    }

    /** Из UI: пользователь нажал элемент с on_click. Вьюха строки уезжает в плагин:
     * exteraGram зовёт колбэк как {@code callback.call(view)}, и плагины на это
     * рассчитывают — привязывают к ней меню и всплывашки. */
    public void dispatchSettingClick(String pluginId, String callbackId, android.view.View view) {
        PythonPluginsEngine.getInstance().dispatchSettingClick(pluginId, callbackId, view);
    }

    /**
     * Слушателей на плагин может быть несколько: подстраницы настроек живут
     * отдельными фрагментами поверх корневого, и перестроиться должен каждый
     * открытый — иначе экран под пальцем остаётся со старым списком.
     */
    public void addSettingsReloadListener(String pluginId, Runnable listener) {
        if (pluginId == null || listener == null) {
            return;
        }
        settingsReloadListeners
                .computeIfAbsent(pluginId, id -> new CopyOnWriteArrayList<>())
                .add(listener);
    }

    public void removeSettingsReloadListener(String pluginId, Runnable listener) {
        if (pluginId == null || listener == null) {
            return;
        }
        List<Runnable> list = settingsReloadListeners.get(pluginId);
        if (list == null) {
            return;
        }
        list.remove(listener);
        if (list.isEmpty() && settingsReloadListeners.remove(pluginId, list)) {
            PythonPluginsEngine.getInstance().releaseSettings(pluginId);
        }
    }

    public void reloadSettingsScreen(String pluginId) {
        PythonPluginsEngine.getInstance().invalidateSettingsJson(pluginId);
        List<Runnable> list = settingsReloadListeners.get(pluginId);
        if (list == null) {
            return;
        }
        for (Runnable r : list) {
            org.telegram.messenger.AndroidUtilities.runOnUIThread(r);
        }
    }

    // ---------- реестры хуков (зовётся из PythonBridge) ----------

    public void registerSendMessageHook(String pluginId, int priority) {
        if (PluginSinkGate.refuseForeign(pluginId, "registerSendMessageHook")) {
            return;
        }
        // PLUGINS-SECURITY.md, «Точки проверки»: хук исходящих даёт и чтение текста,
        // и отмену отправки. Отказ — молча не регистрируем, плагин продолжает жить.
        if (!PluginPermissions.check(pluginId, PluginPermissions.MESSAGES_SEND,
                "send-message hook")) {
            return;
        }
        sendMessageHooks.put(pluginId, priority);
        sendTargetsCache.invalidate();
    }

    public void registerRequestHook(String pluginId, String requestName, boolean matchSubstring, int priority) {
        if (PluginSinkGate.refuseForeign(pluginId, "registerRequestHook")) {
            return;
        }
        if (pluginId == null || requestName == null || requestName.isEmpty()) {
            return;
        }
        // PLUGINS-SECURITY.md: update/updates/post-request хуки требуют messages.read.
        // Pre- и post-request живут в одном реестре (findRequestHookTargets), разделить
        // их на регистрации нечем — поэтому гейт стоит на всей регистрации.
        if (!PluginPermissions.check(pluginId, PluginPermissions.MESSAGES_READ,
                "request hook " + requestName)) {
            return;
        }
        // Маршрутизация по имени: TL_updates* — контейнеры апдейтов, TL_update* —
        // одиночные апдейты, остальное — TL-запросы (pre/post request hook).
        Map<String, List<String>> target;
        if (matchSubstring) {
            target = requestHooksSubstring;
        } else if (requestName.startsWith("TL_updates") || requestName.startsWith("TL_updateShort")) {
            target = updatesContainerHooks;
        } else if (requestName.startsWith("TL_update")) {
            target = updateHooks;
        } else {
            target = requestHooks;
        }
        synchronized (target) {
            List<String> list = target.computeIfAbsent(requestName, k -> new ArrayList<>());
            if (!list.contains(pluginId)) {
                list.add(pluginId);
            }
        }
        hookPriorities.merge(priorityKey(requestName, pluginId), priority, Math::max);
        invalidateHookTargets();
    }

    private static String priorityKey(String hookName, String pluginId) {
        return hookName + '\u0001' + pluginId;
    }

    private int hookPriority(String hookName, String pluginId) {
        Integer stored = hookPriorities.get(priorityKey(hookName, pluginId));
        return stored != null ? stored : 0;
    }

    private static List<String> byPriority(Map<String, Integer> priorities) {
        List<String> ordered = new ArrayList<>(priorities.keySet());
        ordered.sort(Comparator
                .comparingInt((String id) -> priorities.get(id)).reversed()
                .thenComparing(Comparator.<String>naturalOrder()));
        return ordered;
    }



    /** Снять один request-хук плагина (SDK: {@code remove_hook(name)}). */
    public void unregisterRequestHook(String pluginId, String requestName) {
        if (PluginSinkGate.refuseForeign(pluginId, "unregisterRequestHook")) {
            return;
        }
        if (pluginId == null || requestName == null) {
            return;
        }
        synchronized (requestHooks) {
            dropPluginFromKey(requestHooks, requestName, pluginId);
        }
        synchronized (requestHooksSubstring) {
            dropPluginFromKey(requestHooksSubstring, requestName, pluginId);
        }
        synchronized (updateHooks) {
            dropPluginFromKey(updateHooks, requestName, pluginId);
        }
        synchronized (updatesContainerHooks) {
            dropPluginFromKey(updatesContainerHooks, requestName, pluginId);
        }
        hookPriorities.remove(priorityKey(requestName, pluginId));
        invalidateHookTargets();
    }

    /** Снять хук исходящих сообщений (SDK: {@code remove_hook("on_send_message_hook")}). */
    public void unregisterSendMessageHook(String pluginId) {
        if (PluginSinkGate.refuseForeign(pluginId, "unregisterSendMessageHook")) {
            return;
        }
        if (pluginId != null) {
            sendMessageHooks.remove(pluginId);
            sendTargetsCache.invalidate();
        }
    }

    private static void dropPluginFromKey(Map<String, List<String>> hooks, String key,
                                          String pluginId) {
        List<String> list = hooks.get(key);
        if (list == null) {
            return;
        }
        list.remove(pluginId);
        if (list.isEmpty()) {
            hooks.remove(key);
        }
    }

    /**
     * Опустевший ключ удаляется вместе со списком: иначе hasAnyRequestHooks() и
     * hasAnyUpdateHooks() остаются true навсегда, и каждый запрос платит за поиск
     * по карте, в которой уже никого нет.
     */
    private static void dropPluginFrom(Map<String, List<String>> hooks, String pluginId) {
        hooks.values().removeIf(list -> {
            list.remove(pluginId);
            return list.isEmpty();
        });
    }

    public void unregisterPluginHooks(String pluginId) {
        if (PluginSinkGate.refuseForeign(pluginId, "unregisterPluginHooks")) {
            return;
        }
        removeHooksByPluginId(pluginId);
        synchronized (menuItems) {
            menuItems.removeIf(item -> item.pluginId.equals(pluginId));
        }
        // Подсистемы с собственными реестрами.
        app.exteraless.plugins.files.FilesControllerJava.unregisterAllForPlugin(pluginId);
        app.exteraless.plugins.intents.IntentsDispatcher.unregisterAllForPlugin(pluginId);
        app.exteraless.plugins.utils.ClassProxyFactory.releaseAllForPlugin(pluginId);
    }

    @Override
    public void removeHooksByPluginId(String pluginId) {
        if (PluginSinkGate.refuseForeign(pluginId, "removeHooksByPluginId")) {
            return;
        }
        if (pluginId == null) {
            return;
        }
        sendMessageHooks.remove(pluginId);
        hookPriorities.keySet().removeIf(k -> k.endsWith('\u0001' + pluginId));
        synchronized (requestHooks) {
            dropPluginFrom(requestHooks, pluginId);
        }
        synchronized (requestHooksSubstring) {
            dropPluginFrom(requestHooksSubstring, pluginId);
        }
        synchronized (updateHooks) {
            dropPluginFrom(updateHooks, pluginId);
        }
        synchronized (updatesContainerHooks) {
            dropPluginFrom(updatesContainerHooks, pluginId);
        }
        invalidateHookTargets();
        app.exteraless.plugins.xposed.XposedHooks.unhookAllForPlugin(pluginId);
    }

    @Override
    public void cleanupPlugin(String pluginId) {
        if (PluginSinkGate.refuseForeign(pluginId, "cleanupPlugin")) {
            return;
        }
        unregisterPluginHooks(pluginId);
        invalidatePluginSettings(pluginId);
    }

    @Override
    public void addEventHook(String pluginId, String hookName, boolean matchSubstring, int priority) {
        if (PluginSinkGate.refuseForeign(pluginId, "addEventHook")) {
            return;
        }
        if (!matchSubstring && PluginsConstants.SEND_MESSAGE_HOOK.equals(hookName)) {
            registerSendMessageHook(pluginId, priority);
            return;
        }
        registerRequestHook(pluginId, hookName, matchSubstring, priority);
    }

    @Override
    public void removeEventHook(String pluginId, String hookName) {
        if (PluginSinkGate.refuseForeign(pluginId, "removeEventHook")) {
            return;
        }
        if (PluginsConstants.SEND_MESSAGE_HOOK.equals(hookName)) {
            unregisterSendMessageHook(pluginId);
            return;
        }
        unregisterRequestHook(pluginId, hookName);
    }

    // ---------- диспетчеры (зовутся из ядра Telegram) ----------

    /** События приложения из LaunchActivity: app_start/app_stop/app_pause/app_resume. */
    public void executeOnAppEvent(String event) {
        if (!PythonPluginsEngine.getInstance().isStarted()) {
            return;
        }
        final long epoch = runtimeDispatchEpoch();
        List<Plugin> snapshot = getPluginsSnapshot();
        ArrayList<String> receivers = new ArrayList<>();
        for (Plugin p : snapshot) {
            if (!isRuntimeDispatchAllowed(epoch)) break;
            if (p.enabled && p.loaded && p.handlesAppEvent && isPluginRuntimeDispatchAllowed(p.id, epoch)) {
                receivers.add(p.id);
            }
        }
        if (isRuntimeDispatchAllowed(epoch) && !receivers.isEmpty()) {
            PythonPluginsEngine.getInstance().runOnEngine(() -> {
                for (String id : receivers) {
                    if (!isRuntimeDispatchAllowed(epoch)) break;
                    Plugin p = getPlugin(id);
                    if (p != null && p.enabled && p.loaded && p.handlesAppEvent && isPluginRuntimeDispatchAllowed(id, epoch)) {
                        PythonPluginsEngine.getInstance().callAppEvent(id, event, epoch);
                    }
                }
            });
        }
        // Уход в фон: приложение дожило до сюда без падения. Снимаем маркер
        // (дальше процесс может убить сам Android, и это не вина плагина) и
        // обнуляем накопленные страйки загруженных плагинов.
        if (PluginsConstants.EVENT_APP_PAUSE.equals(event)
                || PluginsConstants.EVENT_APP_STOP.equals(event)) {
            PluginsWatchdog wd = getWatchdog();
            if (wd != null) {
                wd.onAppBackgrounded();
                for (Plugin p : snapshot) {
                    if (p.loaded) {
                        wd.noteHealthy(p.id);
                    }
                }
            }
        }
    }

    public boolean hasSendMessageHooks() {
        return isRuntimeDispatchAllowed() && !sendMessageHooks.isEmpty();
    }

    private static final ConcurrentHashMap<Class<?>, String> HOOK_NAMES = new ConcurrentHashMap<>();

    public static String hookName(Object object) {
        Class<?> cls = object.getClass();
        String name = HOOK_NAMES.get(cls);
        if (name == null) {
            name = cls.getSimpleName();
            HOOK_NAMES.put(cls, name);
        }
        return name;
    }

    /** Дешёвый гейт для ConnectionsManager: есть ли вообще request-хуки. */
    public boolean hasAnyRequestHooks() {
        return isRuntimeDispatchAllowed() && (!requestHooks.isEmpty() || !requestHooksSubstring.isEmpty());
    }

    /** Исходящее сообщение из SendMessagesHelper. CANCEL = не отправлять. */
    public HookResult executeOnSendMessageHook(int account, Object params) {
        final long epoch = runtimeDispatchEpoch();
        if (!isRuntimeDispatchAllowed(epoch) || sendMessageHooks.isEmpty() || !PythonPluginsEngine.getInstance().isStarted()) {
            return HookResult.DEFAULT;
        }
        List<String> sorted = sendTargetsCache.get("send", () -> byPriority(new HashMap<>(sendMessageHooks)));
        HookResult last = HookResult.DEFAULT;
        List<String> contributors = null;
        for (String pluginId : sorted) {
            if (!isRuntimeDispatchAllowed(epoch)) break;
            Plugin p = getPlugin(pluginId);
            if (p == null || !p.enabled || !p.loaded || !p.handlesSendMessage
                    || !isPluginRuntimeDispatchAllowed(pluginId, epoch)
                    || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_SEND)) {
                continue;
            }
            HookResult r = PythonPluginsEngine.getInstance().callSendMessageHook(pluginId, account, params, epoch);
            if (!isRuntimeDispatchAllowed(epoch)) break;
            if (!isPluginRuntimeDispatchAllowed(pluginId, epoch) || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_SEND)) continue;
            if (r.isCancel()) {
                return r;
            }
            if (r.strategy != HookResult.Strategy.DEFAULT) {
                if (contributors == null) contributors = new ArrayList<>();
                contributors.add(pluginId);
                Object replacement = r.replacement(org.telegram.messenger.SendMessagesHelper.SendMessageParams.class);
                if (replacement != null) {
                    params = replacement;
                }
                last = new HookResult(r.strategy, params);
            }
            if (r.isFinal()) {
                break;
            }
        }
        return areHookContributorsCurrent(contributors, epoch) ? last : HookResult.DEFAULT;
    }

    /** Перед отправкой TL-запроса. CANCEL = запрос не уходит. */
    public HookResult executePreRequestHook(int account, String requestName, Object request) {
        final long epoch = runtimeDispatchEpoch();
        if (!isRuntimeDispatchAllowed(epoch)) return HookResult.DEFAULT;
        List<String> targets = findRequestHookTargets(requestName);
        if (targets.isEmpty() || !PythonPluginsEngine.getInstance().isStarted()) {
            return HookResult.DEFAULT;
        }
        HookResult last = HookResult.DEFAULT;
        List<String> contributors = null;
        for (String pluginId : targets) {
            if (!isRuntimeDispatchAllowed(epoch)) break;
            Plugin p = getPlugin(pluginId);
            if (p == null || !p.enabled || !p.loaded || !p.handlesPreRequest
                    || !isPluginRuntimeDispatchAllowed(pluginId, epoch)
                    || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_READ)) {
                continue;
            }
            HookResult r = PythonPluginsEngine.getInstance()
                    .callPreRequestHook(pluginId, account, requestName, request, epoch);
            if (!isRuntimeDispatchAllowed(epoch)) break;
            if (!isPluginRuntimeDispatchAllowed(pluginId, epoch) || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_READ)) continue;
            if (r.isCancel()) {
                return r;
            }
            if (r.strategy != HookResult.Strategy.DEFAULT) {
                if (contributors == null) contributors = new ArrayList<>();
                contributors.add(pluginId);
                Object replacement = r.replacement(org.telegram.tgnet.TLObject.class);
                if (replacement != null) {
                    request = replacement;
                }
                last = new HookResult(r.strategy, request);
            }
            if (r.isFinal()) {
                break;
            }
        }
        return areHookContributorsCurrent(contributors, epoch) ? last : HookResult.DEFAULT;
    }

    /** После ответа на TL-запрос. */
    public HookResult executePostRequestHook(int account, String requestName, Object response, Object error) {
        final long epoch = runtimeDispatchEpoch();
        if (!isRuntimeDispatchAllowed(epoch)) return HookResult.DEFAULT;
        List<String> targets = findRequestHookTargets(requestName);
        if (targets.isEmpty() || !PythonPluginsEngine.getInstance().isStarted()) {
            return HookResult.DEFAULT;
        }
        HookResult last = HookResult.DEFAULT;
        List<String> contributors = null;
        for (String pluginId : targets) {
            if (!isRuntimeDispatchAllowed(epoch)) break;
            Plugin p = getPlugin(pluginId);
            if (p == null || !p.enabled || !p.loaded || !p.handlesPostRequest
                    || !isPluginRuntimeDispatchAllowed(pluginId, epoch)
                    || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_READ)) {
                continue;
            }
            HookResult r = PythonPluginsEngine.getInstance()
                    .callPostRequestHook(pluginId, account, requestName, response, error, epoch);
            if (!isRuntimeDispatchAllowed(epoch)) break;
            if (!isPluginRuntimeDispatchAllowed(pluginId, epoch) || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_READ)) continue;
            if (r.isCancel()) {
                return r;
            }
            if (r.strategy != HookResult.Strategy.DEFAULT) {
                if (contributors == null) contributors = new ArrayList<>();
                contributors.add(pluginId);
                Object replacement = r.replacement(org.telegram.tgnet.TLObject.class);
                if (replacement != null) {
                    response = replacement;
                }
                Object errorReplacement = r.errorReplacement(org.telegram.tgnet.TLRPC.TL_error.class);
                if (errorReplacement != null) {
                    error = errorReplacement;
                }
                last = new HookResult(r.strategy, response, error);
            }
            if (r.isFinal()) {
                break;
            }
        }
        return areHookContributorsCurrent(contributors, epoch) ? last : HookResult.DEFAULT;
    }

    private boolean areHookContributorsCurrent(List<String> contributors, long epoch) {
        if (!isRuntimeDispatchAllowed(epoch)) return false;
        if (contributors != null) {
            for (String id : contributors) {
                if (!isPluginRuntimeDispatchAllowed(id, epoch)) return false;
            }
        }
        return isRuntimeDispatchAllowed(epoch);
    }

    private List<String> findRequestHookTargets(String requestName) {
        return requestTargetsCache.get(requestName, () -> resolveRequestHookTargets(requestName));
    }

    // ---------- хуки апдейтов ----------

    public boolean hasAnyUpdateHooks() {
        return isRuntimeDispatchAllowed() && (!updateHooks.isEmpty() || !requestHooksSubstring.isEmpty());
    }

    public boolean hasAnyUpdatesContainerHooks() {
        return isRuntimeDispatchAllowed() && (!updatesContainerHooks.isEmpty() || !requestHooksSubstring.isEmpty());
    }

    /** Одиночный апдейт из MessagesController.processUpdateArray. CANCEL = не обрабатывать. */
    public HookResult executeOnUpdateHook(int account, String updateName, Object update) {
        final long epoch = runtimeDispatchEpoch();
        if (!isRuntimeDispatchAllowed(epoch)) return HookResult.DEFAULT;
        List<String> targets = updateTargetsCache.get(updateName, () -> resolveHookTargets(updateName, updateHooks));
        if (targets.isEmpty() || !PythonPluginsEngine.getInstance().isStarted()) {
            return HookResult.DEFAULT;
        }
        HookResult last = HookResult.DEFAULT;
        List<String> contributors = null;
        for (String pluginId : targets) {
            if (!isRuntimeDispatchAllowed(epoch)) break;
            Plugin p = getPlugin(pluginId);
            if (p == null || !p.enabled || !p.loaded || !p.handlesUpdate
                    || !isPluginRuntimeDispatchAllowed(pluginId, epoch)
                    || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_READ)) {
                continue;
            }
            HookResult r = PythonPluginsEngine.getInstance()
                    .callUpdateHook(pluginId, account, updateName, update, epoch);
            if (!isRuntimeDispatchAllowed(epoch)) break;
            if (!isPluginRuntimeDispatchAllowed(pluginId, epoch) || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_READ)) continue;
            if (r.isCancel()) {
                return r;
            }
            if (r.strategy != HookResult.Strategy.DEFAULT) {
                if (contributors == null) contributors = new ArrayList<>();
                contributors.add(pluginId);
                Object replacement = r.replacement(org.telegram.tgnet.TLRPC.Update.class);
                if (replacement != null) {
                    update = replacement;
                }
                last = new HookResult(r.strategy, update);
            }
            if (r.isFinal()) {
                break;
            }
        }
        return areHookContributorsCurrent(contributors, epoch) ? last : HookResult.DEFAULT;
    }

    /** Контейнер апдейтов из MessagesController.processUpdates. CANCEL = не обрабатывать. */
    public HookResult executeOnUpdatesHook(int account, String containerName, Object updates) {
        final long epoch = runtimeDispatchEpoch();
        if (!isRuntimeDispatchAllowed(epoch)) return HookResult.DEFAULT;
        List<String> targets = updatesTargetsCache.get(containerName, () -> resolveHookTargets(containerName, updatesContainerHooks));
        if (targets.isEmpty() || !PythonPluginsEngine.getInstance().isStarted()) {
            return HookResult.DEFAULT;
        }
        HookResult last = HookResult.DEFAULT;
        List<String> contributors = null;
        for (String pluginId : targets) {
            if (!isRuntimeDispatchAllowed(epoch)) break;
            Plugin p = getPlugin(pluginId);
            if (p == null || !p.enabled || !p.loaded || !p.handlesUpdates
                    || !isPluginRuntimeDispatchAllowed(pluginId, epoch)
                    || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_READ)) {
                continue;
            }
            HookResult r = PythonPluginsEngine.getInstance()
                    .callUpdatesHook(pluginId, account, containerName, updates, epoch);
            if (!isRuntimeDispatchAllowed(epoch)) break;
            if (!isPluginRuntimeDispatchAllowed(pluginId, epoch) || !PluginPermissions.has(pluginId, PluginPermissions.MESSAGES_READ)) continue;
            if (r.isCancel()) {
                return r;
            }
            if (r.strategy != HookResult.Strategy.DEFAULT) {
                if (contributors == null) contributors = new ArrayList<>();
                contributors.add(pluginId);
                Object replacement = r.replacement(org.telegram.tgnet.TLRPC.Updates.class);
                if (replacement != null) {
                    updates = replacement;
                }
                last = new HookResult(r.strategy, updates);
            }
            if (r.isFinal()) {
                break;
            }
        }
        return areHookContributorsCurrent(contributors, epoch) ? last : HookResult.DEFAULT;
    }

    /** Пункты меню для типа, отсортированные по priority (desc). Зовут патчи ядра при построении меню. */
    public List<MenuItemRecord> getMenuItemsFor(MenuItemRecord.MenuType type) {
        List<MenuItemRecord> result = new ArrayList<>();
        if (!isRuntimeDispatchAllowed()) return result;
        synchronized (menuItems) {
            for (MenuItemRecord item : menuItems) {
                if (item.menuType == type && isPluginRuntimeEnabled(item.pluginId)) {
                    result.add(item);
                }
            }
        }
        result.sort((a, b) -> Integer.compare(b.priority, a.priority));
        return result;
    }

    // ---------- клики по пунктам меню (зовутся из патчей ядра) ----------

    /** Найти пункт меню и вызвать его Python on_click с Map-контекстом. */
    public void dispatchMenuClick(String pluginId, String itemId, java.util.Map<String, Object> context) {
        MenuItemRecord target = findMenuItem(pluginId, itemId);
        if (target != null) {
            invokeMenuCallback(pluginId, target.onClick, context);
        }
    }

    public boolean dispatchMenuLongClick(String pluginId, String itemId, java.util.Map<String, Object> context) {
        MenuItemRecord target = findMenuItem(pluginId, itemId);
        return target != null && invokeMenuCallback(pluginId, target.onLongClick, context);
    }

    private MenuItemRecord findMenuItem(String pluginId, String itemId) {
        synchronized (menuItems) {
            for (MenuItemRecord item : menuItems) {
                if (item.pluginId.equals(pluginId) && item.itemId.equals(itemId)) {
                    return item;
                }
            }
        }
        return null;
    }

    private boolean invokeMenuCallback(String pluginId, com.chaquo.python.PyObject callback,
                                       java.util.Map<String, Object> context) {
        final long epoch = runtimeDispatchEpoch();
        if (!isPluginRuntimeDispatchAllowed(pluginId, epoch) || callback == null || org.telegram.ui.Wallet.WalletPluginFreeze.isFrozen()) {
            return false;
        }
        PluginsWatchdog wd = getWatchdog();
        wd.notePluginEnter(pluginId);
        try {
            if (!isPluginRuntimeDispatchAllowed(pluginId, epoch)) return false;
            callback.callAttr("__call__", context);
        } catch (Throwable t) {
            if (isPluginRuntimeDispatchAllowed(pluginId, epoch)) wd.handlePluginError(pluginId, t);
            else FileLog.e("PluginsController: stale menu callback failed for " + pluginId, t);
        } finally {
            wd.notePluginExit(pluginId);
        }
        return isPluginRuntimeDispatchAllowed(pluginId, epoch);
    }

    // ---------- меню ----------

    private static final AtomicLong generatedMenuItemId = new AtomicLong();

    public String registerMenuItem(String pluginId, String jsonMenuItem,
                                   com.chaquo.python.PyObject onClick) {
        return registerMenuItem(pluginId, jsonMenuItem, onClick, null);
    }

    public String registerMenuItem(String pluginId, String jsonMenuItem,
                                   com.chaquo.python.PyObject onClick,
                                   com.chaquo.python.PyObject onLongClick) {
        if (PluginSinkGate.refuseForeign(pluginId, "registerMenuItem")) {
            return null;
        }
        try {
            JSONObject obj = new JSONObject(jsonMenuItem);
            String requestedId = obj.optString("item_id");
            MenuItemRecord.MenuType menuType = MenuItemRecord.MenuType.fromString(obj.optString("menu_type"));
            String text = obj.optString("text");
            String subtext = JsonUtils.optStringOrNull(obj, "subtext");
            String icon = JsonUtils.optStringOrNull(obj, "icon");
            String condition = JsonUtils.optStringOrNull(obj, "condition");
            int priority = obj.optInt("priority", 0);
            final String finalItemId;
            synchronized (menuItems) {
                String itemId = requestedId;
                if (itemId == null || itemId.isEmpty()) {
                    itemId = findSameMenuItemId(pluginId, menuType, text, subtext, icon, condition, priority);
                }
                if (itemId == null || itemId.isEmpty()) {
                    itemId = pluginId + "_" + generatedMenuItemId.incrementAndGet();
                }
                finalItemId = itemId;
                MenuItemRecord record = new MenuItemRecord(pluginId, itemId, menuType, text, subtext,
                        icon, condition, priority, onClick, onLongClick);
                menuItems.removeIf(i -> i.pluginId.equals(pluginId) && i.itemId.equals(finalItemId));
                menuItems.add(record);
                menuItems.sort(Comparator.comparingInt((MenuItemRecord i) -> i.priority).reversed());
            }
            notifyMenuItemsUpdated();
            return finalItemId;
        } catch (Exception e) {
            FileLog.e("PluginsController: bad menu item json", e);
            return null;
        }
    }

    private String findSameMenuItemId(String pluginId, MenuItemRecord.MenuType menuType, String text,
                                      String subtext, String icon, String condition, int priority) {
        synchronized (menuItems) {
            for (MenuItemRecord item : menuItems) {
                if (item.pluginId.equals(pluginId) && item.menuType == menuType
                        && java.util.Objects.equals(item.text, text)
                        && java.util.Objects.equals(item.subtext, subtext)
                        && java.util.Objects.equals(item.icon, icon)
                        && java.util.Objects.equals(item.condition, condition)
                        && item.priority == priority) {
                    return item.itemId;
                }
            }
        }
        return null;
    }

    @Override
    public boolean removeMenuItem(String pluginId, String itemId) {
        if (PluginSinkGate.refuseForeign(pluginId, "removeMenuItem")) {
            return false;
        }
        boolean removed;
        synchronized (menuItems) {
            removed = menuItems.removeIf(i -> i.pluginId.equals(pluginId) && i.itemId.equals(itemId));
        }
        notifyMenuItemsUpdated();
        return removed;
    }

    @Override
    public void removeMenuItemsByPluginId(String pluginId) {
        if (PluginSinkGate.refuseForeign(pluginId, "removeMenuItemsByPluginId")) {
            return;
        }
        boolean removed;
        synchronized (menuItems) {
            removed = menuItems.removeIf(i -> i.pluginId.equals(pluginId));
        }
        if (removed) {
            notifyMenuItemsUpdated();
        }
    }

    /**
     * Реестр пунктов изменился — экраны с подменю плагинов пересобирают его.
     * Зовётся при регистрации/снятии пункта и при выгрузке плагина.
     */
    private final Runnable menuItemsUpdatedRunnable = () ->
            org.telegram.messenger.NotificationCenter.getGlobalInstance()
                    .postNotificationName(org.telegram.messenger.NotificationCenter.pluginMenuItemsUpdated);

    public void notifyMenuItemsUpdated() {
        AndroidUtilities.cancelRunOnUIThread(menuItemsUpdatedRunnable);
        AndroidUtilities.runOnUIThread(menuItemsUpdatedRunnable, 50);
    }

    private void invalidateHookTargets() {
        sendTargetsCache.invalidate();
        requestTargetsCache.invalidate();
        updateTargetsCache.invalidate();
        updatesTargetsCache.invalidate();
    }

    private List<String> resolveRequestHookTargets(String requestName) {
        return resolveHookTargets(requestName, requestHooks);
    }

    private List<String> resolveHookTargets(String requestName, Map<String, List<String>> exactHooks) {
        Map<String, Integer> priorities = new HashMap<>();
        synchronized (exactHooks) {
            List<String> exact = exactHooks.get(requestName);
            if (exact != null) {
                for (String pluginId : exact) {
                    priorities.merge(pluginId, hookPriority(requestName, pluginId), Math::max);
                }
            }
        }
        synchronized (requestHooksSubstring) {
            for (Map.Entry<String, List<String>> e : requestHooksSubstring.entrySet()) {
                if (requestName != null && requestName.contains(e.getKey())) {
                    for (String pluginId : e.getValue()) {
                        priorities.merge(pluginId, hookPriority(e.getKey(), pluginId), Math::max);
                    }
                }
            }
        }
        return byPriority(priorities);
    }
}
