package tw.nekomimi.nekogram.helpers;

import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.util.SparseArray;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import tw.nekomimi.nekogram.utils.GsonUtil;

public class CloudSettingsHelper {
    public static final SharedPreferences.OnSharedPreferenceChangeListener listener = (preferences, key) -> CloudSettingsHelper.getInstance().doAutoSync();
    private static final SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("nekocloud", Context.MODE_PRIVATE);
    private final SparseArray<Long> cloudSyncedDate = new SparseArray<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long localSyncedDate = preferences.getLong("updated_at", -1);
    private boolean autoSync = preferences.getBoolean("auto_sync", false);
    private boolean includeApiKeys = preferences.getBoolean("include_api_keys", false);

    private static final String SETTINGS_CHUNKS_COUNT_KEY = "neko_settings";
    private static final String SETTINGS_CHUNK_KEY_PREFIX = "neko_settings_";
    private static final String SETTINGS_UPDATED_AT_KEY = "neko_settings_updated_at";
    private static final String SETTINGS_ENCODING_KEY = "neko_settings_encoding";
    private static final String SETTINGS_ENCODING_GZIP_BASE64_V1 = "gzip_base64_v1";
    private static final int MAX_CHUNK_CHARS = 3000;
    private static final int RESTORE_BATCH_SIZE = 50;
    private static final int MAX_CLOUD_PAYLOAD_CHARS = 8 * 1024 * 1024;
    private static final int MAX_CLOUD_CHUNKS = (MAX_CLOUD_PAYLOAD_CHARS + MAX_CHUNK_CHARS - 1) / MAX_CHUNK_CHARS;
    private static final int MAX_CLOUD_JSON_BYTES = 32 * 1024 * 1024;
    private volatile CloudOperation pendingAutoSync;
    private volatile boolean restoringCloudSettings;

