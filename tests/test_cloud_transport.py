"""Run production cloud-settings entry points with queued, account-addressed storage callbacks."""
import os
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
HELPER = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java"
ACTIVITY = ROOT / "TMessagesProj/src/main/java/app/exteraless/settings/OpenExteraCloudActivity.java"

HARNESS = r"""
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.*;
import java.util.regex.*;
import java.util.zip.*;

public class CloudTransportHarness {
    static final class Context { static final int MODE_PRIVATE = 0; }
    static final class Intent { Intent(Context context, Class<?> activity) {} }
    static final class LaunchActivity {}
    static final class AppRestartHelper {
        static boolean restarted;
        static void triggerRebirth(Context context, Intent intent) { restarted = true; }
    }
    static final class AlertDialog {
        String message;
        static class Builder {
            final AlertDialog result = new AlertDialog();
            Builder(Context context, Object resources) {}
            Builder setTitle(String title) { return this; }
            Builder setMessage(String message) { result.message = message; return this; }
            Builder setPositiveButton(String name, Object ignored) { return this; }
            AlertDialog create() { return result; }
        }
    }
    static final class Build { static final class VERSION { static final int SDK_INT = 35; } }
    static final class Application {
        static String name = "app.test";
        static String getProcessName() { return name; }
    }
    static final class ApplicationLoader {
        static final ApplicationLoader applicationContext = new ApplicationLoader();
        SharedPreferences getSharedPreferences(String name, int mode) { return new SharedPreferences(); }
        String getPackageName() { return "app.test"; }
    }
    static final class SharedPreferences {
        interface OnSharedPreferenceChangeListener {
            void onSharedPreferenceChanged(SharedPreferences preferences, String key);
        }
        final Map<String, Object> values = new HashMap<>();
        final Map<String, Object> disk = new HashMap<>();
        boolean failCommit;
        void crash() { values.clear(); values.putAll(disk); }
        boolean getBoolean(String k, boolean d) { return (boolean) values.getOrDefault(k, d); }
        long getLong(String k, long d) { return (long) values.getOrDefault(k, d); }
        String getString(String k, String d) { return (String) values.getOrDefault(k, d); }
        SharedPreferences edit() { return this; }
        SharedPreferences putBoolean(String k, boolean v) { values.put(k, v); return this; }
        SharedPreferences putLong(String k, long v) { values.put(k, v); return this; }
        SharedPreferences putString(String k, String v) { values.put(k, v); return this; }
        SharedPreferences remove(String k) { values.remove(k); return this; }
        void apply() {}
        boolean commit() {
            if (failCommit) return false;
            disk.clear();
            disk.putAll(values);
            return true;
        }
    }
    static final class Looper {
        static Looper MAIN = new Looper();
        static Looper myLooper() { return MAIN; }
        static Looper getMainLooper() { return MAIN; }
    }
    static final class Handler {
        final ArrayList<Runnable> jobs = new ArrayList<>();
        Handler(Looper ignored) {}
        void post(Runnable job) { jobs.add(job); }
        void postDelayed(Runnable job, int ms) { jobs.add(job); }
        void removeCallbacks(Runnable job) { jobs.removeIf(p -> p == job); }
        void step() { jobs.remove(0).run(); }
    }
    static final class NotificationCenter {
        static final int activeAccountChanged = 1, appDidLogout = 2;
        interface NotificationCenterDelegate { void notified(int id, int account, Object... args); }
        static final NotificationCenter GLOBAL = new NotificationCenter();
        static final NotificationCenter[] ACCOUNTS = {new NotificationCenter(), new NotificationCenter()};
        final Map<Integer, NotificationCenterDelegate> bindings = new HashMap<>();
        static NotificationCenter getGlobalInstance() { return GLOBAL; }
        static NotificationCenter getInstance(int slot) { return ACCOUNTS[slot]; }
        void addObserver(NotificationCenterDelegate listener, int event) { bindings.put(event, listener); }
        void post(int event, int account) {
            var listener = bindings.get(event);
            if (listener != null) listener.notified(event, account);
        }
    }
    static final class UserConfig {
        static final int MAX_ACCOUNT_COUNT = 2;
        static int selectedAccount;
        static final UserConfig[] USERS = {new UserConfig(100), new UserConfig(101)};
        long userId;
        int loginTime = 5000;
        Object unacceptedTermsOfService;
        UserConfig(long userId) { this.userId = userId; }
        static UserConfig getInstance(int slot) { return USERS[slot]; }
        long getClientUserId() { return userId; }
        boolean isClientActivated() { return userId > 0; }
        static void select(int slot) {
            selectedAccount = slot;
            NotificationCenter.GLOBAL.post(NotificationCenter.activeAccountChanged, slot);
        }
    }
    static final class ClientAccess { static boolean isDenied(int slot) { return false; } }
    static final class Utilities {
        interface Callback<T> { void run(T value); }
        interface Callback2<T, U> { void run(T value, U error); }
    }
    static final class R {
        static final class raw { static final int error = 1; }
        static final class string {
            static final int CloudConfigSyncFailed = 1, CloudConfigRestoreFailed = 2,
                    OECloudRestoreRollbackIncomplete = 3, OECloudRestoreApplyFailed = 4, OK = 5;
        }
    }
    static String getString(int n) { return "resource-" + n; }
    static final class BulletinFactory {
        static BulletinFactory global() { return new BulletinFactory(); }
        BulletinFactory createSimpleBulletin(int icon, String... strings) { return this; }
        void show() {}
    }
    static final class Base64 {
        static final int NO_WRAP = 2, DEFAULT = 0;
        static String encodeToString(byte[] b, int flags) { return java.util.Base64.getEncoder().encodeToString(b); }
        static byte[] decode(String b, int flags) { return java.util.Base64.getDecoder().decode(b); }
    }
    static final class SettingsBackupHelper {
        static String export = "{\"version\":\"new\"}";
        static String imported;
        static boolean exportedSecrets, importedSecrets;
        static Boolean rollbackIncomplete;
        static final class CloudRestoreException extends RuntimeException {
            final boolean rollbackIncomplete;
            CloudRestoreException(boolean incomplete) { rollbackIncomplete = incomplete; }
        }
        static int exports, imports;
        static String backupSettingsJson(boolean cloud, int mode, boolean secrets) {
            exportedSecrets = secrets;
            exports++;
            return export;
        }
        static void importCloudSettings(String json, boolean secrets) {
            if (rollbackIncomplete != null) throw new CloudRestoreException(rollbackIncomplete);
            imported = json;
            importedSecrets = secrets;
            imports++;
        }
    }

    static final class CloudStorageHelper {
        static final CloudStorageHelper[] ACCOUNT = {new CloudStorageHelper(), new CloudStorageHelper()};
        static final Queue<Runnable> queue = new ArrayDeque<>();
        static CloudStorageHelper getInstance(int account) { return ACCOUNT[account]; }
        final Map<String, String> remote = new HashMap<>();
        int chunkRequests;
        boolean secondChunkFails, loseManifestAck, silentlyDiscardChunk, ignoreDelete, deferManifest;
        String deferredManifest;
        final List<String> writes = new ArrayList<>();
        <T> void dispatch(BooleanSupplier current, Supplier<T> action, Utilities.Callback2<T, String> result) {
            if (!current.getAsBoolean()) { result.run(null, "ACCOUNT_CHANGED"); return; }
            queue.add(() -> {
                T value = action.get(); // A request already in flight can reach its original destination.
                if (!current.getAsBoolean()) result.run(null, "ACCOUNT_CHANGED");
                else if (value == null) result.run(null, "MOCK_TRANSPORT_FAILURE");
                else result.run(value, null);
            });
        }
        void setItem(BooleanSupplier current, String key, String value, Utilities.Callback2<String, String> result) {
            dispatch(current, () -> {
                writes.add(key);
                if (key.startsWith(PREFIX)) {
                    chunkRequests++;
                    if (secondChunkFails && chunkRequests == 2) return null;
                    if (silentlyDiscardChunk) return "ok";
                }
                if (deferManifest && MANIFEST.equals(key)) {
                    deferredManifest = value;
                    return null;
                }
                remote.put(key, value);
                return loseManifestAck && MANIFEST.equals(key) ? null : "ok";
            }, result);
        }
        void getItem(BooleanSupplier current, String key, Utilities.Callback2<String, String> result) {
            getItems(current, new String[]{key}, (values, error) -> result.run(values == null ? null : values.get(key), error));
        }
        void getItems(BooleanSupplier current, String[] keys, Utilities.Callback2<HashMap<String, String>, String> result) {
            dispatch(current, () -> {
                var response = new HashMap<String, String>();
                for (String key : keys) if (remote.containsKey(key)) response.put(key, remote.get(key));
                return response;
            }, result);
        }
        void getKeys(BooleanSupplier current, Utilities.Callback2<String[], String> result) {
            dispatch(current, () -> remote.keySet().toArray(String[]::new), result);
        }
        void removeItems(BooleanSupplier current, String[] keys, Utilities.Callback2<String, String> result) {
            dispatch(current, () -> {
                if (!ignoreDelete) for (String key : keys) remote.remove(key);
                return "ok";
            }, result);
        }
        void reset() {
            remote.clear();
            writes.clear();
            chunkRequests = 0;
            secondChunkFails = loseManifestAck = silentlyDiscardChunk = ignoreDelete = deferManifest = false;
            deferredManifest = null;
        }
    }

    static final String MANIFEST = "neko_settings_manifest_v2", PREFIX = "neko_settings_v2_";
    static final String OLD = "{\"version\":\"legacy\"}";
    static CloudSettingsHelper helper;
    static CloudStorageHelper main = CloudStorageHelper.ACCOUNT[0];

    static final class Outcome implements Utilities.Callback2<Boolean, String> {
        boolean called, success;
        String error;
        public void run(Boolean success, String error) {
            check(!called, "repeated callback");
            called = true;
            this.success = success;
            this.error = error;
        }
        boolean ok() { check(called, "missing callback"); return success; }
    }
    static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }
    static void step() {
        check(!CloudStorageHelper.queue.isEmpty(), "expected queued work");
        CloudStorageHelper.queue.remove().run();
    }
    static void drain() { while (!CloudStorageHelper.queue.isEmpty()) step(); }
    static Outcome upload() { Outcome result = new Outcome(); helper.sync(result); drain(); return result; }
    static Outcome restore() { Outcome result = new Outcome(); helper.restore(result); drain(); return result; }
    static Outcome erase() { Outcome result = new Outcome(); helper.delete(result); drain(); return result; }
    static void legacy() {
        main.remote.put("neko_settings", "1");
        main.remote.put("neko_settings_0", OLD);
        main.remote.put("neko_settings_updated_at", "1234");
    }
    static String largeJSON() {
        byte[] bytes = new byte[12000];
        new Random(1357).nextBytes(bytes);
        return "{\"text\":\"" + java.util.Base64.getEncoder().encodeToString(bytes) + "\"}";
    }
    static String chunkKey(String pointer) { return PREFIX + pointer.split(":")[1] + "_0"; }
    static void reset() {
        UserConfig.getInstance(0).userId = 100;
        UserConfig.getInstance(1).userId = 101;
        UserConfig.select(0);
        Application.name = "app.test";
        helper = new CloudSettingsHelper();
        main.reset();
        CloudStorageHelper.ACCOUNT[1].reset();
        CloudSettingsHelper.preferences.values.clear();
        CloudSettingsHelper.preferences.disk.clear();
        CloudSettingsHelper.preferences.failCommit = false;
        SettingsBackupHelper.export = "{\"version\":\"new\"}";
        SettingsBackupHelper.imported = null;
        SettingsBackupHelper.exportedSecrets = SettingsBackupHelper.importedSecrets = false;
        SettingsBackupHelper.exports = SettingsBackupHelper.imports = 0;
        SettingsBackupHelper.rollbackIncomplete = null;
    }

    static void interruptedUploads() {
        reset();
        legacy();
        SettingsBackupHelper.export = largeJSON();
        main.secondChunkFails = true;
        check(!upload().ok(), "interrupted upload accepted");
        check(!main.remote.containsKey(MANIFEST), "published without all chunks");
        check(main.remote.get("neko_settings_0").equals(OLD), "legacy overwritten");
        check(restore().ok() && OLD.equals(SettingsBackupHelper.imported), "old legacy backup not restored");

        main.secondChunkFails = false;
        check(upload().ok(), "complete upload rejected");
        String initial = main.remote.get(MANIFEST);
        String previous = SettingsBackupHelper.export;
        check(main.writes.get(main.writes.size()-1).equals(MANIFEST), "manifest was not written last");
        main.secondChunkFails = true;
        main.chunkRequests = 0;
        SettingsBackupHelper.export = previous.replace("text", "another");
        check(!upload().ok(), "failed replacement accepted");
        check(initial.equals(main.remote.get(MANIFEST)), "failed upload replaced committed pointer");
        check(restore().ok() && previous.equals(SettingsBackupHelper.imported), "previous v2 backup damaged");
        main.secondChunkFails = false;
        main.silentlyDiscardChunk = true;
        check(!upload().ok() && initial.equals(main.remote.get(MANIFEST)), "unreadable acknowledged chunks published");
        main.silentlyDiscardChunk = false;
        main.loseManifestAck = true;
        check(!upload().ok(), "ambiguous manifest falsely confirmed");
        check(!initial.equals(main.remote.get(MANIFEST)), "mock didn't commit pointer");
        check(restore().ok() && SettingsBackupHelper.export.equals(SettingsBackupHelper.imported),
                "possibly committed generation cleaned up");
    }

    static void invalidManifestAndLegacy() {
        reset();
        legacy();
        check(restore().ok(), "plain legacy not restored");
        var date = new long[]{0};
        helper.fetchCloudSyncedDate(value -> date[0] = value);
        drain();
        check(date[0] == 1234, "legacy date");
        main.remote.remove("neko_settings");
        check(!restore().ok(), "legacy without count accepted");
        legacy();
        main.remote.put(MANIFEST, "2:invalid");
        int imports = SettingsBackupHelper.imports;
        check(!restore().ok() && imports == SettingsBackupHelper.imports, "damaged pointer silently fell back");
        main.remote.remove(MANIFEST);
        check(upload().ok(), "v2 setup");
        String manifest = main.remote.get(MANIFEST);
        String key = chunkKey(manifest), old = main.remote.get(key);
        main.remote.put(key, (old.charAt(0) == 'A' ? "B" : "A") + old.substring(1));
        check(!restore().ok() && imports == SettingsBackupHelper.imports, "digest mismatch accepted");
        main.remote.put(key, old.substring(1));
        check(!restore().ok() && imports == SettingsBackupHelper.imports, "truncated chunk accepted");
        main.remote.put(key, old);
        check(restore().ok() && SettingsBackupHelper.imported.equals(SettingsBackupHelper.export), "valid transport rejected");

        Outcome raced = new Outcome();
        helper.restore(raced);
        step(); // Fetch descriptor and schedule its chunks.
        main.remote.put(MANIFEST, "deleted_v2:11111111111111111111111111111111");
        imports = SettingsBackupHelper.imports;
        drain();
        check(!raced.ok() && imports == SettingsBackupHelper.imports, "stale manifest applied");
    }

    static void accountAndConsent() {
        reset();
        CloudSettingsHelper.preferences.putBoolean("auto_sync", true).putBoolean("include_api_keys", true);
        check(!helper.isAutoSync() && !helper.isIncludeApiKeys(), "unowned legacy consent transferred");
        helper.setAutoSync(true);
        helper.setIncludeApiKeys(true);
        check(helper.isAutoSync() && helper.isIncludeApiKeys(), "explicit opt-in not recorded");
        SettingsBackupHelper.export = largeJSON();
        Outcome interrupted = new Outcome(), parallel = new Outcome();
        helper.sync(interrupted);
        helper.restore(parallel);
        check(!parallel.ok() && "CLOUD_BACKUP_BUSY".equals(parallel.error), "local overlap");
        step(); // Read old pointer.
        step(); // Read quota; first old-account chunk is already in flight.
        UserConfig.select(1);
        check(!helper.isAutoSync() && !helper.isIncludeApiKeys(), "consent transferred accounts");
        UserConfig.select(0);
        drain();
        check(!interrupted.ok() && !main.remote.containsKey(MANIFEST), "switched-away upload published");
        check(CloudStorageHelper.ACCOUNT[1].remote.isEmpty(), "different account mutated");
        check(SettingsBackupHelper.exportedSecrets, "own explicit consent not honored");

        Outcome revoked = new Outcome();
        helper.sync(revoked);
        helper.setIncludeApiKeys(false);
        drain();
        check(!revoked.ok() && !main.remote.containsKey(MANIFEST), "revoked credentials can be published");
        check(upload().ok() && !SettingsBackupHelper.exportedSecrets, "manual nonsecret backup");
        helper.setIncludeApiKeys(true);
        Outcome input = new Outcome();
        helper.restore(input);
        helper.setIncludeApiKeys(false);
        drain();
        check(input.ok() && !SettingsBackupHelper.importedSecrets, "revoked credentials can be imported");

        int exports = SettingsBackupHelper.exports;
        helper.doAutoSync();
        UserConfig.select(1);
        UserConfig.select(0);
        helper.handler.step();
        drain();
        check(SettingsBackupHelper.exports == exports, "stale scheduled backup executed");
        helper.doAutoSync();
        helper.setAutoSync(false);
        check(helper.handler.jobs.isEmpty(), "pending auto-upload survived disabling consent");
        UserConfig.getInstance(0).userId = 999;
        check(helper.getLocalSyncedDate() < 0 && helper.getCloudSyncedDate() < 0, "sync date leaked to reused account slot");
    }

    static void quotaAndDelete() {
        reset();
        legacy();
        check(upload().ok(), "initial upload");
        String first = chunkKey(main.remote.get(MANIFEST));
        check(upload().ok() && !main.remote.containsKey(first), "known replaced generation not reclaimed");
        String unknown = PREFIX + "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa_0";
        main.remote.put(unknown, "unknown");
        main.remote.put("neko_settings_other_feature", "unrelated");
        Outcome deleted = erase();
        check(!deleted.ok() && "CLOUD_BACKUP_DELETE_INCOMPLETE".equals(deleted.error), "false complete deletion");
        check(main.remote.containsKey(unknown), "unknown active generation was removed");
        check(main.remote.containsKey("neko_settings_other_feature"), "unrelated data removed");
        check(!main.remote.containsKey("neko_settings_0") && !restore().ok(), "deletion reactivated legacy data");
        main.remote.remove(unknown);
        check(upload().ok() && erase().ok(), "ordinary deletion did not complete");
        check(!restore().ok(), "deleted backup restored");

        reset();
        for (int i = 0; i < 16; i++) main.remote.put(String.format(PREFIX + "%032x_0", i), "other");
        check(!upload().ok() && main.writes.isEmpty(), "generation quota did not refuse before writes");
        reset();
        legacy();
        main.ignoreDelete = true;
        check(!erase().ok() && !restore().ok(), "unconfirmed physical deletion reported or legacy resurrected");
    }

    static final class Entry {
        static final int IDLE = 0, RESTORING = 2;
        int state = IDLE;
        boolean isFinished;
        String lastError, lastAlert;
        final int autoSyncRow = 0, apiKeysRow = 1, uploadRow = 2, restoreRow = 3, clearRow = 4;
        final int boundAccount = UserConfig.selectedAccount, currentAccount = boundAccount;
        final long boundUser = UserConfig.getInstance(boundAccount).getClientUserId();
        final int boundLogin = UserConfig.getInstance(boundAccount).loginTime;
        boolean cloudDateLoaded;
        Outcome last;
        CloudSettingsHelper helper() { return helper; }
        void confirmUpload() { last = upload(); }
        void confirmRestore() { restore(); drain(); }
        void confirmClear() { last = erase(); }
        void refresh() {
            helper.fetchCloudSyncedDate(date -> cloudDateLoaded = true);
            drain();
        }
        void tap(int row) { onItemClick(new View(), row, 0, 0); }
        void setState(int state) { this.state = state; }
        Context getParentActivity() { return new Context(); }
        Object getResourceProvider() { return null; }
        void showError(int title, String error) { lastError = error; }
        void showDialog(AlertDialog dialog) { lastAlert = dialog.message; }
        void refreshCloudDate() { helper.fetchCloudSyncedDate(date -> cloudDateLoaded = true); }

        // REAL_ACTIVITY
    }
    static class View {}
    static final class TextCheckCell extends View { void setChecked(boolean value) {} }

    static void receiptCommitFailureBeforePointer() {
        for (boolean crash : new boolean[]{false, true}) {
            reset();
            Outcome failed = new Outcome();
            helper.sync(failed);
            step(); // Read previous manifest.
            step(); // Read quota; WRITING receipt is committed.
            step(); // First chunk stored; verify read queued.
            CloudSettingsHelper.preferences.failCommit = true;
            drain();
            check(!failed.ok() && "CLOUD_BACKUP_RECEIPT_FAILED".equals(failed.error)
                    && !main.remote.containsKey(MANIFEST), "PUBLISHING failure should never dispatch pointer");
            // SharedPreferences applies edits to memory even when commit returns false.
            check(CloudSettingsHelper.preferences.getString("authored_receipts_100", "").startsWith("WRITING|"),
                    "failed publication receipt left the local memory marked PUBLISHING");
            if (crash) {
                CloudSettingsHelper.preferences.crash();
                helper = new CloudSettingsHelper();
            }
            CloudSettingsHelper.preferences.failCommit = false;
            check(erase().ok(), "never-sent PUBLISHING receipt prevented deleting safe authored data");
        }
    }

    static void durableAuthorship() {
        reset();
        check(upload().ok(), "upload A");
        String a = chunkKey(main.remote.get(MANIFEST));
        main.loseManifestAck = true;
        check(!upload().ok(), "mock B lost ACK");
        String b = chunkKey(main.remote.get(MANIFEST));
        check(!a.equals(b), "B not published");
        main.loseManifestAck = false;
        // A new helper stands in for another process reading only committed durable preferences.
        CloudSettingsHelper.preferences.crash();
        helper = new CloudSettingsHelper();
        check(upload().ok(), "upload C");
        check(!main.remote.containsKey(a) && !main.remote.containsKey(b), "lost old authored receipt across ACK failure");
        check(erase().ok(), "known old generation residue blocked clear");

        reset();
        check(upload().ok(), "committed backup before interrupted process");
        String current = main.remote.get(MANIFEST);
        String committed = chunkKey(current);
        Outcome dead = new Outcome();
        SettingsBackupHelper.export = largeJSON();
        helper.sync(dead);
        step(); // Read previous manifest.
        step(); // Read quota.
        step(); // First new chunk sent and stored; no new manifest committed.
        // Another process does not receive callbacks queued to the dead process.
        CloudStorageHelper.queue.clear();
        CloudSettingsHelper.preferences.crash();
        helper = new CloudSettingsHelper();
        check(current.equals(main.remote.get(MANIFEST)), "partial generation changed pointer");
        check(restore().ok(), "committed data lost on interruption");
        check(main.remote.containsKey(committed), "committed data reclaimed");
        check(upload().ok(), "new upload after interruption");
        check(erase().ok(), "durable writing receipt lost across process death");

        reset();
        CloudSettingsHelper.preferences.failCommit = true;
        check(!upload().ok() && main.writes.isEmpty(), "first chunk sent before durable receipt");

        reset();
        check(upload().ok(), "fixture before delayed pointer");
        main.deferManifest = true;
        check(!upload().ok(), "mock deferred pointer acknowledged");
        String delayed = main.deferredManifest;
        String unknown = chunkKey(delayed);
        String content = SettingsBackupHelper.export;
        check(main.remote.containsKey(unknown), "delayed upload chunk missing");
        main.deferManifest = false;
        SettingsBackupHelper.export = "{\"version\":\"newer\"}";
        check(upload().ok() && main.remote.containsKey(unknown), "possibly active generation prematurely collected");
        check(!erase().ok() && main.remote.containsKey(unknown), "ambiguous pending generation deleted");
        main.remote.put(MANIFEST, delayed); // Candidate can still become current without CAS or a delivery barrier.
        check(restore().ok() && content.equals(SettingsBackupHelper.imported), "late pointer lost its data");
        check(erase().ok(), "observed delayed generation not reclaimable");
        reset();
        Application.name = "app.test:nagramx";
        helper = new CloudSettingsHelper();
        check(!upload().ok() && main.writes.isEmpty(), "non-main process started a backup writer");
    }

    static void localRestoreFailures() {
        reset();
        check(upload().ok(), "fixture upload failed");
        SettingsBackupHelper.rollbackIncomplete = false;
        Outcome failed = restore();
        check(!failed.ok() && "CLOUD_RESTORE_APPLY_FAILED".equals(failed.error), "commit error mislabeled as corrupt server data");
        SettingsBackupHelper.rollbackIncomplete = true;
        failed = restore();
        check(!failed.ok() && "CLOUD_RESTORE_ROLLBACK_INCOMPLETE".equals(failed.error), "incomplete rollback hidden");
        check(helper.getCloudBackupState() == CloudSettingsHelper.CloudBackupState.AVAILABLE, "good remote backup marked invalid");
        check(!helper.restoringCloudSettings && helper.activeOperation == null, "failed restore stuck");
        Entry screen = new Entry();
        screen.refresh();
        screen.tap(screen.restoreRow);
        check(getString(R.string.OECloudRestoreRollbackIncomplete).equals(screen.lastAlert), "no explicit local partial restore warning");
        check(!AppRestartHelper.restarted, "failed rollback caused restart");
        SettingsBackupHelper.rollbackIncomplete = false;
        screen.tap(screen.restoreRow);
        check(getString(R.string.OECloudRestoreApplyFailed).equals(screen.lastError), "local rollback success shown as corrupt data");
        SettingsBackupHelper.rollbackIncomplete = null;
        screen.tap(screen.restoreRow);
        check(AppRestartHelper.restarted, "successful UI retry did not restart");
        AppRestartHelper.restarted = false;
        check(restore().ok(), "retrying restore failed");
    }

    static void settingsEntry() {
        reset();
        Entry screen = new Entry();
        screen.refresh();
        screen.tap(screen.clearRow);
        check(screen.last == null, "cleared absent backup");
        screen.tap(screen.uploadRow);
        check(screen.last.ok(), "upload unavailable in settings");

        String pointer = main.remote.get(MANIFEST);
        CloudSettingsHelper.preferences.remove("authored_receipts_100"); // snapshot authored elsewhere
        main.loseManifestAck = true;
        screen.refresh();
        screen.tap(screen.clearRow);
        check(!screen.last.ok() && main.remote.containsKey(chunkKey(pointer)), "mock acknowledgment loss");
        main.loseManifestAck = false;
        screen.refresh();
        check(helper.getCloudBackupState() == CloudSettingsHelper.CloudBackupState.RESIDUAL, "receipt not retryable");
        screen.tap(screen.clearRow);
        check(screen.last.ok() && !main.remote.containsKey(chunkKey(pointer)), "retry lost original delete scope");

        main.remote.put(MANIFEST, "malformed");
        legacy();
        screen.refresh();
        Outcome previous = screen.last;
        screen.tap(screen.restoreRow);
        check(screen.last == previous, "invalid manifest offered for restore");
        screen.tap(screen.clearRow);
        check(screen.last.ok(), "invalid manifest could not be cleared by user");
        screen.refresh();
        check(helper.getCloudBackupState() == CloudSettingsHelper.CloudBackupState.NONE, "nothing shown after clear");
        UserConfig.select(1);
        previous = screen.last;
        screen.tap(screen.uploadRow);
        check(screen.last == previous && CloudStorageHelper.ACCOUNT[1].writes.isEmpty(), "stale activity changed accounts");
    }

    public static void main(String[] args) {
        interruptedUploads();
        invalidManifestAndLegacy();
        accountAndConsent();
        quotaAndDelete();
        settingsEntry();
        durableAuthorship();
        receiptCommitFailureBeforePointer();
        localRestoreFailures();
    }
"""


