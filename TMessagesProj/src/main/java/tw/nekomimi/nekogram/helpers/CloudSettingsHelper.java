package tw.nekomimi.nekogram.helpers;

import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.text.TextUtils;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.google.gson.JsonObject;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CheckBoxSquare;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.TextViewSwitcher;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public class CloudSettingsHelper {
    public static final SharedPreferences.OnSharedPreferenceChangeListener listener = (preferences, key) -> CloudSettingsHelper.getInstance().doAutoSync();
    private static final SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("nekocloud", Context.MODE_PRIVATE);
    public enum CloudBackupState { AVAILABLE, NONE, INVALID, RESIDUAL, UNAVAILABLE, REPAIR_REQUIRED }

    private record CloudBackupStatus(CloudBackupState state, long date) {}

    private final SparseArray<CloudBackupStatus> cloudStatuses = new SparseArray<>();
    private final SparseArray<UserConfig.AccountSession> cloudStatusOwners = new SparseArray<>();
    // A dispatched pointer write can affect this UID after its original local session ends.
    private final HashSet<Long> suspectUsers = new HashSet<>();
    private final CloudOperationGate gate = new CloudOperationGate();
    private final CloudPayloadWorker payloadWorker = new CloudPayloadWorker();
    private CloudOperation activeOperation;
    private CloudOperation pendingAutoSync;
    private volatile long selectionEpoch;
    private volatile long cloudDateEpoch;
    private volatile long cloudDateRequest;
    private final boolean mainProcess = isMainProcess();
    public static final long CLOUD_DATE_UNKNOWN = -2L;
    public static final long CLOUD_DATE_REPAIR_REQUIRED = -3L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<java.lang.ref.WeakReference<Runnable>> cloudStatusObservers = new ArrayList<>();
    private final Runnable cloudStatusNotifier = () -> {
        ArrayList<Runnable> live = new ArrayList<>();
        cloudStatusObservers.removeIf(ref -> {
            Runnable observer = ref.get();
            if (observer == null) return true;
            live.add(observer);
            return false;
        });
        for (Runnable observer : live) {
            try {
                observer.run();
            } catch (RuntimeException error) {
                FileLog.e(error);
            }
        }
    };
    private static final String SETTINGS_CHUNKS_COUNT_KEY = "neko_settings";
    private static final String SETTINGS_CHUNK_KEY_PREFIX = "neko_settings_";
    private static final String SETTINGS_UPDATED_AT_KEY = "neko_settings_updated_at";
    private static final String SETTINGS_ENCODING_KEY = "neko_settings_encoding";
    private static final String SETTINGS_ENCODING_GZIP_BASE64_V1 = "gzip_base64_v1";
    private static final String MANIFEST_KEY = "neko_settings_manifest_v2";
    private static final String GENERATION_PREFIX = "neko_settings_v2_";
    private static final String DELETED_PREFIX = "deleted_v2:";
    private static final int MAX_CHUNK_CHARS = 3000;
    private static final int RESTORE_BATCH_SIZE = 50;
    private static final int MAX_CLOUD_PAYLOAD_CHARS = 8 * 1024 * 1024;
    private static final int MAX_CLOUD_CHUNKS = (MAX_CLOUD_PAYLOAD_CHARS + MAX_CHUNK_CHARS - 1) / MAX_CHUNK_CHARS;
    private static final int MAX_CLOUD_JSON_BYTES = 32 * 1024 * 1024;
    private static final int MAX_GENERATION_KEYS = MAX_CLOUD_CHUNKS * 3;
    private static final int MAX_GENERATIONS = 16;
    private static final Pattern ID = Pattern.compile("[0-9a-f]{32}");
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern GENERATION_KEY = Pattern.compile(GENERATION_PREFIX + "([0-9a-f]{32})_([0-9]{1,4})");
    private static final Pattern LEGACY_KEY = Pattern.compile(SETTINGS_CHUNK_KEY_PREFIX + "(0|[1-9][0-9]{0,3})");
    private static final String STORAGE_LIMIT = "CLOUD_BACKUP_STORAGE_LIMIT";
    private static final String CORRUPT_BACKUP = "INVALID_CLOUD_BACKUP";
    private static final String RECEIPT_FAILURE = "CLOUD_BACKUP_RECEIPT_FAILED";
    public static final String RESTORE_APPLY_FAILED = "CLOUD_RESTORE_APPLY_FAILED";
    public static final String RESTORE_ROLLBACK_INCOMPLETE = "CLOUD_RESTORE_ROLLBACK_INCOMPLETE";
    private static final String ACCOUNT_CHANGED = "ACCOUNT_CHANGED";
    public static final String DELETE_INCOMPLETE = "CLOUD_BACKUP_DELETE_INCOMPLETE";

    private static final long REQUEST_TIMEOUT_MS = 45_000L;
    private static final long VERIFY_TIMEOUT_MS = 180_000L;
    private static final long AUTO_SYNC_DELAY_MS = 1200L;
    private static boolean isMainProcess() {
        String processName;
        if (Build.VERSION.SDK_INT >= 28) {
            processName = Application.getProcessName();
        } else {
            // The restart activity runs in :nagramx. Android 23-27 don't expose getProcessName().
            try (FileInputStream input = new FileInputStream("/proc/self/cmdline")) {
                byte[] buffer = new byte[256];
                int length = input.read(buffer);
                int end = 0;
                while (end < Math.max(0, length) && buffer[end] != 0) end++;
                processName = new String(buffer, 0, end, StandardCharsets.UTF_8);
            } catch (Exception unavailable) {
                return false;
            }
        }
        return ApplicationLoader.applicationContext.getPackageName().equals(processName);
    }

    private CloudSettingsHelper() {
        if (!mainProcess) return;
        onMain(() -> NotificationCenter.getGlobalInstance().addObserver((id, account, args) -> {
            selectionEpoch++;
            clearPendingAutoSync();
            notifyCloudStatusChanged();
        }, NotificationCenter.activeAccountChanged));
    }

    private final Runnable cloudSyncRunnable = () -> {
        CloudOperation operation = pendingAutoSync;
        if (operation == null || !operation.allowed("auto_sync")
                || gate.isUncertain() || suppressAutoSync()) {
            pendingAutoSync = null;
            return;
        }
        // Keep only the newest queued change; the owner drains it at a safe terminal result.
        if (gate.isBusy()) return;
        pendingAutoSync = null;
        if (suspectUsers.contains(operation.user)) return;
        syncToCloud(operation, (success, error) -> {
            // The user may have switched accounts while the cloud request was outstanding.
            if (!success && operation.valid() && !"AUTO_SYNC_DISABLED".equals(error)) {
                var global = BulletinFactory.global();
                if (getString(R.string.CloudConfigOperationUnknown).equals(error)
                        || getString(R.string.CloudConfigOperationTimeout).equals(error)
                        || getString(R.string.CloudConfigRepairRequired).equals(error)
                        || getString(R.string.CloudConfigOperationBusy).equals(error)
                        || getString(R.string.CloudConfigProcessingTimeout).equals(error)
                        || getString(R.string.CloudConfigProcessingBusy).equals(error)
                        || getString(R.string.CloudConfigProcessingFailed).equals(error)
                        || getString(R.string.CloudConfigApiKeysChanged).equals(error)) {
                    global.createSimpleBulletin(R.raw.error, error).show();
                } else if (error == null) {
                    global.createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigSyncFailed)).show();
                } else {
                    global.createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigSyncFailed), error).show();
                }
            }
        });
    };

    public static CloudSettingsHelper getInstance() {
        return InstanceHolder.instance;
    }

    public void sync(Utilities.Callback2<Boolean, String> callback) {
        syncToCloud(callback);
    }

    public void restore(Utilities.Callback2<Boolean, String> callback) {
        restoreFromCloud(callback);
    }

    public void delete(Utilities.Callback2<Boolean, String> callback) {
        deleteCloudBackup(callback);
    }

    public void fetchCloudSyncedDate(Utilities.Callback<Long> callback) {
        CloudOperation operation = new CloudOperation(Kind.STATUS);
        onMain(() -> fetchCloudSyncedDate(operation, callback));
    }

    private void fetchCloudSyncedDate(CloudOperation operation, Utilities.Callback<Long> callback) {
        if (!operation.valid()) { callback.run(CLOUD_DATE_UNKNOWN); return; }
        if (suspectUsers.contains(operation.user) || cloudStatusMasked(operation)) {
            callback.run(getCloudSyncedDate());
            return;
        }
        final long epoch = cloudDateEpoch;
        final long request = ++cloudDateRequest;
        final class StatusRequest {
            volatile boolean finished;

            boolean stillAllowed() {
                return !finished && operation.account == UserConfig.selectedAccount && operation.selection == selectionEpoch
                        && epoch == cloudDateEpoch && request == cloudDateRequest;
            }

            boolean current() {
                return stillAllowed() && operation.valid() && !suspectUsers.contains(operation.user);
            }

            <T> CloudStorageHelper.GuardedCallback<T> callback(Utilities.Callback2<T, String> consumer) {
                return new CloudStorageHelper.GuardedCallback<T>() {
                    @Override public void run(T value, String error, boolean ack) { consumer.run(value, error); }
                    @Override public boolean stillAllowed() { return StatusRequest.this.stillAllowed(); }
                };
            }

            final Runnable timeout = () -> finish(CloudBackupState.UNAVAILABLE, -1);
            void finish(CloudBackupState state, long date) {
                if (finished) return;
                boolean store = current();
                finished = true;
                handler.removeCallbacks(timeout);
                if (store) cacheStatus(operation, state, date);
                else if (operation.valid() && request == cloudDateRequest && getCloudSyncedDate() == 0L) {
                    cacheStatus(operation, CloudBackupState.UNAVAILABLE, -1);
                }
                long latest = operation.valid() ? getCloudSyncedDate() : 0L;
                callback.run(latest == 0L ? CLOUD_DATE_UNKNOWN : latest);
            }
            void residual() {
                operation.storage.getKeys(operation.session, this::current, callback((keys, error) -> {
                    if (!current() || error != null || keys == null) { finish(CloudBackupState.UNAVAILABLE, -1); return; }
                    for (String key : keys) {
                        if (legacyKey(key) || key.startsWith(GENERATION_PREFIX)) {
                            finish(CloudBackupState.RESIDUAL, -1);
                            return;
                        }
                    }
                    Map<String, AuthoredReceipt> receipts = readReceipts(operation);
                    finish(receipts == null || receipts.values().stream().anyMatch(receipt -> receipt.state == ReceiptState.PUBLISHING)
                            ? CloudBackupState.RESIDUAL : CloudBackupState.NONE, -1);
                }));
            }
            void read() {
                operation.storage.getItem(MANIFEST_KEY, operation.session, this::current, callback((pointer, error) -> {
                    if (!current() || error != null) { finish(CloudBackupState.UNAVAILABLE, -1); return; }
                    if (deleted(pointer)) { residual(); return; }
                    if (pointer != null) {
                        Manifest current = Manifest.parse(pointer);
                        finish(current == null ? CloudBackupState.INVALID : CloudBackupState.AVAILABLE,
                                current == null ? -1 : current.timestamp);
                        return;
                    }
                    operation.storage.getItems(legacyMetadataKeys(), operation.session, this::current, callback((legacy, legacyError) -> {
                        if (!current() || legacyError != null || legacy == null) {
                            finish(CloudBackupState.UNAVAILABLE, -1);
                        } else if (!legacy.containsKey(SETTINGS_CHUNKS_COUNT_KEY)) {
                            residual();
                        } else {
                            CloudBackupState state = legacyCount(legacy) > 0 && validLegacyEncoding(legacy.get(SETTINGS_ENCODING_KEY))
                                    ? CloudBackupState.AVAILABLE : CloudBackupState.INVALID;
                            finish(state, positiveLong(legacy.get(SETTINGS_UPDATED_AT_KEY)));
                        }
                    }));
                }));
            }
        }
        StatusRequest status = new StatusRequest();
        handler.postDelayed(status.timeout, REQUEST_TIMEOUT_MS);
        try {
            status.read();
        } catch (RuntimeException error) {
            status.finish(CloudBackupState.UNAVAILABLE, -1);
        }
    }

    // UI observers receive only status changes, never the completion of a prior request.
    // Weak references are a fallback if a screen is destroyed without unregistering.
    public void addCloudStatusObserver(Runnable observer) {
        onMain(() -> {
            if (observer == null) return;
            cloudStatusObservers.removeIf(ref -> ref.get() == null);
            for (var ref : cloudStatusObservers) if (ref.get() == observer) return;
            cloudStatusObservers.add(new java.lang.ref.WeakReference<>(observer));
        });
    }

    public void removeCloudStatusObserver(Runnable observer) {
        onMain(() -> cloudStatusObservers.removeIf(ref -> ref.get() == null || ref.get() == observer));
    }

    private void notifyCloudStatusChanged() {
        if (cloudStatusObservers.isEmpty()) return;
        handler.removeCallbacks(cloudStatusNotifier);
        handler.post(cloudStatusNotifier);
    }

    private void cacheStatus(CloudOperation operation, CloudBackupState state, long date) {
        if (!operation.valid()) return;
        cloudStatusOwners.put(operation.account, operation.session);
        cloudStatuses.put(operation.account, new CloudBackupStatus(state, date));
        notifyCloudStatusChanged();
    }

    private boolean cloudStatusMasked(CloudOperation operation) {
        return activeOperation != null && activeOperation.changesCloud() && activeOperation.user == operation.user;
    }

    private CloudBackupStatus getCloudStatus() {
        CloudOperation operation = new CloudOperation(Kind.STATUS);
        if (!operation.valid()) return null;
        if (cloudStatusMasked(operation)) return new CloudBackupStatus(CloudBackupState.UNAVAILABLE, -1);
        if (suspectUsers.contains(operation.user)) return new CloudBackupStatus(CloudBackupState.REPAIR_REQUIRED, -1);
        return cloudStatusOwners.get(operation.account) == operation.session ? cloudStatuses.get(operation.account) : null;
    }

    public CloudBackupState getCloudBackupState() {
        CloudBackupStatus status = getCloudStatus();
        return status == null ? CloudBackupState.UNAVAILABLE : status.state;
    }

    public long getLocalSyncedDate() {
        CloudOperation operation = new CloudOperation(Kind.STATUS);
        return operation.valid() ? preferences.getLong(operation.key("updated_at"), -1L) : -1L;
    }

    public long getCloudSyncedDate() {
        CloudBackupStatus status = getCloudStatus();
        if (status == null) return 0L;
        return switch (status.state) {
            case AVAILABLE -> status.date;
            case UNAVAILABLE -> CLOUD_DATE_UNKNOWN;
            case REPAIR_REQUIRED -> CLOUD_DATE_REPAIR_REQUIRED;
            default -> -1L;
        };
    }

    public boolean isAutoSync() {
        return new CloudOperation(Kind.STATUS).allowed("auto_sync");
    }

    public void setAutoSync(boolean value) {
        CloudOperation operation = new CloudOperation(Kind.STATUS);
        onMain(() -> {
            if (!operation.valid()) return;
            if (!value) {
                clearPendingAutoSync();
                if (activeOperation != null && activeOperation.kind == Kind.AUTO_UPLOAD
                        && activeOperation.session == operation.session) {
                    activeOperation.autoSyncRevoked = true;
                }
            }
            preferences.edit().putBoolean(operation.key("auto_sync"), value).apply();
        });
    }

    public boolean isIncludeApiKeys() {
        return new CloudOperation(Kind.STATUS).allowed("include_api_keys");
    }

    public void setIncludeApiKeys(boolean value) {
        CloudOperation operation = new CloudOperation(Kind.STATUS);
        onMain(() -> {
            if (!operation.valid()) return;
            if (!value && activeOperation != null && activeOperation.session == operation.session) {
                activeOperation.apiKeysRevoked = true;
            }
            preferences.edit().putBoolean(operation.key("include_api_keys"), value).apply();
        });
    }

    public static String formatSyncDate(long date) {
        return date > 0 ? formatDateUntil(date) : getString(R.string.CloudConfigSyncDateNever);
    }

    public String formatCloudBackupStatus() {
        return switch (getCloudBackupState()) {
            case INVALID -> getString(R.string.OECloudInvalid);
            case RESIDUAL -> getString(R.string.OECloudResidualStatus);
            case UNAVAILABLE -> getString(R.string.OECloudUnavailable);
            case REPAIR_REQUIRED -> getString(R.string.CloudConfigStatusRepairRequired);
            case AVAILABLE -> getCloudSyncedDate() > 0 ? formatSyncDate(getCloudSyncedDate()) : getString(R.string.OECloudDateUnknown);
            case NONE -> formatSyncDate(-1);
        };
    }

    private static String formatDateUntil(long date) {
        try {
            Calendar rightNow = Calendar.getInstance();
            int year = rightNow.get(Calendar.YEAR);
            rightNow.setTimeInMillis(date);
            int dateYear = rightNow.get(Calendar.YEAR);

            if (year == dateYear) {
                return LocaleController.getInstance().getFormatterBannedUntilThisYear().format(new Date(date));
            } else {
                return LocaleController.getInstance().getFormatterBannedUntil().format(new Date(date));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return "LOC_ERR";
    }

    public void showDialog(BaseFragment parentFragment) {
        if (parentFragment == null || parentFragment.isFinished) return;
        var context = parentFragment.getParentActivity();
        if (context == null || context.isFinishing() || context.isDestroyed()) return;
        Theme.ResourcesProvider resourcesProvider = parentFragment.getResourceProvider();
        int selectedAccount = parentFragment.getCurrentAccount();
        UserConfig.AccountSession dialogSession = UserConfig.getInstance(selectedAccount).getAccountSession();
        if (!matchesLegacyDialogAccount(parentFragment, selectedAccount, dialogSession)) return;
        AlertDialog[] cloudDialog = new AlertDialog[1];
        AlertDialog[] confirmation = new AlertDialog[1];
        boolean[] busy = new boolean[1];
        // An attached dialog can refresh its label while the app is backgrounded;
        // actions, bulletins and restart prompts still require the foreground.
        java.util.function.BooleanSupplier attached = () -> cloudDialog[0] != null && cloudDialog[0].isShowing()
                && parentFragment.getParentActivity() == context && !context.isFinishing() && !context.isDestroyed()
                && matchesLegacyDialogAccount(parentFragment, selectedAccount, dialogSession);
        java.util.function.BooleanSupplier active = () -> attached.getAsBoolean() && !parentFragment.isPaused();
        java.util.function.BooleanSupplier canStart = () -> active.getAsBoolean() && !busy[0];

        AlertDialog.Builder builder = new AlertDialog.Builder(context, resourcesProvider);
        builder.setTitle(getString(R.string.CloudConfig));
        builder.setMessage(AndroidUtilities.replaceTags(getString(R.string.CloudConfigDesc)));
        builder.setTopImage(R.drawable.cloud, Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider));

        TextViewSwitcher syncedDate = new TextViewSwitcher(context);
        syncedDate.setFactory(() -> {
            TextView tv = new TextView(context);
            tv.setGravity(Gravity.START);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            tv.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourcesProvider));
            return tv;
        });
        syncedDate.setInAnimation(context, R.anim.alpha_in);
        syncedDate.setOutAnimation(context, R.anim.alpha_out);
        syncedDate.setText(formatSyncedDate(), false);

        ButtonWithCounterView restoreButton = new ButtonWithCounterView(context, false, resourcesProvider).setRound();
        restoreButton.setText(getString(R.string.CloudConfigRestore), false);
        restoreButton.setEnabled(false);
        restoreButton.setClickable(false);

        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(LinearLayout.VERTICAL);

        ButtonWithCounterView buttonTextView = new ButtonWithCounterView(context, true, resourcesProvider).setRound();
        buttonTextView.setText(getString(R.string.CloudConfigSync), false);
        linearLayout.addView(buttonTextView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 0, 16, 0));
        buttonTextView.setOnClickListener(view -> confirmLegacyCloudAction(context, resourcesProvider, confirmation,
                canStart, R.string.OECloudUpload, R.string.OECloudUploadConfirm, R.string.OECloudUpload, false, () -> {
            busy[0] = true;
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            sync((success, error) -> {
                busy[0] = false;
                if (!attached.getAsBoolean()) return;
                syncedDate.setText(formatSyncedDate());
                boolean hasCloudData = getCloudBackupState() == CloudBackupState.AVAILABLE;
                restoreButton.setEnabled(hasCloudData);
                restoreButton.setClickable(hasCloudData);
                if (!success && active.getAsBoolean()) showLegacyCloudError(context, resourcesProvider, R.string.CloudConfigSyncFailed, error);
            });
        }));

        linearLayout.addView(restoreButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 8, 16, 0));
        restoreButton.setOnClickListener(view -> {
            if (!restoreButton.isEnabled()) return;
            confirmLegacyCloudAction(context, resourcesProvider, confirmation, canStart,
                    R.string.OECloudRestore, R.string.OECloudRestoreConfirm, R.string.OECloudRestoreAction, false, () -> {
                busy[0] = true;
                syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
                restore((success, error) -> {
                    busy[0] = false;
                    if (!attached.getAsBoolean()) return;
                    syncedDate.setText(formatSyncedDate());
                    if (!active.getAsBoolean()) return;
                    if (!success) {
                        if (RESTORE_ROLLBACK_INCOMPLETE.equals(error)) {
                            new AlertDialog.Builder(context, resourcesProvider)
                                    .setTitle(getString(R.string.CloudConfigRestoreFailed))
                                    .setMessage(getString(R.string.OECloudRestoreRollbackIncomplete))
                                    .setPositiveButton(getString(R.string.OK), null)
                                    .show();
                        } else {
                            showLegacyCloudError(context, resourcesProvider, R.string.CloudConfigRestoreFailed,
                                    RESTORE_APPLY_FAILED.equals(error) ? getString(R.string.OECloudRestoreApplyFailed) : error);
                        }
                    } else {
                        confirmLegacyCloudAction(context, resourcesProvider, confirmation, canStart, R.string.NagramX,
                                R.string.RestartAppToTakeEffect, R.string.OK, false,
                                () -> AppRestartHelper.triggerRebirth(context, new Intent(context, LaunchActivity.class)));
                    }
                });
            });
        });

        ButtonWithCounterView deleteButton = new ButtonWithCounterView(context, false, resourcesProvider).setRound();
        deleteButton.setText(getString(R.string.DeleteCloudBackup), false);
        deleteButton.setTextColor(Theme.getColor(Theme.key_dialogTextRed));
        linearLayout.addView(deleteButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 8, 16, 0));
        deleteButton.setOnClickListener(view -> confirmLegacyCloudAction(context, resourcesProvider, confirmation,
                canStart, R.string.OECloudClear, R.string.OECloudClearConfirm, R.string.OECloudClearAction, true, () -> {
            busy[0] = true;
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            delete((success, error) -> {
                busy[0] = false;
                if (!attached.getAsBoolean()) return;
                syncedDate.setText(formatSyncedDate());
                boolean hasCloudData = getCloudBackupState() == CloudBackupState.AVAILABLE;
                restoreButton.setEnabled(hasCloudData);
                restoreButton.setClickable(hasCloudData);
                if (!active.getAsBoolean()) return;
                if (!success) {
                    if (error == null) {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.info, getString(R.string.CloudConfigNoBackupToDelete)).show();
                    } else {
                        showLegacyCloudError(context, resourcesProvider, R.string.DeleteCloudBackupFailed,
                                DELETE_INCOMPLETE.equals(error) ? getString(R.string.OECloudResidual) : error);
                    }
                } else {
                    BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.done, getString(R.string.DeleteCloudBackupSuccess)).show();
                }
            });
        }));

        MiniCheckBoxCell autoSyncCheck = new MiniCheckBoxCell(context, 8, resourcesProvider);
        autoSyncCheck.setTextAndValueAndCheck(getString(R.string.CloudConfigAutoSync), getString(R.string.CloudConfigAutoSyncDesc), isAutoSync());
        autoSyncCheck.setOnClickListener(view13 -> {
            if (!active.getAsBoolean()) return;
            setAutoSync(!isAutoSync());
            autoSyncCheck.setChecked(isAutoSync());
        });
        linearLayout.addView(autoSyncCheck, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 8, 8, 0));

        MiniCheckBoxCell apiKeysCheck = new MiniCheckBoxCell(context, 8, resourcesProvider);
        apiKeysCheck.setTextAndValueAndCheck(getString(R.string.OECloudGeminiKeyOptIn), getString(R.string.OECloudGeminiKeyOptInInfo), isIncludeApiKeys());
        apiKeysCheck.setOnClickListener(view -> {
            if (!active.getAsBoolean()) return;
            setIncludeApiKeys(!isIncludeApiKeys());
            apiKeysCheck.setChecked(isIncludeApiKeys());
        });
        linearLayout.addView(apiKeysCheck, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 0, 8, 0));

        linearLayout.addView(syncedDate, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 8, 16, 0));

        boolean[] statusLoaded = new boolean[1];
        boolean[] statusFetching = new boolean[1];
        boolean[] statusEmptyRefreshAttempted = new boolean[1];
        Runnable[] fetchStatus = new Runnable[1];
        Runnable statusObserver = () -> {
            if (!attached.getAsBoolean() || busy[0]) return;
            long date = getCloudSyncedDate();
            boolean hasCloudData = getCloudBackupState() == CloudBackupState.AVAILABLE;
            restoreButton.setEnabled(hasCloudData);
            restoreButton.setClickable(hasCloudData);
            syncedDate.setText(formatSyncedDate());
            if (date != 0L) {
                statusLoaded[0] = true;
                statusEmptyRefreshAttempted[0] = false;
            } else if (statusLoaded[0] && !statusFetching[0] && !statusEmptyRefreshAttempted[0]) {
                // The old session's read-only operation may have just released its lane.
                // Check this empty new-session cache once, without reusing its old date.
                statusEmptyRefreshAttempted[0] = true;
                fetchStatus[0].run();
            }
        };
        fetchStatus[0] = () -> {
            if (!attached.getAsBoolean() || busy[0] || statusFetching[0]) return;
            statusFetching[0] = true;
            fetchCloudSyncedDate(date -> {
                statusFetching[0] = false;
                statusLoaded[0] = true;
                statusObserver.run();
            });
        };
        builder.setView(linearLayout);
        cloudDialog[0] = builder.create();
        if (parentFragment.showDialog(cloudDialog[0], dismissed -> {
            removeCloudStatusObserver(statusObserver);
            if (confirmation[0] != null && confirmation[0].isShowing()) confirmation[0].dismiss();
        }) == null) return;
        if (attached.getAsBoolean()) addCloudStatusObserver(statusObserver);
        fetchStatus[0].run();
    }

    private static boolean matchesLegacyDialogAccount(BaseFragment fragment, int account, UserConfig.AccountSession session) {
        if (fragment.isFinished || fragment.getCurrentAccount() != account
                || UserConfig.selectedAccount != account) return false;
        UserConfig config = UserConfig.getInstance(account);
        return config.matchesAccountSession(session) && !app.exteraless.badges.ClientAccess.isDenied(account);
    }

    private static void confirmLegacyCloudAction(Context context, Theme.ResourcesProvider resources,
            AlertDialog[] confirmation, java.util.function.BooleanSupplier canStart,
            int title, int message, int positive, boolean destructive, Runnable action) {
        if (!canStart.getAsBoolean() || (confirmation[0] != null && confirmation[0].isShowing())) return;
        AlertDialog.Builder dialog = new AlertDialog.Builder(context, resources)
                .setTitle(getString(title))
                .setMessage(getString(message))
                .setPositiveButton(getString(positive), (dialogInterface, which) -> {
                    if (canStart.getAsBoolean()) action.run();
                })
                .setNegativeButton(getString(R.string.Cancel), null);
        if (destructive) dialog.makeRed(AlertDialog.BUTTON_POSITIVE);
        confirmation[0] = dialog.create();
        confirmation[0].show();
    }

    private static void showLegacyCloudError(Context context, Theme.ResourcesProvider resources, int title, String error) {
        var bulletin = BulletinFactory.of(Bulletin.BulletinWindow.make(context), resources);
        if (getString(R.string.CloudConfigOperationBusy).equals(error)
                || getString(R.string.CloudConfigOperationUnknown).equals(error)
                || getString(R.string.CloudConfigOperationTimeout).equals(error)
                || getString(R.string.CloudConfigRepairRequired).equals(error)
                || getString(R.string.CloudConfigProcessingTimeout).equals(error)
                || getString(R.string.CloudConfigProcessingBusy).equals(error)
                || getString(R.string.CloudConfigProcessingFailed).equals(error)
                || getString(R.string.CloudConfigApiKeysChanged).equals(error)) {
            bulletin.createSimpleBulletin(R.raw.error, error).show();
        } else if (error == null || "ACCOUNT_CHANGED".equals(error) || "Account changed".equals(error)) {
            bulletin.createSimpleBulletin(R.raw.error, getString(title)).show();
        } else {
            bulletin.createSimpleBulletin(R.raw.error, getString(title), error).show();
        }
    }

    private void onMain(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) runnable.run();
        else handler.post(runnable);
    }

    private boolean suppressAutoSync() {
        return activeOperation != null && (activeOperation.kind == Kind.RESTORE || activeOperation.kind == Kind.DELETE);
    }

    private void clearPendingAutoSync() {
        pendingAutoSync = null;
        handler.removeCallbacks(cloudSyncRunnable);
    }

    private void schedulePendingAutoSync() {
        if (gate.isUncertain() || suppressAutoSync()
                || pendingAutoSync != null && (!pendingAutoSync.allowed("auto_sync") || suspectUsers.contains(pendingAutoSync.user))) {
            clearPendingAutoSync();
        }
        if (pendingAutoSync != null && !gate.isBusy()) {
            handler.removeCallbacks(cloudSyncRunnable);
            handler.postDelayed(cloudSyncRunnable, AUTO_SYNC_DELAY_MS);
        }
    }

    public void doAutoSync() {
        // Capture the triggering account before crossing to the main queue.
        CloudOperation operation = new CloudOperation(Kind.AUTO_UPLOAD);
        onMain(() -> {
            if (!operation.allowed("auto_sync") || suppressAutoSync() || gate.isUncertain()) return;
            if (suspectUsers.contains(operation.user) && (activeOperation == null
                    || !activeOperation.changesCloud() || activeOperation.user != operation.user)) return;
            pendingAutoSync = operation;
            handler.removeCallbacks(cloudSyncRunnable);
            handler.postDelayed(cloudSyncRunnable, AUTO_SYNC_DELAY_MS);
        });
    }

    private enum Kind { STATUS, MANUAL_UPLOAD, AUTO_UPLOAD, RESTORE, DELETE }

    private final class CloudOperation {
        final Kind kind;
        final int account = UserConfig.selectedAccount;
        final UserConfig config = UserConfig.getInstance(account);
        final UserConfig.AccountSession session = config.getAccountSession();
        final int login = config.loginTime;
        final long selection = selectionEpoch;
        final long user = session == null ? 0L : session.userId;
        final CloudStorageHelper storage = CloudStorageHelper.getInstance(account);
        CloudOperationGate.Operation ticket;
        Utilities.Callback2<Boolean, String> completion;
        volatile boolean includeApiKeysAtStart;
        volatile boolean apiKeysRevoked;
        volatile boolean autoSyncRevoked;
        boolean pointerDispatched;
        boolean pointerResultKnown;
        boolean uploadVerified;

        CloudOperation(Kind kind) { this.kind = kind; }

        boolean isUpload() {
            return kind == Kind.MANUAL_UPLOAD || kind == Kind.AUTO_UPLOAD;
        }

        boolean changesCloud() {
            return isUpload() || kind == Kind.DELETE;
        }

        boolean valid() {
            return mainProcess && user > 0 && account == UserConfig.selectedAccount && selection == selectionEpoch
                    && config.matchesAccountSession(session) && config.loginTime == login
                    && !app.exteraless.badges.ClientAccess.isDenied(account);
        }

        String key(String name) { return name + "_" + account + "_" + user + "_" + login; }
        boolean allowed(String name) { return valid() && preferences.getBoolean(key(name), false); }
    }

    private static final class Manifest {
        final String id, sha256;
        final int count, length;
        final long timestamp;

        Manifest(String id, int count, int length, String sha256, long timestamp) {
            this.id = id;
            this.count = count;
            this.length = length;
            this.sha256 = sha256;
            this.timestamp = timestamp;
        }

        String prefix() { return GENERATION_PREFIX + id + "_"; }

        String wire() {
            return "2:" + id + ":" + count + ":" + length + ":" + SETTINGS_ENCODING_GZIP_BASE64_V1
                    + ":" + sha256 + ":" + timestamp;
        }

        static Manifest parse(String value) {
            if (value == null || value.length() > 160) return null;
            String[] fields = value.split(":", -1);
            if (fields.length != 7 || !"2".equals(fields[0]) || !ID.matcher(fields[1]).matches()
                    || !SETTINGS_ENCODING_GZIP_BASE64_V1.equals(fields[4]) || !HASH.matcher(fields[5]).matches()) return null;
            long count = positiveLong(fields[2]), length = positiveLong(fields[3]), timestamp = positiveLong(fields[6]);
            if (length <= 0 || length > MAX_CLOUD_PAYLOAD_CHARS || length % 4 != 0
                    || count != chunkCount((int) length) || timestamp <= 0) return null;
            return new Manifest(fields[1], (int) count, (int) length, fields[5], timestamp);
        }
    }

    private static long positiveLong(String value) {
        if (value == null || value.isEmpty() || value.length() > 19 || value.charAt(0) == '0') return -1;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9') return -1;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static int legacyCount(Map<String, String> values) {
        if (values == null) return -1;
        long count = positiveLong(values.get(SETTINGS_CHUNKS_COUNT_KEY));
        return count > 0 && count <= MAX_CLOUD_CHUNKS ? (int) count : -1;
    }

    private static boolean validLegacyEncoding(String encoding) {
        return encoding == null || SETTINGS_ENCODING_GZIP_BASE64_V1.equals(encoding);
    }

    private static int chunkCount(int length) {
        return (length + MAX_CHUNK_CHARS - 1) / MAX_CHUNK_CHARS;
    }

    private static String generationId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static boolean deleted(String value) {
        return value != null && value.length() == DELETED_PREFIX.length() + 32
                && value.startsWith(DELETED_PREFIX) && ID.matcher(value.substring(DELETED_PREFIX.length())).matches();
    }

    private static String digest(String value) {
        final byte[] bytes;
        try {
            bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte b : bytes) {
            hex.append(Character.forDigit((b & 0xFF) >>> 4, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }

    // These are exact local authorship receipts, not an inventory of remote writers.
    // PUBLISHING is deliberately not garbage-collectable until its pointer is observed.
    private enum ReceiptState { WRITING, PUBLISHING, CONFIRMED }

    private static final class AuthoredReceipt {
        final Manifest manifest;
        final ReceiptState state;

        AuthoredReceipt(Manifest manifest, ReceiptState state) {
            this.manifest = manifest;
            this.state = state;
        }
    }

    private String receiptKey(CloudOperation operation) {
        return "authored_receipts_" + operation.user;
    }

    private Map<String, AuthoredReceipt> readReceipts(CloudOperation operation) {
        Map<String, AuthoredReceipt> receipts = new LinkedHashMap<>();
        String stored = preferences.getString(receiptKey(operation), "");
        if (stored.isEmpty()) return receipts;
        if (stored.length() > MAX_GENERATIONS * 176) return null;
        String[] lines = stored.split("\n", -1);
        if (lines.length > MAX_GENERATIONS) return null;
        for (String line : lines) {
            int separator = line.indexOf('|');
            if (separator <= 0) return null;
            Manifest manifest = Manifest.parse(line.substring(separator + 1));
            if (manifest == null || receipts.containsKey(manifest.id)) return null;
            try {
                ReceiptState state = ReceiptState.valueOf(line.substring(0, separator));
                receipts.put(manifest.id, new AuthoredReceipt(manifest, state));
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
        return receipts;
    }

    private boolean saveReceipts(CloudOperation operation, Map<String, AuthoredReceipt> receipts) {
        if (!operation.valid() || receipts.size() > MAX_GENERATIONS) return false;
        StringBuilder stored = new StringBuilder();
        for (AuthoredReceipt receipt : receipts.values()) {
            if (stored.length() > 0) stored.append('\n');
            stored.append(receipt.state.name()).append('|').append(receipt.manifest.wire());
        }
        // apply() is not enough: a write may reach the cloud before a queued disk save survives process death.
        String key = receiptKey(operation);
        String previous = preferences.getString(key, "");
        if (preferences.edit().putString(key, stored.toString()).commit()) return true;
        // A failed commit still changed SharedPreferences in memory. Restore the last receipt state:
        // in particular, a failed WRITING -> PUBLISHING save never dispatched the pointer at all.
        preferences.edit().putString(key, previous).commit();
        return false;
    }

    private boolean observeReceipt(CloudOperation operation, Map<String, AuthoredReceipt> receipts, Manifest current) {
        if (current == null) return true;
        AuthoredReceipt receipt = receipts.get(current.id);
        if (receipt == null || receipt.state == ReceiptState.CONFIRMED) return true;
        if (!current.wire().equals(receipt.manifest.wire())) return true;
        receipts.put(current.id, new AuthoredReceipt(receipt.manifest, ReceiptState.CONFIRMED));
        return saveReceipts(operation, receipts);
    }

    private boolean containsAuthoredKey(String key, Map<String, AuthoredReceipt> receipts, boolean allowUnconfirmed) {
        Matcher match = GENERATION_KEY.matcher(key);
        if (!match.matches()) return false;
        AuthoredReceipt receipt = receipts.get(match.group(1));
        return receipt != null && (allowUnconfirmed || receipt.state != ReceiptState.PUBLISHING)
                && generationKeyIn(key, receipt.manifest);
    }

    private boolean forgetAbsent(CloudOperation operation, Map<String, AuthoredReceipt> receipts,
                                 Set<String> eligible, String[] keys) {
        Set<String> absent = new HashSet<>(eligible);
        for (String key : keys) {
            Matcher match = GENERATION_KEY.matcher(key);
            if (match.matches() && containsAuthoredKey(key, receipts, true)) absent.remove(match.group(1));
        }
        if (absent.isEmpty()) return true;
        for (String id : absent) receipts.remove(id);
        return saveReceipts(operation, receipts);
    }

    private void reclaimAuthored(CloudOperation operation, String pointer, Map<String, AuthoredReceipt> receipts,
                                 String[] keys, Utilities.Callback2<String[], String> callback) {
        Manifest current = Manifest.parse(pointer);
        // An invalid pointer may refer to a real generation. Don't collect anything on that evidence.
        if (pointer != null && current == null && !deleted(pointer)) { callback.run(keys, null); return; }
        if (!observeReceipt(operation, receipts, current)) { callback.run(null, RECEIPT_FAILURE); return; }
        Set<String> eligible = new HashSet<>();
        for (AuthoredReceipt receipt : receipts.values()) {
            if (receipt.state != ReceiptState.PUBLISHING && (current == null || !current.id.equals(receipt.manifest.id))) {
                eligible.add(receipt.manifest.id);
            }
        }
        ArrayList<String> remove = new ArrayList<>();
        for (String key : keys) {
            Matcher match = GENERATION_KEY.matcher(key);
            if (match.matches() && eligible.contains(match.group(1)) && containsAuthoredKey(key, receipts, false)) {
                remove.add(key);
            }
        }
        if (remove.isEmpty()) {
            if (!forgetAbsent(operation, receipts, eligible, keys)) callback.run(null, RECEIPT_FAILURE);
            else callback.run(keys, null);
            return;
        }
        // All local operations share the request gate; no eligible generation has a local writer here.
        // Confirm the pointer again before deleting. Other supported writers never republish an old generation.
        readItem(operation, MANIFEST_KEY, (latest, error) -> {
            if (error != null || !Objects.equals(pointer, latest)) {
                callback.run(null, error == null ? "CLOUD_BACKUP_CHANGED" : error);
                return;
            }
            removeKeys(operation, remove, 0, (success, deleteError) -> {
                if (!success) { callback.run(null, deleteError); return; }
                readKeys(operation, (remaining, readError) -> {
                    if (readError != null) { callback.run(null, readError); return; }
                    if (!forgetAbsent(operation, receipts, eligible, remaining)) callback.run(null, RECEIPT_FAILURE);
                    else callback.run(remaining, null);
                });
            });
        });
    }

    private void startOperation(CloudOperation operation, Utilities.Callback2<Boolean, String> callback) {
        if (!operation.valid()) {
            callback.run(false, "ACCOUNT_CHANGED");
            return;
        }
        if (operation.kind == Kind.RESTORE || operation.kind == Kind.DELETE) clearPendingAutoSync();

        if (gate.isBusy()) {
            callback.run(false, getString(gate.isUncertain()
                    ? R.string.CloudConfigOperationUnknown : R.string.CloudConfigOperationBusy));
            return;
        }
        if ((operation.kind == Kind.RESTORE || operation.kind == Kind.AUTO_UPLOAD) && suspectUsers.contains(operation.user)) {
            callback.run(false, getString(R.string.CloudConfigRepairRequired));
            return;
        }
        if (operation.kind == Kind.MANUAL_UPLOAD) clearPendingAutoSync();
        operation.ticket = gate.begin(operation.user);
        if (operation.ticket == null) {
            callback.run(false, getString(R.string.CloudConfigOperationBusy));
            return;
        }
        operation.includeApiKeysAtStart = operation.allowed("include_api_keys");
        activeOperation = operation;
        operation.completion = callback;
        if (operation.changesCloud()) {
            cloudDateEpoch++;
            // Preparation/read-only preflight cannot invalidate the previous known remote date.
            // While the operation owns the lane, the getter still returns UNKNOWN.
            notifyCloudStatusChanged();
        }
        Utilities.Callback2<Boolean, String> finish = (success, error) -> finishOperation(operation, success, error);
        switch (operation.kind) {
            case MANUAL_UPLOAD:
            case AUTO_UPLOAD:
                syncToCloudInternal(operation, finish);
                break;
            case RESTORE:
                restoreFromCloudInternal(operation, finish);
                break;
            case DELETE:
                deleteCloudBackupInternal(operation, finish);
                break;
            default:
                finish.run(false, "INVALID_OPERATION");
        }
    }

    private void detachCompletion(CloudOperation operation, boolean success, String error) {
        // Drop the UI callback before externally visible completion, including uncertain writes.
        Utilities.Callback2<Boolean, String> completion = operation.completion;
        operation.completion = null;
        try {
            if (completion != null) completion.run(success, error);
        } catch (RuntimeException callbackError) {
            FileLog.e(callbackError);
        } finally {
            schedulePendingAutoSync();
        }
    }

    private void releaseOperation(CloudOperation operation) {
        if (activeOperation != operation) return;
        activeOperation = null;
        if (operation.changesCloud()) {
            cloudDateEpoch++;
            notifyCloudStatusChanged();
        }
    }

    private void finishOperation(CloudOperation operation, boolean success, String error) {
        if (!gate.finish(operation.ticket)) return;
        if (!operation.valid()) {
            success = false;
            error = ACCOUNT_CHANGED;
        }
        if (operation.pointerDispatched && !operation.pointerResultKnown) {
            clearPendingAutoSync();
            if (operation.valid()) error = getString(R.string.CloudConfigRepairRequired);
        }
        releaseOperation(operation);
        detachCompletion(operation, success, error);
    }

    private void uncertainOperation(CloudOperation operation) {
        clearPendingAutoSync();
        notifyCloudStatusChanged();
        // Keep the physical write lane, but no longer keep the screen or the old callback blocked.
        boolean uploaded = operation.uploadVerified && operation.valid();
        detachCompletion(operation, uploaded, uploaded ? null : getString(R.string.CloudConfigOperationUnknown));
    }

    /** Immutable generations let us stop sending chunks on consent revocation without damaging an old backup. */
    private String uploadRefusal(CloudOperation operation) {
        if (operation.kind == Kind.AUTO_UPLOAD && (!operation.allowed("auto_sync") || operation.autoSyncRevoked)) {
            return "AUTO_SYNC_DISABLED";
        }
        if (operation.includeApiKeysAtStart && (!operation.allowed("include_api_keys") || operation.apiKeysRevoked)) {
            return getString(R.string.CloudConfigApiKeysChanged);
        }
        return null;
    }

    @FunctionalInterface
    private interface GuardedDispatch<T> {
        void run(BooleanSupplier dispatch, CloudStorageHelper.GuardedCallback<T> callback);
    }

    private final class RequestStep<T> {
        private final CloudOperation operation;
        private final CloudOperationGate.Step step;
        private final boolean pointerMutation;
        private final boolean requiresConsent;
        private boolean localPayload;
        private boolean provisionalPointer;
        private boolean priorPointerSuspect;
        private volatile boolean retired;
        private Runnable cancelLocalWork;
        private String preDispatchError;
        private Utilities.Callback2<T, String> continuation;

        RequestStep(CloudOperation operation, CloudOperationGate.Step step, boolean pointerMutation, boolean requiresConsent,
                Utilities.Callback2<T, String> continuation) {
            this.operation = operation;
            this.step = step;
            this.pointerMutation = pointerMutation;
            this.requiresConsent = requiresConsent;
            this.continuation = continuation;
        }

        boolean dispatch() {
            if (!operation.valid()) return false;
            if (requiresConsent) {
                preDispatchError = uploadRefusal(operation);
                if (preDispatchError != null) return false;
            }
            if (!gate.dispatch(step)) return false;
            if (pointerMutation) {
                operation.pointerDispatched = true;
                operation.pointerResultKnown = false;
                provisionalPointer = true;
                priorPointerSuspect = !suspectUsers.add(operation.user);
            }
            return true;
        }

        /** Read-only handoff check; may run on either of the transport threads. */
        boolean stillAllowed() {
            if (retired || operation.selection != selectionEpoch || operation.account != UserConfig.selectedAccount) return false;
            if (!requiresConsent) return true;
            return (operation.kind != Kind.AUTO_UPLOAD || !operation.autoSyncRevoked
                        && preferences.getBoolean(operation.key("auto_sync"), false))
                    && (!operation.includeApiKeysAtStart || !operation.apiKeysRevoked
                        && preferences.getBoolean(operation.key("include_api_keys"), false));
        }

        private final Runnable watchdog = this::expire;

        private void expire() {
            CloudOperationGate.Result result = gate.timeout(step);
            if (result == CloudOperationGate.Result.STALE) return;
            retired = true;
            continuation = null;
            Runnable cancel = cancelLocalWork;
            cancelLocalWork = null;
            if (cancel != null) {
                // Running CPU work may finish, but its result will no longer be delivered.
                try { cancel.run(); } catch (RuntimeException ignored) {}
            }
            if (result == CloudOperationGate.Result.UNKNOWN) {
                uncertainOperation(operation);
            } else if (result == CloudOperationGate.Result.TIMEOUT) {
                releaseOperation(operation);
                boolean suspect = suspectUsers.contains(operation.user);
                if (suspect) clearPendingAutoSync();
                String refused = operation.valid() && requiresConsent ? uploadRefusal(operation) : null;
                if (operation.uploadVerified && operation.valid()) {
                    detachCompletion(operation, true, null);
                } else if (refused != null) {
                    detachCompletion(operation, false, refused);
                } else {
                    detachCompletion(operation, false, getString(localPayload
                            ? R.string.CloudConfigProcessingTimeout
                            : suspect ? R.string.CloudConfigRepairRequired : R.string.CloudConfigOperationTimeout));
                }
            }
        }

        void receive(T value, String error, boolean positiveAck) {
            receive(value, error, positiveAck, false);
        }

        void receive(T value, String error, boolean positiveAck, boolean definitelyUnsent) {
            onMain(() -> {
                // Retire the matching physical step FIRST, even if its account is now invalid.
                CloudOperationGate.Result result = definitelyUnsent ? gate.definitelyUnsent(step) : gate.reply(step, positiveAck);
                if (result == CloudOperationGate.Result.STALE) return;
                retired = true;
                if (definitelyUnsent && provisionalPointer) {
                    operation.pointerDispatched = false;
                    if (!priorPointerSuspect) suspectUsers.remove(operation.user);
                }
                handler.removeCallbacks(watchdog);
                cancelLocalWork = null;
                Utilities.Callback2<T, String> next = continuation;
                continuation = null;
                if (result == CloudOperationGate.Result.UNKNOWN) {
                    uncertainOperation(operation);
                } else if (result == CloudOperationGate.Result.LATE) {
                    releaseOperation(operation);
                    clearPendingAutoSync();
                    // A late ACK resolves transport ownership only, not the interrupted backup.
                } else if (result == CloudOperationGate.Result.CONTINUE) {
                    if (!operation.valid()) {
                        finishOperation(operation, false, "ACCOUNT_CHANGED");
                    } else if (preDispatchError != null) {
                        finishOperation(operation, false, preDispatchError);
                    } else if (next != null) {
                        try {
                            String refusal = definitelyUnsent && requiresConsent ? uploadRefusal(operation) : null;
                            next.run(value, refusal == null ? error : refusal);
                        } catch (RuntimeException continuationError) {
                            finishOperation(operation, false, getString(R.string.CloudConfigProcessingFailed));
                        }
                    }
                }
            });
        }
    }

    private <T> void request(CloudOperation operation, boolean mutating,
            GuardedDispatch<T> transport, Utilities.Callback2<T, String> continuation) {
        request(operation, mutating, false, false, REQUEST_TIMEOUT_MS, transport, continuation);
    }

    private <T> void request(CloudOperation operation, boolean mutating, boolean pointerMutation,
            boolean requiresConsent, long timeoutMs,
            GuardedDispatch<T> transport, Utilities.Callback2<T, String> continuation) {
        if (!operation.valid()) {
            finishOperation(operation, false, "ACCOUNT_CHANGED");
            return;
        }
        CloudOperationGate.Step step = gate.arm(operation.ticket, mutating);
        if (step == null) return;
        RequestStep<T> request = new RequestStep<>(operation, step, pointerMutation, requiresConsent, continuation);
        // Arm before invoking transport; account validation and bot lookup can return synchronously.
        handler.postDelayed(request.watchdog, timeoutMs);
        try {
            transport.run(request::dispatch, new CloudStorageHelper.GuardedCallback<T>() {
                @Override public void run(T value, String error, boolean positiveAck) {
                    request.receive(value, error, positiveAck);
                }

                @Override public void definitelyUnsent(String error) {
                    request.receive(null, error, false, true);
                }

                @Override public boolean stillAllowed() {
                    return request.stillAllowed();
                }
            });
        } catch (RuntimeException dispatchError) {
            request.receive(null, "DISPATCH_ERROR", false);
        }
    }

    /** Run only the local, non-mutating payload stage on a bounded worker. The
     * request step/operation gate, watchdog and all continuations stay on main. */
    private <T> void requestPayload(CloudOperation operation, Callable<T> work,
            Utilities.Callback2<T, String> continuation) {
        if (!operation.valid()) {
            finishOperation(operation, false, "ACCOUNT_CHANGED");
            return;
        }
        CloudOperationGate.Step step = gate.arm(operation.ticket, false);
        if (step == null) return;
        RequestStep<T> request = new RequestStep<>(operation, step, false, false, continuation);
        request.localPayload = true;
        final long deadline = SystemClock.elapsedRealtime() + REQUEST_TIMEOUT_MS;
        handler.postDelayed(request.watchdog, REQUEST_TIMEOUT_MS);
        if (!request.dispatch()) {
            request.receive(null, "ACCOUNT_CHANGED", false);
            return;
        }
        try {
            request.cancelLocalWork = payloadWorker.submit(work, (value, failure) ->
                    handler.post(() -> {
                        if (SystemClock.elapsedRealtime() >= deadline) {
                            handler.removeCallbacks(request.watchdog);
                            request.expire();
                            return;
                        }
                        // Never expose or log parser/codec exceptions: they may quote secret settings.
                        String error = failure == null ? null
                                : failure instanceof java.io.IOException && "BACKUP_TOO_LARGE".equals(failure.getMessage())
                                        ? "BACKUP_TOO_LARGE" : getString(R.string.CloudConfigProcessingFailed);
                        request.receive(value, error, false);
                    }));
        } catch (RejectedExecutionException busy) {
            request.receive(null, getString(R.string.CloudConfigProcessingBusy), false);
        } catch (RuntimeException | Error failure) {
            request.receive(null, getString(R.string.CloudConfigProcessingFailed), false);
        }
    }

    private void syncToCloud(Utilities.Callback2<Boolean, String> callback) {
        syncToCloud(new CloudOperation(Kind.MANUAL_UPLOAD), callback);
    }

    private void syncToCloud(CloudOperation operation, Utilities.Callback2<Boolean, String> callback) {
        onMain(() -> startOperation(operation, callback));
    }

    private void readItem(CloudOperation operation, String key, Utilities.Callback2<String, String> callback) {
        this.<String>request(operation, false, (dispatch, result) ->
                operation.storage.getItem(key, operation.session, dispatch, result), callback);
    }

    private void readItems(CloudOperation operation, String[] keys,
                           Utilities.Callback2<HashMap<String, String>, String> callback) {
        this.<HashMap<String, String>>request(operation, false, (dispatch, result) ->
                operation.storage.getItems(keys, operation.session, dispatch, result), callback);
    }

    private void readKeys(CloudOperation operation, Utilities.Callback2<String[], String> callback) {
        this.<String[]>request(operation, false, (dispatch, result) ->
                operation.storage.getKeys(operation.session, dispatch, result), callback);
    }

    private void writeItem(CloudOperation operation, String key, String value, boolean requiresConsent,
                           Utilities.Callback2<String, String> callback) {
        this.<String>request(operation, true, MANIFEST_KEY.equals(key), requiresConsent, REQUEST_TIMEOUT_MS,
                (dispatch, result) -> operation.storage.setItem(key, value, operation.session, dispatch, result), callback);
    }

    private void deleteItems(CloudOperation operation, String[] keys, Utilities.Callback2<String, String> callback) {
        this.<String>request(operation, true, (dispatch, result) ->
                operation.storage.removeItems(keys, operation.session, dispatch, result), callback);
    }

    private static String[] legacyMetadataKeys() {
        return new String[]{SETTINGS_UPDATED_AT_KEY, SETTINGS_CHUNKS_COUNT_KEY, SETTINGS_ENCODING_KEY};
    }

    private record PreparedBackup(Manifest manifest, String payload) {}

    private void syncToCloudInternal(CloudOperation operation, Utilities.Callback2<Boolean, String> done) {
        final SettingsBackupHelper.CloudBackupSnapshot snapshot;
        try {
            // Capture filtered preferences at admission, rather than when a queued worker starts.
            snapshot = SettingsBackupHelper.captureCloudBackup(operation.includeApiKeysAtStart);
        } catch (RuntimeException | Error failure) {
            done.run(false, getString(R.string.CloudConfigProcessingFailed));
            return;
        }
        this.<PreparedBackup>requestPayload(operation, () -> {
            String payload = prepareCloudPayload(snapshot);
            return new PreparedBackup(new Manifest(generationId(), chunkCount(payload.length()), payload.length(),
                    digest(payload), System.currentTimeMillis()), payload);
        }, (backup, error) -> {
            if (error != null) { done.run(false, error); return; }
            String refused = uploadRefusal(operation);
            if (refused != null) { done.run(false, refused); return; }
            uploadPrepared(operation, backup, done);
        });
    }

    private void uploadPrepared(CloudOperation operation, PreparedBackup backup, Utilities.Callback2<Boolean, String> done) {
        Manifest next = backup.manifest;
        readItem(operation, MANIFEST_KEY, (previous, error) -> {
            if (error != null) { done.run(false, error); return; }
            if (operation.kind == Kind.AUTO_UPLOAD && previous != null && Manifest.parse(previous) == null && !deleted(previous)) {
                done.run(false, CORRUPT_BACKUP);
                return;
            }
            Map<String, AuthoredReceipt> receipts = readReceipts(operation);
            if (receipts == null) { done.run(false, RECEIPT_FAILURE); return; }
            readKeys(operation, (keys, keysError) -> {
                if (keysError != null) { done.run(false, keysError); return; }
                String refused = uploadRefusal(operation);
                if (refused != null) { done.run(false, refused); return; }
                reclaimAuthored(operation, previous, receipts, keys, (remaining, reclaimError) -> {
                    if (reclaimError != null) { done.run(false, reclaimError); return; }
                    String stillRefused = uploadRefusal(operation);
                    if (stillRefused != null) { done.run(false, stillRefused); return; }
                    if (receipts.size() >= MAX_GENERATIONS || receipts.containsKey(next.id) || !fitsQuota(remaining, next)) {
                        done.run(false, STORAGE_LIMIT);
                        return;
                    }
                    receipts.put(next.id, new AuthoredReceipt(next, ReceiptState.WRITING));
                    if (!saveReceipts(operation, receipts)) { done.run(false, RECEIPT_FAILURE); return; }
                    syncChunk(operation, previous, next, receipts, backup.payload, 0, done);
                });
            });
        });
    }

    private static String prepareCloudPayload(SettingsBackupHelper.CloudBackupSnapshot snapshot) throws Exception {
        String settingsJson = SettingsBackupHelper.serializeCloudBackup(snapshot);
        // The codec checks the exact UTF-8 byte limit before allocating/compressing.
        String payload = gzipBase64Encode(settingsJson);
        if (payload.isEmpty() || payload.length() > MAX_CLOUD_PAYLOAD_CHARS) {
            throw new java.io.IOException("BACKUP_TOO_LARGE");
        }
        return payload;
    }

    private static boolean fitsQuota(String[] keys, Manifest next) {
        Set<String> generations = new HashSet<>();
        int count = 0;
        for (String key : keys) {
            if (!key.startsWith(GENERATION_PREFIX)) continue;
            count++;
            Matcher match = GENERATION_KEY.matcher(key);
            if (!match.matches()) continue;
            String id = match.group(1);
            if (next.id.equals(id)) return false;
            generations.add(id);
        }
        return count <= MAX_GENERATION_KEYS - next.count && generations.size() < MAX_GENERATIONS;
    }

    private void syncChunk(CloudOperation operation, String previous, Manifest next, Map<String, AuthoredReceipt> receipts,
                           String payload, int index, Utilities.Callback2<Boolean, String> done) {
        String refused = uploadRefusal(operation);
        if (refused != null) { abandonUpload(operation, next, index, refused, done); return; }
        if (index >= next.count) {
            // Validate acknowledged chunks before touching the only pointer a reader trusts.
            fetchChunksFromCloud(operation, next, next.count, 0, new StringBuilder(),
                    SystemClock.elapsedRealtime() + VERIFY_TIMEOUT_MS, (stored, error) -> {
                if (error != null || !payload.equals(stored)) {
                    abandonUpload(operation, next, next.count, error == null ? CORRUPT_BACKUP : error, done);
                } else {
                    finishCloudUpload(operation, previous, next, receipts, done);
                }
            });
            return;
        }
        int start = index * MAX_CHUNK_CHARS;
        String chunk = payload.substring(start, Math.min(start + MAX_CHUNK_CHARS, next.length));
        writeItem(operation, next.prefix() + index, chunk, true, (result, error) -> {
            if (error != null) abandonUpload(operation, next, index + 1, error, done);
            else syncChunk(operation, previous, next, receipts, payload, index + 1, done);
        });
    }

    private void abandonUpload(CloudOperation operation, Manifest next, int count, String error,
                               Utilities.Callback2<Boolean, String> done) {
        // Never call after the pointer write has been attempted: a transport failure can hide a committed write.
        if (!operation.valid() || count == 0) { done.run(false, error); return; }
        removeKeys(operation, generationKeys(next, count), 0, (success, ignored) -> done.run(false, error));
    }

    private void finishCloudUpload(CloudOperation operation, String previous, Manifest next, Map<String, AuthoredReceipt> receipts,
                                   Utilities.Callback2<Boolean, String> done) {
        readItem(operation, MANIFEST_KEY, (latest, error) -> {
            String refused = uploadRefusal(operation);
            if (error != null || !Objects.equals(previous, latest) || refused != null) {
                abandonUpload(operation, next, next.count,
                        refused != null ? refused : error == null ? "CLOUD_BACKUP_CHANGED" : error, done);
                return;
            }
            receipts.put(next.id, new AuthoredReceipt(next, ReceiptState.PUBLISHING));
            if (!saveReceipts(operation, receipts)) { done.run(false, RECEIPT_FAILURE); return; }
            writeItem(operation, MANIFEST_KEY, next.wire(), true, (result, writeError) -> {
                if (writeError != null) { done.run(false, writeError); return; }
                readItem(operation, MANIFEST_KEY, (current, readError) -> {
                    if (readError != null) { done.run(false, readError); return; }
                    pointerResultKnown(operation);
                    if (!next.wire().equals(current)) {
                        CloudBackupState state = current != null && !deleted(current) && Manifest.parse(current) == null
                                ? CloudBackupState.INVALID : CloudBackupState.UNAVAILABLE;
                        cacheStatus(operation, state, -1);
                        done.run(false, "CLOUD_BACKUP_CHANGED");
                        return;
                    }
                    rememberCloudStatus(operation, CloudBackupState.AVAILABLE, next.timestamp);
                    preferences.edit().putLong(operation.key("updated_at"), next.timestamp).apply();
                    if (!observeReceipt(operation, receipts, next)) { done.run(false, RECEIPT_FAILURE); return; }
                    operation.uploadVerified = true;
                    readKeys(operation, (keys, keysError) -> {
                        if (keysError != null) { done.run(true, null); return; }
                        // A cleanup error does not invalidate the newly verified backup; keep durable receipts.
                        reclaimAuthored(operation, current, receipts, keys, (remaining, ignored) -> done.run(true, null));
                    });
                });
            });
        });
    }

    private void pointerResultKnown(CloudOperation operation) {
        operation.pointerResultKnown = true;
        suspectUsers.remove(operation.user);
    }

    private void rememberCloudStatus(CloudOperation operation, CloudBackupState state, long date) {
        cloudDateEpoch++;
        cacheStatus(operation, state, date);
    }

    private void restoreFromCloud(Utilities.Callback2<Boolean, String> callback) {
        CloudOperation operation = new CloudOperation(Kind.RESTORE);
        onMain(() -> startOperation(operation, callback));
    }

    private void restoreFromCloudInternal(CloudOperation operation, Utilities.Callback2<Boolean, String> done) {
        readItem(operation, MANIFEST_KEY, (pointer, error) -> {
            if (error != null) { done.run(false, error); return; }
            if (pointer == null) { restoreLegacy(operation, done); return; }
            if (deleted(pointer)) { done.run(false, null); return; }
            Manifest manifest = Manifest.parse(pointer);
            if (manifest == null) { done.run(false, CORRUPT_BACKUP); return; }
            fetchChunksFromCloud(operation, manifest, manifest.count, 0, new StringBuilder(), 0L, (payload, chunksError) -> {
                if (chunksError != null) {
                    if (CORRUPT_BACKUP.equals(chunksError)) rememberCloudStatus(operation, CloudBackupState.INVALID, -1);
                    done.run(false, chunksError);
                    return;
                }
                restoreIfCurrent(operation, pointer, manifest, null, payload, SETTINGS_ENCODING_GZIP_BASE64_V1, done);
            });
        });
    }

    private void restoreLegacy(CloudOperation operation, Utilities.Callback2<Boolean, String> done) {
        readItems(operation, legacyMetadataKeys(), (legacy, error) -> {
            if (error != null) { done.run(false, error); return; }
            if (!legacy.containsKey(SETTINGS_CHUNKS_COUNT_KEY)) { done.run(false, null); return; }
            int count = legacyCount(legacy);
            String encoding = legacy.get(SETTINGS_ENCODING_KEY);
            if (count < 1 || !validLegacyEncoding(encoding)) {
                done.run(false, CORRUPT_BACKUP);
                return;
            }
            fetchChunksFromCloud(operation, null, count, 0, new StringBuilder(), 0L, (payload, chunksError) -> {
                if (chunksError != null) { done.run(false, chunksError); return; }
                restoreIfCurrent(operation, null, null, legacy, payload, encoding, done);
            });
        });
    }

    private void restoreIfCurrent(CloudOperation operation, String pointer, Manifest manifest,
                                  Map<String, String> legacy, String payload, String encoding,
                                  Utilities.Callback2<Boolean, String> done) {
        this.<JsonObject>requestPayload(operation, () -> {
            if (manifest != null && !manifest.sha256.equals(digest(payload))) return null;
            return decodeCloudPayload(payload, encoding, operation.includeApiKeysAtStart);
        }, (backup, decodeError) -> {
            if (decodeError != null || backup == null) {
                if (decodeError == null) rememberCloudStatus(operation, CloudBackupState.INVALID, -1);
                done.run(false, decodeError == null ? CORRUPT_BACKUP : decodeError);
                return;
            }
            // Recheck identity and remote version after the worker completes, before touching local settings.
            Utilities.Callback2<String, String> checkedPointer = (current, error) -> {
                if (error != null || !Objects.equals(pointer, current)) {
                    done.run(false, error == null ? "CLOUD_BACKUP_CHANGED" : error);
                    return;
                }
                clearPendingAutoSync();
                try {
                    SettingsBackupHelper.applyCloudSettings(backup,
                            operation.includeApiKeysAtStart && !operation.apiKeysRevoked && operation.allowed("include_api_keys"));
                    preferences.edit().putLong(operation.key("updated_at"), System.currentTimeMillis()).apply();
                    done.run(true, null);
                } catch (SettingsBackupHelper.CloudRestoreException failure) {
                    done.run(false, failure.rollbackIncomplete ? RESTORE_ROLLBACK_INCOMPLETE : RESTORE_APPLY_FAILED);
                } catch (SettingsBackupHelper.CloudNoSupportedSettingsException unsupported) {
                    done.run(false, getString(R.string.CloudConfigNoSupportedSettings));
                } catch (Exception invalid) {
                    done.run(false, CORRUPT_BACKUP);
                }
            };
            if (legacy != null) {
                readItems(operation, legacyMetadataKeys(), (latest, error) -> {
                    if (error != null || !legacy.equals(latest)) {
                        done.run(false, error == null ? "CLOUD_BACKUP_CHANGED" : error);
                    } else {
                        readItem(operation, MANIFEST_KEY, checkedPointer);
                    }
                });
            } else {
                readItem(operation, MANIFEST_KEY, checkedPointer);
            }
        });
    }

    private static JsonObject decodeCloudPayload(String payload, String encoding, boolean includeApiKeys) throws Exception {
        String json = SETTINGS_ENCODING_GZIP_BASE64_V1.equals(encoding) ? gzipBase64Decode(payload) : payload;
        if (!fitsUtf8(json, MAX_CLOUD_JSON_BYTES)) throw new java.io.IOException("BACKUP_TOO_LARGE");
        return SettingsBackupHelper.parseCloudSettings(json, includeApiKeys);
    }

    private void fetchChunksFromCloud(CloudOperation operation, Manifest manifest,
                                      int numChunks, int offset, StringBuilder payload, long verificationDeadline,
                                      Utilities.Callback2<String, String> done) {
        long timeoutMs = REQUEST_TIMEOUT_MS;
        if (verificationDeadline > 0) {
            timeoutMs = Math.min(timeoutMs, verificationDeadline - SystemClock.elapsedRealtime());
            if (timeoutMs <= 0) {
                done.run(null, getString(R.string.CloudConfigOperationTimeout));
                return;
            }
        }
        if (offset >= numChunks) { done.run(payload.toString(), null); return; }
        String prefix = manifest == null ? SETTINGS_CHUNK_KEY_PREFIX : manifest.prefix();
        int end = Math.min(offset + RESTORE_BATCH_SIZE, numChunks);
        String[] keys = new String[end - offset];
        for (int i = offset; i < end; i++) keys[i - offset] = prefix + i;
        this.<HashMap<String, String>>request(operation, false, false, false, timeoutMs,
                (dispatch, result) -> operation.storage.getItems(keys, operation.session, dispatch, result), (values, error) -> {
            if (error != null) { done.run(null, error); return; }
            for (int i = offset; i < end; i++) {
                String chunk = values.get(keys[i - offset]);
                int expected = manifest == null ? -1 : Math.min(MAX_CHUNK_CHARS, manifest.length - i * MAX_CHUNK_CHARS);
                if (chunk == null || chunk.isEmpty() || chunk.length() > MAX_CHUNK_CHARS
                        || payload.length() > MAX_CLOUD_PAYLOAD_CHARS - chunk.length()
                        || (expected != -1 && chunk.length() != expected)) {
                    done.run(null, CORRUPT_BACKUP);
                    return;
                }
                payload.append(chunk);
            }
            fetchChunksFromCloud(operation, manifest, numChunks, end, payload, verificationDeadline, done);
        });
    }

    private static boolean fitsUtf8(String input, int maxBytes) {
        // Every UTF-16 code unit requires at least one UTF-8 byte (including
        // replacement of an unpaired surrogate, as String.getBytes does).
        if (input.length() > maxBytes) return false;
        int remaining = maxBytes;
        int replacementBytes = StandardCharsets.UTF_8.newEncoder().replacement().length;
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            int bytes;
            if (ch <= 0x7f) {
                bytes = 1;
            } else if (ch <= 0x7ff) {
                bytes = 2;
            } else if (Character.isHighSurrogate(ch)) {
                if (i + 1 < input.length() && Character.isLowSurrogate(input.charAt(i + 1))) {
                    bytes = 4;
                    i++;
                } else {
                    bytes = replacementBytes;
                }
            } else if (Character.isLowSurrogate(ch)) {
                bytes = replacementBytes;
            } else {
                bytes = 3;
            }
            if (bytes > remaining) return false;
            remaining -= bytes;
        }
        return true;
    }

    private static String gzipBase64Encode(String input) throws Exception {
        if (!fitsUtf8(input, MAX_CLOUD_JSON_BYTES)) throw new java.io.IOException("BACKUP_TOO_LARGE");
        byte[] inputBytes = input.getBytes(StandardCharsets.UTF_8);
        // Keep the actual byte-size check as well, even with the pre-count.
        if (inputBytes.length > MAX_CLOUD_JSON_BYTES) throw new java.io.IOException("BACKUP_TOO_LARGE");

        // NO_WRAP Base64 has exactly four characters per three compressed
        // bytes, including padding. Bound the gzip output before encoding it
        // (header/trailer included), not after allocating excess Base64.
        int maxCompressedBytes = MAX_CLOUD_PAYLOAD_CHARS / 4 * 3;
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        java.io.OutputStream bounded = new java.io.OutputStream() {
            @Override
            public void write(int value) throws java.io.IOException {
                if (baos.size() >= maxCompressedBytes) throw new java.io.IOException("BACKUP_TOO_LARGE");
                baos.write(value);
            }

            @Override
            public void write(byte[] buffer, int offset, int length) throws java.io.IOException {
                if (length > maxCompressedBytes - baos.size()) throw new java.io.IOException("BACKUP_TOO_LARGE");
                baos.write(buffer, offset, length);
            }
        };
        try (GZIPOutputStream gzip = new GZIPOutputStream(bounded)) {
            gzip.write(inputBytes);
        }
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
    }

    @SuppressWarnings("StringOperationCanBeSimplified") // Charset overload requires API 33
    private static String gzipBase64Decode(String input) throws Exception {
        if (input.length() > MAX_CLOUD_PAYLOAD_CHARS) throw new java.io.IOException("BACKUP_TOO_LARGE");
        byte[] compressed = Base64.decode(input, Base64.DEFAULT);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = gzip.read(buffer)) != -1) {
                if (baos.size() > MAX_CLOUD_JSON_BYTES - read) throw new java.io.IOException("BACKUP_TOO_LARGE");
                baos.write(buffer, 0, read);
            }
        }
        // Decode the accumulated bytes directly without allocating another
        // complete decompressed byte array.
        return baos.toString(StandardCharsets.UTF_8.name());
    }

    private static ArrayList<String> generationKeys(Manifest manifest, int count) {
        ArrayList<String> keys = new ArrayList<>(count);
        String prefix = manifest.prefix();
        for (int i = 0; i < count; i++) keys.add(prefix + i);
        return keys;
    }

    private static boolean legacyKey(String key) {
        if (SETTINGS_CHUNKS_COUNT_KEY.equals(key) || SETTINGS_ENCODING_KEY.equals(key)
                || SETTINGS_UPDATED_AT_KEY.equals(key)) return true;
        Matcher match = LEGACY_KEY.matcher(key);
        return match.matches() && Integer.parseInt(match.group(1)) < MAX_CLOUD_CHUNKS;
    }

    private void removeKeys(CloudOperation operation, ArrayList<String> keys, int offset,
                            Utilities.Callback2<Boolean, String> done) {
        if (offset >= keys.size()) { done.run(true, null); return; }
        int end = Math.min(offset + RESTORE_BATCH_SIZE, keys.size());
        deleteItems(operation, keys.subList(offset, end).toArray(new String[0]), (res, error) -> {
            if (error != null) done.run(false, error);
            else removeKeys(operation, keys, end, done);
        });
    }

    private void deleteCloudBackup(Utilities.Callback2<Boolean, String> callback) {
        CloudOperation operation = new CloudOperation(Kind.DELETE);
        onMain(() -> startOperation(operation, callback));
    }

    private void deleteCloudBackupInternal(CloudOperation operation, Utilities.Callback2<Boolean, String> done) {
        readItem(operation, MANIFEST_KEY, (pointer, error) -> {
            if (error != null) { done.run(false, error); return; }
            Manifest active = Manifest.parse(pointer);
            Map<String, AuthoredReceipt> receipts = readReceipts(operation);
            if (receipts == null || !observeReceipt(operation, receipts, active)) { done.run(false, RECEIPT_FAILURE); return; }
            Manifest retry = deleted(pointer) && pointer.equals(preferences.getString(operation.key("delete_marker"), ""))
                    ? Manifest.parse(preferences.getString(operation.key("delete_manifest"), "")) : null;
            readKeys(operation, (keys, keysError) -> {
                if (keysError != null) { done.run(false, keysError); return; }
                ArrayList<String> remove = new ArrayList<>();
                boolean residual = receipts.values().stream().anyMatch(receipt -> receipt.state == ReceiptState.PUBLISHING);
                for (String key : keys) {
                    if (legacyKey(key) || generationKeyIn(key, active) || containsAuthoredKey(key, receipts, false) || generationKeyIn(key, retry)) {
                        remove.add(key);
                    } else if (key.startsWith(GENERATION_PREFIX)) {
                        // Other devices may still be uploading these immutable keys.
                        residual = true;
                    }
                }
                if (remove.isEmpty() && (pointer == null || deleted(pointer))) {
                    pointerResultKnown(operation);
                    rememberCloudStatus(operation, residual ? CloudBackupState.RESIDUAL : CloudBackupState.NONE, -1);
                    done.run(false, residual ? DELETE_INCOMPLETE : null);
                    return;
                }
                String tombstone = deleted(pointer) ? pointer : DELETED_PREFIX + generationId();
                // Save a retry receipt before sending, in case the pointer write lands but its reply never arrives.
                if (active != null) {
                    if (!preferences.edit().putString(operation.key("delete_marker"), tombstone)
                            .putString(operation.key("delete_manifest"), active.wire()).commit()) {
                        done.run(false, RECEIPT_FAILURE);
                        return;
                    }
                }
                Utilities.Callback2<String, String> verify = (ack, writeError) -> {
                    if (writeError != null) { done.run(false, writeError); return; }
                    readItem(operation, MANIFEST_KEY, (latest, readError) -> {
                        if (readError != null || !tombstone.equals(latest)) {
                            done.run(false, readError == null ? "CLOUD_BACKUP_CHANGED" : readError);
                            return;
                        }
                        pointerResultKnown(operation);
                        clearPendingAutoSync();
                        rememberCloudStatus(operation, CloudBackupState.RESIDUAL, -1);
                        removeKeys(operation, remove, 0, (success, deleteError) -> {
                            if (!success) { done.run(false, DELETE_INCOMPLETE); return; }
                            confirmDeletion(operation, tombstone, receipts, done);
                        });
                    });
                };
                // Do not remove the manifest key itself: that would reactivate any legacy backup.
                if (deleted(pointer)) verify.run(null, null);
                else readItem(operation, MANIFEST_KEY, (latest, latestError) -> {
                    if (latestError != null || !Objects.equals(pointer, latest)) {
                        done.run(false, latestError == null ? "CLOUD_BACKUP_CHANGED" : latestError);
                    } else {
                        writeItem(operation, MANIFEST_KEY, tombstone, false, verify);
                    }
                });
            });
        });
    }

    private static boolean generationKeyIn(String key, Manifest manifest) {
        if (manifest == null) return false;
        String prefix = manifest.prefix();
        if (!key.startsWith(prefix)) return false;
        String index = key.substring(prefix.length());
        return "0".equals(index) || (positiveLong(index) > 0 && positiveLong(index) < manifest.count);
    }

    private void confirmDeletion(CloudOperation operation, String tombstone, Map<String, AuthoredReceipt> receipts,
                                 Utilities.Callback2<Boolean, String> done) {
        readKeys(operation, (keys, error) -> {
            if (error != null) { done.run(false, DELETE_INCOMPLETE); return; }
            readItem(operation, MANIFEST_KEY, (current, readError) -> {
                if (readError != null || !tombstone.equals(current)) {
                    done.run(false, DELETE_INCOMPLETE);
                    return;
                }
                Set<String> eligible = new HashSet<>();
                for (AuthoredReceipt receipt : receipts.values()) {
                    if (receipt.state != ReceiptState.PUBLISHING) eligible.add(receipt.manifest.id);
                }
                if (!forgetAbsent(operation, receipts, eligible, keys) || !receipts.isEmpty()) {
                    done.run(false, DELETE_INCOMPLETE);
                    return;
                }
                for (String key : keys) {
                    if (legacyKey(key) || key.startsWith(GENERATION_PREFIX)) { done.run(false, DELETE_INCOMPLETE); return; }
                }
                preferences.edit().remove(operation.key("delete_manifest")).remove(operation.key("delete_marker")).apply();
                rememberCloudStatus(operation, CloudBackupState.NONE, -1);
                done.run(true, null);
            });
        });
    }

    private String formatSyncedDate() {
        return LocaleController.formatString(R.string.CloudConfigSyncDate,
                formatSyncDate(getLocalSyncedDate()), formatCloudBackupStatus());
    }

    private static final class InstanceHolder {
        private static final CloudSettingsHelper instance = new CloudSettingsHelper();
    }

    @SuppressLint("ViewConstructor")
    private static class MiniCheckBoxCell extends FrameLayout {

        private final TextView textView;
        private final TextView valueTextView;
        private final CheckBoxSquare checkBox;

        public MiniCheckBoxCell(Context context, int padding, Theme.ResourcesProvider resourcesProvider) {
            super(context);

            ScaleStateListAnimator.apply(this, .02f, 1.2f);

            setForeground(Theme.createRadSelectorDrawable(Theme.multAlpha(Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider), .10f), 16, 16));

            LinearLayout linearLayout = new LinearLayout(context);
            linearLayout.setOrientation(LinearLayout.VERTICAL);

            textView = new TextView(context);
            textView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            textView.setLines(1);
            textView.setMaxLines(1);
            textView.setSingleLine(true);
            textView.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            textView.setEllipsize(TextUtils.TruncateAt.END);
            linearLayout.addView(textView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            valueTextView = new TextView(context);
            valueTextView.setTextColor(Theme.getColor(Theme.key_dialogIcon, resourcesProvider));
            valueTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            valueTextView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            valueTextView.setEllipsize(TextUtils.TruncateAt.END);
            linearLayout.addView(valueTextView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 0));

            addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP, LocaleController.isRTL ? 22 + padding : padding, 4, LocaleController.isRTL ? padding : 22 + padding, 4));

            checkBox = new CheckBoxSquare(context, true, resourcesProvider);
            addView(checkBox, LayoutHelper.createFrame(18, 18, (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL, LocaleController.isRTL ? padding : 4, 0, LocaleController.isRTL ? 4 : padding, 0));
        }

        public void setTextAndValueAndCheck(String text, String value, boolean checked) {
            textView.setText(text);
            valueTextView.setText(value);
            checkBox.setChecked(checked, false);
        }

        public boolean isChecked() {
            return checkBox.isChecked();
        }

        public void setChecked(boolean checked) {
            checkBox.setChecked(checked, true);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.CheckBox");
            info.setCheckable(true);
            AccessibilityNodeInfoCompat.wrap(info).setChecked(checkBox.isChecked()
                    ? AccessibilityNodeInfoCompat.CHECKED_STATE_TRUE
                    : AccessibilityNodeInfoCompat.CHECKED_STATE_FALSE);
            StringBuilder sb = new StringBuilder();
            sb.append(textView.getText());
            if (!TextUtils.isEmpty(valueTextView.getText())) {
                sb.append('\n');
                sb.append(valueTextView.getText());
            }
            info.setContentDescription(sb);
        }
    }
}