    private final Runnable cloudSyncRunnable = () -> {
        CloudOperation operation = pendingAutoSync;
        pendingAutoSync = null;
        if (!autoSync || operation == null || !operation.valid()) return;
        syncToCloud(operation, (success, error) -> {
        if (!success) {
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
        operation.storage.getItem(SETTINGS_UPDATED_AT_KEY, (res, error) -> {
            if (!operation.valid()) { callback.run(-1L); return; }
            long date = -1L;
            try {
                if (error == null && res != null) date = Long.parseLong(res);
            } catch (NumberFormatException ignored) {}
            cloudSyncedDate.put(operation.account, date);
            callback.run(date);
        });
    }

    public long getLocalSyncedDate() {
        return localSyncedDate;
    }

    public long getCloudSyncedDate() {
        return cloudSyncedDate.get(UserConfig.selectedAccount, 0L);
    }

    public boolean isAutoSync() {
        return autoSync;
    }

    public void setAutoSync(boolean value) {
        autoSync = value;
        if (!value) {
            pendingAutoSync = null;
            handler.removeCallbacks(cloudSyncRunnable);
        }
        preferences.edit().putBoolean("auto_sync", value).apply();
    }

    public boolean isIncludeApiKeys() {
        return includeApiKeys;
    }

    public void setIncludeApiKeys(boolean value) {
        includeApiKeys = value;
        preferences.edit().putBoolean("include_api_keys", value).apply();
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
        int selectedAccount = UserConfig.selectedAccount;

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

        final long dialogUser = UserConfig.getInstance(selectedAccount).getClientUserId();
        fetchCloudSyncedDate(date -> {
            if (selectedAccount != UserConfig.selectedAccount
                    || UserConfig.getInstance(selectedAccount).getClientUserId() != dialogUser) return;
            restoreButton.setEnabled(date > 0);
            restoreButton.setClickable(date > 0);
            syncedDate.setText(formatSyncedDate());
        });

        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(LinearLayout.VERTICAL);

        ButtonWithCounterView buttonTextView = new ButtonWithCounterView(context, true, resourcesProvider).setRound();
        buttonTextView.setText(getString(R.string.CloudConfigSync), false);
        linearLayout.addView(buttonTextView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 0, 16, 0));
        buttonTextView.setOnClickListener(view -> {
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            syncToCloud((success, error) -> {
                syncedDate.setText(formatSyncedDate());
                if (!success) {
                    if (error == null) {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigSyncFailed)).show();
                    } else {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigSyncFailed), error).show();
                    }
                }
                boolean hasCloudData = cloudSyncedDate.get(selectedAccount, 0L) > 0;
                restoreButton.setEnabled(hasCloudData);
                restoreButton.setClickable(hasCloudData);
            });
        });

        linearLayout.addView(restoreButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 8, 16, 0));
        restoreButton.setOnClickListener(view -> {
            if (!restoreButton.isEnabled()) return;
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            restoreFromCloud((success, error) -> {
                syncedDate.setText(formatSyncedDate());
                if (!success) {
                    if (error == null) {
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
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            deleteCloudBackup((success, error) -> {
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
        autoSyncCheck.setTextAndValueAndCheck(getString(R.string.CloudConfigAutoSync), getString(R.string.CloudConfigAutoSyncDesc), autoSync);
        autoSyncCheck.setOnClickListener(view13 -> {
            setAutoSync(!autoSync);
            autoSyncCheck.setChecked(autoSync);
        });
        linearLayout.addView(autoSyncCheck, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 8, 8, 0));

        MiniCheckBoxCell apiKeysCheck = new MiniCheckBoxCell(context, 8, resourcesProvider);
        apiKeysCheck.setTextAndValueAndCheck(getString(R.string.CloudConfigIncludeApiKeys), getString(R.string.CloudConfigIncludeApiKeysDesc), includeApiKeys);
        apiKeysCheck.setOnClickListener(view -> {
            includeApiKeys = !includeApiKeys;
            preferences.edit().putBoolean("include_api_keys", includeApiKeys).apply();
            apiKeysCheck.setChecked(includeApiKeys);
        });
        linearLayout.addView(apiKeysCheck, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 0, 8, 0));

        linearLayout.addView(syncedDate, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 8, 16, 0));

        builder.setView(linearLayout);
        parentFragment.showDialog(builder.create());
    }

    public void doAutoSync() {
        if (!autoSync || restoringCloudSettings) {
            return;
        }
        CloudOperation operation = new CloudOperation();
        if (!operation.valid()) return;
        pendingAutoSync = operation;
        handler.removeCallbacks(cloudSyncRunnable);
        handler.postDelayed(cloudSyncRunnable, 1200);
    }

    private static final class CloudOperation {
        final int account = UserConfig.selectedAccount;
        final long user = UserConfig.getInstance(account).getClientUserId();
        final CloudStorageHelper storage = CloudStorageHelper.getInstance(account);
        boolean valid() {
            return user > 0 && account == UserConfig.selectedAccount
                    && UserConfig.getInstance(account).isClientActivated()
                    && UserConfig.getInstance(account).getClientUserId() == user
                    && !app.exteraless.badges.ClientAccess.isDenied(account);
        }
    }

    private void syncToCloud(Utilities.Callback2<Boolean, String> callback) {
        syncToCloud(new CloudOperation(), callback);
    }

    private void syncToCloud(CloudOperation operation, Utilities.Callback2<Boolean, String> callback) {
        if (!operation.valid()) { callback.run(false, null); return; }
        try {
            String settingsJson = SettingsBackupHelper.backupSettingsJson(true, 0, includeApiKeys);
            if (settingsJson.getBytes(StandardCharsets.UTF_8).length > MAX_CLOUD_JSON_BYTES) {
                callback.run(false, "BACKUP_TOO_LARGE");
                return;
            }
            String payload = gzipBase64Encode(settingsJson);
            if (payload.isEmpty() || payload.length() > MAX_CLOUD_PAYLOAD_CHARS) {
                callback.run(false, "BACKUP_TOO_LARGE");
                return;
            }
            int numChunks = (int) Math.ceil((double) payload.length() / MAX_CHUNK_CHARS);
            syncChunk(operation, payload, 0, numChunks, MAX_CHUNK_CHARS, callback);
        } catch (Exception error) {
            callback.run(false, error.toString());
        }
    }

    private void syncChunk(CloudOperation operation, String setting, int index, int numChunks, int chunkSize, Utilities.Callback2<Boolean, String> callback) {
        if (!operation.valid()) { callback.run(false, null); return; }
        if (index >= numChunks) {
            finishCloudUpload(operation, numChunks, callback);
            return;
        }

        int startIndex = index * chunkSize;
        int endIndex = Math.min(startIndex + chunkSize, setting.length());
        String chunk = setting.substring(startIndex, endIndex);
        String storageKey = SETTINGS_CHUNK_KEY_PREFIX + index;

        operation.storage.setItem(storageKey, chunk, (res, error) -> {
            if (error != null) {
                callback.run(false, error);
            } else {
                syncChunk(operation, setting, index + 1, numChunks, chunkSize, callback);
            }
        });
    }

    /** Publish the timestamp only once encoding and count are acknowledged. */
    private void finishCloudUpload(CloudOperation operation, int numChunks, Utilities.Callback2<Boolean, String> callback) {
        if (!operation.valid()) { callback.run(false, null); return; }
        operation.storage.setItem(SETTINGS_ENCODING_KEY, SETTINGS_ENCODING_GZIP_BASE64_V1, (encodingResult, encodingError) -> {
            if (!operation.valid() || encodingError != null) { callback.run(false, encodingError); return; }
            operation.storage.setItem(SETTINGS_CHUNKS_COUNT_KEY, String.valueOf(numChunks), (countResult, countError) -> {
                if (!operation.valid() || countError != null) { callback.run(false, countError); return; }
                long updatedAt = System.currentTimeMillis();
                operation.storage.setItem(SETTINGS_UPDATED_AT_KEY, String.valueOf(updatedAt), (dateResult, dateError) -> {
                    if (!operation.valid() || dateError != null) { callback.run(false, dateError); return; }
                    localSyncedDate = updatedAt;
                    cloudSyncedDate.put(operation.account, updatedAt);
                    preferences.edit().putLong("updated_at", localSyncedDate).apply();
                    callback.run(true, null);
                });
            });
        });
    }

    private void restoreFromCloud(Utilities.Callback2<Boolean, String> callback) {
        CloudOperation operation = new CloudOperation();
        if (!operation.valid()) { callback.run(false, null); return; }
        operation.storage.getItems(new String[]{SETTINGS_CHUNKS_COUNT_KEY, SETTINGS_ENCODING_KEY}, (meta, metaError) -> {
            if (!operation.valid()) { callback.run(false, null); return; }
            if (metaError != null || meta == null) {
                callback.run(false, metaError);
                return;
            }
            String countStr = meta.get(SETTINGS_CHUNKS_COUNT_KEY);
            if (countStr == null) {
                callback.run(false, null);
                return;
            }
            int numChunks;
            try {
                numChunks = Integer.parseInt(countStr);
            } catch (NumberFormatException e) {
                FileLog.e(e);
                callback.run(false, e.getLocalizedMessage());
                return;
            }
            if (numChunks <= 0 || numChunks > MAX_CLOUD_CHUNKS) {
                callback.run(false, "INVALID_BACKUP_SIZE");
                return;
            }
            String encoding = meta.get(SETTINGS_ENCODING_KEY);
            fetchChunksFromCloud(operation, numChunks, 0, new StringBuilder(), (payload, chunksError) -> {
                if (!operation.valid()) { callback.run(false, null); return; }
                if (chunksError != null || payload == null) {
                    callback.run(false, chunksError);
                    return;
                }
                try {
                    String json;
                    if (SETTINGS_ENCODING_GZIP_BASE64_V1.equals(encoding)) {
                        json = gzipBase64Decode(payload);
                    } else {
                        json = payload;
                    }
                    if (!operation.valid()) { callback.run(false, null); return; }
                    pendingAutoSync = null;
                    handler.removeCallbacks(cloudSyncRunnable);
                    restoringCloudSettings = true;
                    try {
                        SettingsBackupHelper.importCloudSettings(GsonUtil.toJsonObject(json));
                    } finally {
                        restoringCloudSettings = false;
                    }
                    localSyncedDate = System.currentTimeMillis();
                    preferences.edit().putLong("updated_at", localSyncedDate).apply();
                    callback.run(true, null);
                } catch (Exception e) {
                    FileLog.e(e);
                    callback.run(false, e.getLocalizedMessage());
                }
            });
        });
    }

    private void fetchChunksFromCloud(CloudOperation operation, int numChunks, int offset, StringBuilder sb, Utilities.Callback2<String, String> callback) {
        if (!operation.valid()) { callback.run(null, "Account changed"); return; }
        if (offset >= numChunks) {
            callback.run(sb.toString(), null);
            return;
        }
        int end = Math.min(offset + RESTORE_BATCH_SIZE, numChunks);
        String[] keys = new String[end - offset];
        for (int i = offset; i < end; i++) {
            keys[i - offset] = SETTINGS_CHUNK_KEY_PREFIX + i;
        }
        operation.storage.getItems(keys, (res, error) -> {
            if (error != null || res == null) {
                callback.run(null, error);
                return;
            }
            for (int i = offset; i < end; i++) {
                String chunk = res.get(SETTINGS_CHUNK_KEY_PREFIX + i);
                if (chunk == null || chunk.length() > MAX_CHUNK_CHARS
                        || sb.length() > MAX_CLOUD_PAYLOAD_CHARS - chunk.length()) {
                    callback.run(null, "INVALID_BACKUP_CHUNK");
                    return;
                }
                sb.append(chunk);
            }
            fetchChunksFromCloud(operation, numChunks, end, sb, callback);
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

    private void deleteCloudBackup(Utilities.Callback2<Boolean, String> callback) {
        CloudOperation operation = new CloudOperation();
        if (!operation.valid()) { callback.run(false, null); return; }
        operation.storage.getKeys((keys, error) -> {
            if (!operation.valid()) { callback.run(false, null); return; }
            if (error != null) {
                callback.run(false, error);
                return;
            }
            if (keys == null || keys.length == 0) {
                callback.run(false, null);
                return;
            }

            ArrayList<String> nekoKeys = new ArrayList<>();
            for (String key : keys) {
                if (key.startsWith("neko_settings")) {
                    nekoKeys.add(key);
                }
            }

            if (nekoKeys.isEmpty()) {
                callback.run(false, null);
                return;
            }

            operation.storage.removeItems(nekoKeys.toArray(new String[0]), (res_, error_) -> {
                if (!operation.valid()) { callback.run(false, null); return; }
                if (error_ == null) {
                    cloudSyncedDate.put(operation.account, -1L);
                    callback.run(true, null);
                } else {
                    callback.run(false, error_);
                }
            });
        });
    }

    private CloudStorageHelper getCloudStorageHelper() {
        return CloudStorageHelper.getInstance(UserConfig.selectedAccount);
    }

    private String formatSyncedDate() {
        return LocaleController.formatString(R.string.CloudConfigSyncDate, localSyncedDate > 0 ? formatDateUntil(localSyncedDate) : getString(R.string.CloudConfigSyncDateNever), cloudSyncedDate.get(UserConfig.selectedAccount, 0L) > 0 ? formatDateUntil(cloudSyncedDate.get(UserConfig.selectedAccount, 0L)) : getString(R.string.CloudConfigSyncDateNever));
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