def test_cloud_backup_transport(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if os.environ.get("REQUIRE_JAVA_TESTS") == "1":
        assert javac and java, "Java compiler/runtime required"
    if not javac or not java:
        pytest.skip("JDK unavailable")
    source = HELPER.read_text(encoding="utf-8")
    fields_and_entry = source[source.index("    public static final SharedPreferences.OnSharedPreferenceChangeListener"):
                              source.index("    public static String formatSyncDate(")]
    transport = source[source.index("    public void doAutoSync()"):
                       source.index("    private String formatSyncedDate()")]
    holder = java_block(source, "private static final class InstanceHolder")
    real_helper = "static final class CloudSettingsHelper {\n" + fields_and_entry + transport + holder + "\n}\n"
    activity = ACTIVITY.read_text(encoding="utf-8")
    real_clicks = "\n".join(java_block(activity, signature) for signature in (
        "private boolean validCloudAccount(", "private boolean hasCloudCopy(",
        "private boolean hasCloudDataToClear(", "protected void onItemClick(", "private void restore()"))
    real_clicks = real_clicks.replace("CloudBackupState", "CloudSettingsHelper.CloudBackupState")
    real_clicks = real_clicks.replace("getCloudSettingsHelper.CloudBackupState", "getCloudBackupState")
    template = HARNESS.replace("// REAL_ACTIVITY", real_clicks)
    java_file = tmp_path / "CloudTransportHarness.java"
    java_file.write_text((template + real_helper + "\n}\n").replace("app.exteraless.badges.ClientAccess", "ClientAccess"),
                         encoding="utf-8")
    subprocess.run([javac, "-d", str(tmp_path), str(java_file)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "CloudTransportHarness"], check=True)
