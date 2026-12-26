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
import android.text.TextUtils;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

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
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public class CloudSettingsHelper {
    public static final SharedPreferences.OnSharedPreferenceChangeListener listener = (preferences, key) -> CloudSettingsHelper.getInstance().doAutoSync();
    private static final SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("nekocloud", Context.MODE_PRIVATE);
    private final Map<String, CloudBackupStatus> cloudStatuses = new HashMap<>();

    public enum CloudBackupState { AVAILABLE, NONE, INVALID, RESIDUAL, UNAVAILABLE }

    private static final class CloudBackupStatus {
        final CloudBackupState state;
        final long date;

        CloudBackupStatus(CloudBackupState state, long date) {
            this.state = state;
            this.date = date;
        }
    }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final boolean mainProcess = isMainProcess();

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

    // Cloud settings entry points and storage callbacks run on the main thread.
    private CloudOperation activeOperation;
    private CloudOperation pendingAutoSync;
    private boolean restoringCloudSettings;
    private long selectionEpoch;
    private final long[] loginEpochs = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private long dateRequest;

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
        NotificationCenter.NotificationCenterDelegate onLogout = (id, account, args) -> loginEpochs[account]++;
        Runnable register = () -> {
            NotificationCenter.getGlobalInstance().addObserver((id, account, args) -> selectionEpoch++,
                    NotificationCenter.activeAccountChanged);
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                NotificationCenter.getInstance(account).addObserver(onLogout, NotificationCenter.appDidLogout);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) register.run();
        else handler.post(register);
    }

    private final Runnable cloudSyncRunnable = () -> {
        if (activeOperation != null) return; // Finish the active operation before using the pending edit.
        CloudOperation operation = pendingAutoSync;
        pendingAutoSync = null;
        if (operation == null || !operation.valid() || !operation.allowed("auto_sync")) return;
        syncToCloud(operation, true, (success, error) -> {
            if (!success && operation.valid()) {
                var global = BulletinFactory.global();
                if (error == null) {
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
        CloudOperation operation = new CloudOperation();
        if (!operation.valid()) { callback.run(-1L); return; }
        long request = ++dateRequest;
        operation.storage.getItem(operation::valid, MANIFEST_KEY, (pointer, error) -> {
            if (error != null) {
                finishDate(operation, request, CloudBackupState.UNAVAILABLE, -1, callback);
                return;
            }
            if (deleted(pointer)) {
                probeResidualData(operation, request, callback);
                return;
            }
            if (pointer != null) {
                Manifest current = Manifest.parse(pointer);
                finishDate(operation, request, current == null ? CloudBackupState.INVALID : CloudBackupState.AVAILABLE,
                        current == null ? -1 : current.timestamp, callback);
                return;
            }
            operation.storage.getItems(operation::valid, new String[]{SETTINGS_UPDATED_AT_KEY, SETTINGS_CHUNKS_COUNT_KEY, SETTINGS_ENCODING_KEY}, (legacy, legacyError) -> {
                if (legacyError != null) {
                    finishDate(operation, request, CloudBackupState.UNAVAILABLE, -1, callback);
                    return;
                }
                if (!legacy.containsKey(SETTINGS_CHUNKS_COUNT_KEY)) {
                    probeResidualData(operation, request, callback);
                    return;
                }
                CloudBackupState state = legacyCount(legacy) > 0 && validLegacyEncoding(legacy.get(SETTINGS_ENCODING_KEY))
                        ? CloudBackupState.AVAILABLE : CloudBackupState.INVALID;
                finishDate(operation, request, state, positiveLong(legacy.get(SETTINGS_UPDATED_AT_KEY)), callback);
            });
        });
    }

    private void probeResidualData(CloudOperation operation, long request, Utilities.Callback<Long> callback) {
        operation.storage.getKeys(operation::valid, (keys, error) -> {
            CloudBackupState state = error == null ? CloudBackupState.NONE : CloudBackupState.UNAVAILABLE;
            if (keys != null) {
                for (String key : keys) {
                    if (legacyKey(key) || key.startsWith(GENERATION_PREFIX)) {
                        state = CloudBackupState.RESIDUAL;
                        break;
                    }
                }
            }
            if (state == CloudBackupState.NONE) {
                Map<String, AuthoredReceipt> receipts = readReceipts(operation);
                if (receipts == null || receipts.values().stream().anyMatch(receipt -> receipt.state == ReceiptState.PUBLISHING)) {
                    state = CloudBackupState.RESIDUAL;
                }
            }
            finishDate(operation, request, state, -1, callback);
        });
    }

    private void finishDate(CloudOperation operation, long request, CloudBackupState state, long date, Utilities.Callback<Long> callback) {
        if (!operation.valid()) { callback.run(-1L); return; }
        if (request == dateRequest) cloudStatuses.put(operation.scope(), new CloudBackupStatus(state, date));
        callback.run(getCloudSyncedDate());
    }

    private CloudBackupStatus getCloudStatus() {
        CloudOperation operation = new CloudOperation();
        return operation.valid() ? cloudStatuses.get(operation.scope()) : null;
    }

    public CloudBackupState getCloudBackupState() {
        CloudBackupStatus status = getCloudStatus();
        return status == null ? CloudBackupState.UNAVAILABLE : status.state;
    }

    public long getLocalSyncedDate() {
        CloudOperation operation = new CloudOperation();
        return operation.valid() ? preferences.getLong(operation.key("updated_at"), -1L) : -1L;
    }

    public long getCloudSyncedDate() {
        CloudBackupStatus status = getCloudStatus();
        return status == null || status.state != CloudBackupState.AVAILABLE ? -1L : status.date;
    }

    public boolean isAutoSync() {
        return new CloudOperation().allowed("auto_sync");
    }

    public void setAutoSync(boolean value) {
        CloudOperation operation = new CloudOperation();
        if (!operation.valid()) return;
        if (!value) {
            pendingAutoSync = null;
            handler.removeCallbacks(cloudSyncRunnable);
        }
        preferences.edit().putBoolean(operation.key("auto_sync"), value).apply();
    }

    public boolean isIncludeApiKeys() {
        return new CloudOperation().allowed("include_api_keys");
    }

    public void setIncludeApiKeys(boolean value) {
        CloudOperation operation = new CloudOperation();
        if (operation.valid()) preferences.edit().putBoolean(operation.key("include_api_keys"), value).apply();
    }

    public static String formatSyncDate(long date) {
        return date > 0 ? formatDateUntil(date) : getString(R.string.CloudConfigSyncDateNever);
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
        if (parentFragment == null) {
            return;
        }

        Context context = parentFragment.getParentActivity();
        Theme.ResourcesProvider resourcesProvider = parentFragment.getResourceProvider();
        CloudOperation dialogAccount = new CloudOperation();
        if (!dialogAccount.valid()) return;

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

        fetchCloudSyncedDate(date -> {
            if (!dialogAccount.valid()) return;
            boolean hasCloudData = getCloudBackupState() == CloudBackupState.AVAILABLE;
            restoreButton.setEnabled(hasCloudData);
            restoreButton.setClickable(hasCloudData);
            syncedDate.setText(formatSyncedDate());
        });

        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(LinearLayout.VERTICAL);

        ButtonWithCounterView buttonTextView = new ButtonWithCounterView(context, true, resourcesProvider).setRound();
        buttonTextView.setText(getString(R.string.CloudConfigSync), false);
        linearLayout.addView(buttonTextView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 0, 16, 0));
        buttonTextView.setOnClickListener(view -> {
            if (!dialogAccount.valid()) return;
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            syncToCloud((success, error) -> {
                if (!dialogAccount.valid()) return;
                syncedDate.setText(formatSyncedDate());
                if (!success) {
                    if (error == null) {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigSyncFailed)).show();
                    } else {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigSyncFailed), error).show();
                    }
                }
                boolean hasCloudData = getCloudBackupState() == CloudBackupState.AVAILABLE;
                restoreButton.setEnabled(hasCloudData);
                restoreButton.setClickable(hasCloudData);
            });
        });

        linearLayout.addView(restoreButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 8, 16, 0));
        restoreButton.setOnClickListener(view -> {
            if (!restoreButton.isEnabled()) return;
            if (!dialogAccount.valid()) return;
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            restoreFromCloud((success, error) -> {
                if (!dialogAccount.valid()) return;
                syncedDate.setText(formatSyncedDate());
                if (!success) {
                    if (RESTORE_ROLLBACK_INCOMPLETE.equals(error)) {
                        new AlertDialog.Builder(context, resourcesProvider)
                                .setTitle(getString(R.string.CloudConfigRestoreFailed))
                                .setMessage(getString(R.string.OECloudRestoreRollbackIncomplete))
                                .setPositiveButton(getString(R.string.OK), null)
                                .show();
                    } else if (RESTORE_APPLY_FAILED.equals(error)) {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider)
                                .createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigRestoreFailed),
                                        getString(R.string.OECloudRestoreApplyFailed)).show();
                    } else if (error == null) {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigRestoreFailed)).show();
                    } else {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigRestoreFailed), error).show();
                    }
                } else {
                    AlertDialog restart = new AlertDialog(context, 0);
                    restart.setTitle(getString(R.string.NagramX));
                    restart.setMessage(getString(R.string.RestartAppToTakeEffect));
                    restart.setPositiveButton(getString(R.string.OK), (__, ___) -> AppRestartHelper.triggerRebirth(context, new Intent(context, LaunchActivity.class)));
                    restart.show();
                }
            });
        });

        ButtonWithCounterView deleteButton = new ButtonWithCounterView(context, false, resourcesProvider).setRound();
        deleteButton.setText(getString(R.string.DeleteCloudBackup), false);
        deleteButton.setTextColor(Theme.getColor(Theme.key_dialogTextRed));
        linearLayout.addView(deleteButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 8, 16, 0));
        deleteButton.setOnClickListener(view -> {
            if (!dialogAccount.valid()) return;
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            deleteCloudBackup((success, error) -> {
                if (!dialogAccount.valid()) return;
                syncedDate.setText(formatSyncedDate());
                if (!success) {
                    if (error == null) {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.info, getString(R.string.CloudConfigNoBackupToDelete)).show();
                    } else {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.DeleteCloudBackupFailed), error).show();
                    }
                } else {
                    BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.done, getString(R.string.DeleteCloudBackupSuccess)).show();
                    restoreButton.setEnabled(false);
                    restoreButton.setClickable(false);
                }
            });
        });

        MiniCheckBoxCell autoSyncCheck = new MiniCheckBoxCell(context, 8, resourcesProvider);
        autoSyncCheck.setTextAndValueAndCheck(getString(R.string.CloudConfigAutoSync), getString(R.string.CloudConfigAutoSyncDesc), isAutoSync());
        autoSyncCheck.setOnClickListener(view13 -> {
            if (!dialogAccount.valid()) return;
            setAutoSync(!isAutoSync());
            autoSyncCheck.setChecked(isAutoSync());
        });
        linearLayout.addView(autoSyncCheck, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 8, 8, 0));

        MiniCheckBoxCell apiKeysCheck = new MiniCheckBoxCell(context, 8, resourcesProvider);
        apiKeysCheck.setTextAndValueAndCheck(getString(R.string.OECloudGeminiKeyOptIn), getString(R.string.OECloudGeminiKeyOptInInfo), isIncludeApiKeys());
        apiKeysCheck.setOnClickListener(view -> {
            if (!dialogAccount.valid()) return;
            setIncludeApiKeys(!isIncludeApiKeys());
            apiKeysCheck.setChecked(isIncludeApiKeys());
        });
        linearLayout.addView(apiKeysCheck, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 0, 8, 0));

        linearLayout.addView(syncedDate, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 8, 16, 0));

        builder.setView(linearLayout);
        parentFragment.showDialog(builder.create());
    }

    public void doAutoSync() {
        CloudOperation operation = new CloudOperation();
        if (restoringCloudSettings || !operation.allowed("auto_sync")) return;
        pendingAutoSync = operation;
        handler.removeCallbacks(cloudSyncRunnable);
        handler.postDelayed(cloudSyncRunnable, 1200);
    }

    private final class CloudOperation {
        final int account = UserConfig.selectedAccount;
        final UserConfig config = UserConfig.getInstance(account);
        final long user = config.getClientUserId();
        final int login = config.loginTime;
        final long selection = selectionEpoch;
        final long session = loginEpochs[account];
        final CloudStorageHelper storage = CloudStorageHelper.getInstance(account);

        boolean valid() {
            return mainProcess && user > 0 && account == UserConfig.selectedAccount && config.isClientActivated()
                    && config.getClientUserId() == user && config.loginTime == login
                    && selection == selectionEpoch && session == loginEpochs[account]
                    && !app.exteraless.badges.ClientAccess.isDenied(account);
        }

        String scope() { return account + "_" + user + "_" + login; }
        String key(String name) { return name + "_" + scope(); }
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
        // All local operations share begin()'s lock; no eligible generation has a local writer here.
        // Confirm the pointer again before deleting. Other supported writers never republish an old generation.
        operation.storage.getItem(operation::valid, MANIFEST_KEY, (latest, error) -> {
            if (error != null || !Objects.equals(pointer, latest)) {
                callback.run(null, error == null ? "CLOUD_BACKUP_CHANGED" : error);
                return;
            }
            removeKeys(operation, remove, 0, (success, deleteError) -> {
                if (!success) { callback.run(null, deleteError); return; }
                operation.storage.getKeys(operation::valid, (remaining, readError) -> {
                    if (readError != null) { callback.run(null, readError); return; }
                    if (!forgetAbsent(operation, receipts, eligible, remaining)) callback.run(null, RECEIPT_FAILURE);
                    else callback.run(remaining, null);
                });
            });
        });
    }

    private Utilities.Callback2<Boolean, String> begin(CloudOperation operation, Utilities.Callback2<Boolean, String> callback) {
        if (!operation.valid() || activeOperation != null) {
            callback.run(false, operation.valid() ? "CLOUD_BACKUP_BUSY" : ACCOUNT_CHANGED);
            return null;
        }
        activeOperation = operation;
        return (success, error) -> {
            if (activeOperation != operation) return;
            activeOperation = null;
            if (pendingAutoSync != null) {
                handler.removeCallbacks(cloudSyncRunnable);
                handler.postDelayed(cloudSyncRunnable, 1200);
            }
            if (operation.valid()) callback.run(success, error);
            else callback.run(false, ACCOUNT_CHANGED);
        };
    }

    private void syncToCloud(Utilities.Callback2<Boolean, String> callback) {
        syncToCloud(new CloudOperation(), false, callback);
    }

    private void syncToCloud(CloudOperation operation, boolean automatic, Utilities.Callback2<Boolean, String> callback) {
        Utilities.Callback2<Boolean, String> done = begin(operation, callback);
        if (done == null) return;
        boolean includeApiKeys = operation.allowed("include_api_keys");
        BooleanSupplier mayUpload = () -> operation.valid() && (!automatic || operation.allowed("auto_sync"))
                && (!includeApiKeys || operation.allowed("include_api_keys"));
        final String payload;
        try {
            String settingsJson = SettingsBackupHelper.backupSettingsJson(true, 0, includeApiKeys);
            if (settingsJson.getBytes(StandardCharsets.UTF_8).length > MAX_CLOUD_JSON_BYTES) {
                done.run(false, "BACKUP_TOO_LARGE");
                return;
            }
            payload = gzipBase64Encode(settingsJson);
            if (payload.isEmpty() || payload.length() > MAX_CLOUD_PAYLOAD_CHARS) {
                done.run(false, "BACKUP_TOO_LARGE");
                return;
            }
        } catch (Exception error) {
            done.run(false, "BACKUP_EXPORT_FAILED");
            return;
        }

        operation.storage.getItem(mayUpload, MANIFEST_KEY, (previous, error) -> {
            if (error != null) { done.run(false, error); return; }
            Manifest old = Manifest.parse(previous);
            if (automatic && previous != null && old == null && !deleted(previous)) {
                done.run(false, CORRUPT_BACKUP);
                return;
            }
            Map<String, AuthoredReceipt> receipts = readReceipts(operation);
            if (receipts == null) { done.run(false, RECEIPT_FAILURE); return; }
            Manifest next = new Manifest(generationId(), chunkCount(payload.length()), payload.length(),
                    digest(payload), System.currentTimeMillis());
            operation.storage.getKeys(mayUpload, (keys, keysError) -> {
                if (keysError != null) { done.run(false, keysError); return; }
                reclaimAuthored(operation, previous, receipts, keys, (remaining, reclaimError) -> {
                    if (reclaimError != null) { done.run(false, reclaimError); return; }
                    if (!mayUpload.getAsBoolean()) { done.run(false, "CLOUD_BACKUP_CONSENT_CHANGED"); return; }
                    if (receipts.size() >= MAX_GENERATIONS || receipts.containsKey(next.id) || !fitsQuota(remaining, next)) {
                        done.run(false, STORAGE_LIMIT);
                        return;
                    }
                    receipts.put(next.id, new AuthoredReceipt(next, ReceiptState.WRITING));
                    if (!saveReceipts(operation, receipts)) { done.run(false, RECEIPT_FAILURE); return; }
                    syncChunk(operation, mayUpload, next, receipts, payload, 0, done);
                });
            });
        });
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

    private void syncChunk(CloudOperation operation, BooleanSupplier mayUpload, Manifest next, Map<String, AuthoredReceipt> receipts,
                           String payload, int index, Utilities.Callback2<Boolean, String> done) {
        if (!mayUpload.getAsBoolean()) {
            abandonUpload(operation, next, index, "CLOUD_BACKUP_CONSENT_CHANGED", done);
            return;
        }
        if (index >= next.count) {
            // Validate acknowledged chunks before touching the only pointer a reader trusts.
            fetchChunksFromCloud(operation, mayUpload, next, next.count, 0, new StringBuilder(), (stored, error) -> {
                if (error != null || !payload.equals(stored)) {
                    abandonUpload(operation, next, next.count, error == null ? CORRUPT_BACKUP : error, done);
                } else {
                    finishCloudUpload(operation, mayUpload, next, receipts, done);
                }
            });
            return;
        }
        int start = index * MAX_CHUNK_CHARS;
        String chunk = payload.substring(start, Math.min(start + MAX_CHUNK_CHARS, next.length));
        operation.storage.setItem(mayUpload, next.prefix() + index, chunk, (result, error) -> {
            if (error != null) abandonUpload(operation, next, index + 1, error, done);
            else syncChunk(operation, mayUpload, next, receipts, payload, index + 1, done);
        });
    }

    private void abandonUpload(CloudOperation operation, Manifest next, int count, String error,
                               Utilities.Callback2<Boolean, String> done) {
        // Never call after the pointer write has been attempted: a transport failure can hide a committed write.
        if (!operation.valid() || count == 0) { done.run(false, error); return; }
        removeKeys(operation, generationKeys(next, count), 0, (success, ignored) -> done.run(false, error));
    }

    private void finishCloudUpload(CloudOperation operation, BooleanSupplier mayUpload, Manifest next, Map<String, AuthoredReceipt> receipts,
                                   Utilities.Callback2<Boolean, String> done) {
        if (!mayUpload.getAsBoolean()) { done.run(false, "CLOUD_BACKUP_CONSENT_CHANGED"); return; }
        receipts.put(next.id, new AuthoredReceipt(next, ReceiptState.PUBLISHING));
        if (!saveReceipts(operation, receipts)) { done.run(false, RECEIPT_FAILURE); return; }
        operation.storage.setItem(mayUpload, MANIFEST_KEY, next.wire(), (result, error) -> {
            if (error != null) { done.run(false, error); return; }
            operation.storage.getItem(operation::valid, MANIFEST_KEY, (current, readError) -> {
                if (readError != null || !next.wire().equals(current)) {
                    done.run(false, readError == null ? "CLOUD_BACKUP_CHANGED" : readError);
                    return;
                }
                rememberCloudStatus(operation, CloudBackupState.AVAILABLE, next.timestamp);
                preferences.edit().putLong(operation.key("updated_at"), next.timestamp).apply();
                if (!observeReceipt(operation, receipts, next)) { done.run(false, RECEIPT_FAILURE); return; }
                operation.storage.getKeys(operation::valid, (keys, keysError) -> {
                    if (keysError != null) { done.run(true, null); return; }
                    // Cleanup failure does not invalidate the acknowledged new backup; durable receipts remain available.
                    reclaimAuthored(operation, current, receipts, keys, (remaining, ignored) -> done.run(true, null));
                });
            });
        });
    }

    private void rememberCloudStatus(CloudOperation operation, CloudBackupState state, long date) {
        if (!operation.valid()) return;
        dateRequest++;
        cloudStatuses.put(operation.scope(), new CloudBackupStatus(state, date));
    }

    private void restoreFromCloud(Utilities.Callback2<Boolean, String> callback) {
        CloudOperation operation = new CloudOperation();
        Utilities.Callback2<Boolean, String> done = begin(operation, callback);
        if (done == null) return;
        boolean includeApiKeys = operation.allowed("include_api_keys");
        operation.storage.getItem(operation::valid, MANIFEST_KEY, (pointer, error) -> {
            if (error != null) { done.run(false, error); return; }
            if (pointer == null) { restoreLegacy(operation, includeApiKeys, done); return; }
            if (deleted(pointer)) { done.run(false, null); return; }
            Manifest manifest = Manifest.parse(pointer);
            if (manifest == null) { done.run(false, CORRUPT_BACKUP); return; }
            fetchChunksFromCloud(operation, operation::valid, manifest, manifest.count, 0, new StringBuilder(), (payload, chunksError) -> {
                if (chunksError != null || !manifest.sha256.equals(digest(payload))) {
                    if (chunksError == null || CORRUPT_BACKUP.equals(chunksError)) {
                        rememberCloudStatus(operation, CloudBackupState.INVALID, -1);
                    }
                    done.run(false, chunksError == null ? CORRUPT_BACKUP : chunksError);
                    return;
                }
                restoreIfCurrent(operation, pointer, payload, true, includeApiKeys, done);
            });
        });
    }

    private void restoreLegacy(CloudOperation operation, boolean includeApiKeys, Utilities.Callback2<Boolean, String> done) {
        String[] keys = {SETTINGS_CHUNKS_COUNT_KEY, SETTINGS_ENCODING_KEY, SETTINGS_UPDATED_AT_KEY};
        operation.storage.getItems(operation::valid, keys, (legacy, error) -> {
            if (error != null) { done.run(false, error); return; }
            if (!legacy.containsKey(SETTINGS_CHUNKS_COUNT_KEY)) { done.run(false, null); return; }
            int count = legacyCount(legacy);
            String encoding = legacy.get(SETTINGS_ENCODING_KEY);
            if (count < 1 || !validLegacyEncoding(encoding)) {
                done.run(false, CORRUPT_BACKUP);
                return;
            }
            fetchChunksFromCloud(operation, operation::valid, null, count, 0, new StringBuilder(), (payload, chunksError) -> {
                if (chunksError != null) { done.run(false, chunksError); return; }
                operation.storage.getItems(operation::valid, keys, (latest, metaError) -> {
                    if (metaError != null || !legacy.equals(latest)) {
                        done.run(false, metaError == null ? "CLOUD_BACKUP_CHANGED" : metaError);
                        return;
                    }
                    restoreIfCurrent(operation, null, payload, encoding != null, includeApiKeys, done);
                });
            });
        });
    }

    private void restoreIfCurrent(CloudOperation operation, String pointer, String payload, boolean compressed,
                                  boolean includeApiKeys, Utilities.Callback2<Boolean, String> done) {
        operation.storage.getItem(operation::valid, MANIFEST_KEY, (current, error) -> {
            if (!operation.valid() || error != null || !Objects.equals(pointer, current)) {
                done.run(false, error == null ? "CLOUD_BACKUP_CHANGED" : error);
                return;
            }
            try {
                String json = compressed ? gzipBase64Decode(payload) : payload;
                pendingAutoSync = null;
                handler.removeCallbacks(cloudSyncRunnable);
                restoringCloudSettings = true;
                try {
                    SettingsBackupHelper.importCloudSettings(json, includeApiKeys && operation.allowed("include_api_keys"));
                } finally {
                    restoringCloudSettings = false;
                }
                preferences.edit().putLong(operation.key("updated_at"), System.currentTimeMillis()).apply();
                done.run(true, null);
            } catch (SettingsBackupHelper.CloudRestoreException failure) {
                done.run(false, failure.rollbackIncomplete ? RESTORE_ROLLBACK_INCOMPLETE : RESTORE_APPLY_FAILED);
            } catch (Exception invalid) {
                done.run(false, CORRUPT_BACKUP);
            }
        });
    }

    private void fetchChunksFromCloud(CloudOperation operation, BooleanSupplier isCurrent, Manifest manifest,
                                      int numChunks, int offset, StringBuilder payload, Utilities.Callback2<String, String> done) {
        if (!isCurrent.getAsBoolean()) { done.run(null, "CLOUD_BACKUP_CONTEXT_CHANGED"); return; }
        if (offset >= numChunks) { done.run(payload.toString(), null); return; }
        String prefix = manifest == null ? SETTINGS_CHUNK_KEY_PREFIX : manifest.prefix();
        int end = Math.min(offset + RESTORE_BATCH_SIZE, numChunks);
        String[] keys = new String[end - offset];
        for (int i = offset; i < end; i++) keys[i - offset] = prefix + i;
        operation.storage.getItems(isCurrent, keys, (values, error) -> {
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
            fetchChunksFromCloud(operation, isCurrent, manifest, numChunks, end, payload, done);
        });
    }

    private static String gzipBase64Encode(String input) throws Exception {
        byte[] inputBytes = input.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
            gzip.write(inputBytes);
        }
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
    }

    @SuppressWarnings("StringOperationCanBeSimplified") // API 33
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
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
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
        operation.storage.removeItems(operation::valid, keys.subList(offset, end).toArray(new String[0]), (res, error) -> {
            if (error != null) done.run(false, error);
            else removeKeys(operation, keys, end, done);
        });
    }

    private void deleteCloudBackup(Utilities.Callback2<Boolean, String> callback) {
        CloudOperation operation = new CloudOperation();
        Utilities.Callback2<Boolean, String> done = begin(operation, callback);
        if (done == null) return;
        operation.storage.getItem(operation::valid, MANIFEST_KEY, (pointer, error) -> {
            if (error != null) { done.run(false, error); return; }
            Manifest active = Manifest.parse(pointer);
            Map<String, AuthoredReceipt> receipts = readReceipts(operation);
            if (receipts == null || !observeReceipt(operation, receipts, active)) { done.run(false, RECEIPT_FAILURE); return; }
            Manifest retry = deleted(pointer) && pointer.equals(preferences.getString(operation.key("delete_marker"), ""))
                    ? Manifest.parse(preferences.getString(operation.key("delete_manifest"), "")) : null;
            operation.storage.getKeys(operation::valid, (keys, keysError) -> {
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
                    operation.storage.getItem(operation::valid, MANIFEST_KEY, (latest, readError) -> {
                        if (readError != null || !tombstone.equals(latest)) {
                            done.run(false, readError == null ? "CLOUD_BACKUP_CHANGED" : readError);
                            return;
                        }
                        pendingAutoSync = null;
                        handler.removeCallbacks(cloudSyncRunnable);
                        rememberCloudStatus(operation, CloudBackupState.RESIDUAL, -1);
                        removeKeys(operation, remove, 0, (success, deleteError) -> {
                            if (!success) { done.run(false, DELETE_INCOMPLETE); return; }
                            confirmDeletion(operation, tombstone, receipts, done);
                        });
                    });
                };
                // Do not remove the manifest key itself: that would reactivate any legacy backup.
                if (deleted(pointer)) verify.run(null, null);
                else operation.storage.setItem(operation::valid, MANIFEST_KEY, tombstone, verify);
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
        operation.storage.getKeys(operation::valid, (keys, error) -> {
            if (error != null) { done.run(false, DELETE_INCOMPLETE); return; }
            operation.storage.getItem(operation::valid, MANIFEST_KEY, (current, readError) -> {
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
                formatSyncDate(getLocalSyncedDate()), formatSyncDate(getCloudSyncedDate()));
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
