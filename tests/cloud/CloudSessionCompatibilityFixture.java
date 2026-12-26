import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Normal same-session compatibility and new-session cache isolation on the real cloud helper. */
public class CloudSessionCompatibilityFixture {
    static final CloudSettingsHelper helper = CloudIntegrationAudit.helper;
    static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static void eq(Object actual, Object expected, String message) {
        if (!Objects.equals(actual, expected)) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }
    static void drain() { CloudIntegrationAudit.runQueued(); }
    static void success(List<CloudIntegrationAudit.Result> result, String detail) {
        CloudIntegrationAudit.result(result, true, detail);
    }
    static void fetchDate(long expected, String detail) {
        var dates = new ArrayList<Long>();
        helper.fetchCloudSyncedDate(dates::add);
        drain();
        eq(dates, List.of(expected), detail + " callback");
        eq(helper.getCloudSyncedDate(), expected, detail + " cache");
    }
    static void finishUpload(CloudStorageHelper storage, List<CloudIntegrationAudit.Result> results) {
        FakeWorker.defer = false;
        drain();
        require(storage.pending.size() == 1, "one first cloud mutation after local preparation");
        storage.ackAll();
        drain();
        success(results, "same-session upload completes normally");
    }

    static void profileRefreshUpload() {
        var account = UserConfig.getInstance(0);
        var original = account.getAccountSession();
        var storage = CloudStorageHelper.getInstance(0);
        String snapshot = CloudIntegrationAudit.fixture(901);
        SettingsBackupHelper.current = snapshot;
        var results = new ArrayList<CloudIntegrationAudit.Result>();

        FakeWorker.defer = true;
        helper.sync(CloudIntegrationAudit.collect(results));
        drain();
        require(FakeWorker.pending.size() == 1 && storage.pending.isEmpty(), "upload waiting on local payload preparation");

        UserConfig.profileRefresh(0);
        require(account.matchesAccountSession(original), "same UID profile refresh must preserve logical auth session");
        FakeWorker.runFirst();
        require(results.isEmpty() && storage.pending.isEmpty(), "worker completion still marshaled to main");
        finishUpload(storage, results);

        // A normal avatar/name/premium refresh after upload is not a relogin
        // and must not drop the confirmed remote cache either.
        long savedDate = helper.getCloudSyncedDate();
        require(savedDate > 0, "verified upload established remote status");
        UserConfig.profileRefresh(0);
        eq(helper.getCloudSyncedDate(), savedDate, "same-user profile refresh keeps known remote status");

        var restored = new ArrayList<CloudIntegrationAudit.Result>();
        helper.restore(CloudIntegrationAudit.collect(restored));
        drain();
        success(restored, "verified upload remains restorable after profile refresh");
        eq(SettingsBackupHelper.imported, snapshot, "same-session restored exactly the originally captured settings");
    }

    static void temporarySelectionSwitch() throws Exception {
        var account0 = UserConfig.getInstance(0);
        var account1 = UserConfig.getInstance(1);
        var token0 = account0.getAccountSession();
        var token1 = account1.getAccountSession();
        var storage0 = CloudStorageHelper.getInstance(0);
        var storage1 = CloudStorageHelper.getInstance(1);
        String snapshot = CloudIntegrationAudit.fixture(902);
        CloudIntegrationAudit.seedKnownCloudDate(storage0, snapshot);

        FakeWorker.defer = true;
        var restored = new ArrayList<CloudIntegrationAudit.Result>();
        helper.restore(CloudIntegrationAudit.collect(restored));
        drain();
        require(FakeWorker.pending.size() == 1, "restore queued for local decode");

        UserConfig.select(1);
        require(account0.matchesAccountSession(token0) && account1.matchesAccountSession(token1),
                "changing selected account does not invalidate either authenticated session");
        eq(helper.getCloudSyncedDate(), 0L, "other account does not inherit selected account cached date");
        FakeWorker.runFirst();
        require(restored.isEmpty() && SettingsBackupHelper.imported == null,
                "worker cannot apply settings even while selection is elsewhere");
        require(storage1.pending.isEmpty() && storage1.readCount == 0,
                "old account's queued local decode cannot touch selected account's transport");

        // Selection is not logout, but beta deliberately invalidates work captured before
        // a selection change. Returning requires a fresh restore from the same authorized UID.
        UserConfig.select(0);
        UserConfig.profileRefresh(0);
        require(account0.matchesAccountSession(token0), "returning to the same session preserves identity");
        FakeWorker.defer = false;
        drain();
        CloudIntegrationAudit.result(restored,false,"switch away-and-back still expires the earlier operation");
        eq(SettingsBackupHelper.importCount,0,"old operation must not touch the new selection epoch");
        restored.clear();
        helper.restore(CloudIntegrationAudit.collect(restored));drain();
        success(restored,"same authenticated account can intentionally start a new restore after returning");
        eq(SettingsBackupHelper.imported,snapshot,"fresh same-session operation receives its snapshot");
        eq(SettingsBackupHelper.importCount,1,"only the explicit fresh operation applies");
    }

    static void independentSameUidSlotCaches() {
        // Two account slots may carry the same UID. Cache entries are session
        // observations, not a UID-global copy of a previous slot's status read.
        // The fake status responses model observations made at different times,
        // not distinct real remote databases for one account.
        UserConfig.ids[1] = UserConfig.ids[0];
        UserConfig.relogin(1);
        var session0 = UserConfig.getInstance(0).getAccountSession();
        var session1 = UserConfig.getInstance(1).getAccountSession();
        require(session0.userId == session1.userId, "fixture uses identical uid in both slots");
        require(!UserConfig.getInstance(1).matchesAccountSession(session0), "slots retain independent session identity");

        CloudStorageHelper.getInstance(0).backing.put("neko_settings","1");
        CloudStorageHelper.getInstance(0).backing.put("neko_settings_updated_at", "1111");
        fetchDate(1111L, "slot zero initial status");
        UserConfig.selectedAccount = 1;
        eq(helper.getCloudSyncedDate(), 0L, "never trust a date from another slot's session");
        CloudStorageHelper.getInstance(1).backing.put("neko_settings","1");
        CloudStorageHelper.getInstance(1).backing.put("neko_settings_updated_at", "2222");
        fetchDate(2222L, "slot one observed status");

        UserConfig.selectedAccount = 0;
        eq(helper.getCloudSyncedDate(), 1111L, "same-UID slot switching keeps separately owned cache");
        UserConfig.profileRefresh(0);
        eq(helper.getCloudSyncedDate(), 1111L, "ordinary profile update does not invalidate its cache");

        UserConfig.relogin(0);
        require(!UserConfig.getInstance(0).matchesAccountSession(session0), "same-UID relog replaced slot-zero session");
        require(UserConfig.getInstance(1).matchesAccountSession(session1), "other slot session unaffected by relog");
        eq(helper.getCloudSyncedDate(), 0L, "same UID new auth session must not adopt a prior cache observation");
        UserConfig.selectedAccount = 1;
        eq(helper.getCloudSyncedDate(), 2222L, "recycled neighboring slot does not erase valid cache");
        UserConfig.selectedAccount = 0;

        CloudStorageHelper.getInstance(0).backing.put("neko_settings_updated_at", "3333");
        fetchDate(3333L, "fresh status explicitly read for new session");
        UserConfig.selectedAccount = 1;
        eq(helper.getCloudSyncedDate(), 2222L, "new slot-zero observation cannot overwrite slot-one cache");
    }

    static void freshSameUidSessionRestore() throws Exception {
        var storage = CloudStorageHelper.getInstance(0);
        var original = UserConfig.getInstance(0).getAccountSession();
        String snapshot = CloudIntegrationAudit.fixture(903);
        CloudIntegrationAudit.seedKnownCloudDate(storage, snapshot);
        UserConfig.relogin(0);
        require(!UserConfig.getInstance(0).matchesAccountSession(original), "fresh login replaces former session");
        eq(helper.getCloudSyncedDate(), 0L, "a completed old status is not implicitly valid in a fresh session");

        // The remote backup is still owned by this Telegram UID. A new
        // operation must be able to read it normally; token checks must not
        // permanently quarantine a harmless prior completed status request.
        var restored = new ArrayList<CloudIntegrationAudit.Result>();
        helper.restore(CloudIntegrationAudit.collect(restored));
        drain();
        success(restored, "new same-UID authenticated session can restore that user's backup");
        eq(SettingsBackupHelper.imported, snapshot, "new session reads the legacy gzip backup");
        eq(SettingsBackupHelper.importCount, 1, "fresh-session preferences applied exactly once");
        require(storage.pending.isEmpty(), "read-only restore never modifies cloud storage");
        fetchDate(1234L, "new session refreshes remote status normally");

        // A subsequent deliberate upload is equally valid, demonstrating the
        // gate was not left stuck by a clean session transition.
        String next = CloudIntegrationAudit.fixture(904);
        SettingsBackupHelper.current = next;
        var uploaded = new ArrayList<CloudIntegrationAudit.Result>();
        helper.sync(CloudIntegrationAudit.collect(uploaded));
        drain();
        storage.ackAll();
        drain();
        success(uploaded, "new session syncs and verifies normally");
        require(helper.getCloudSyncedDate() > 0, "fresh session now owns verified upload status");
    }

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "profile-refresh-upload": profileRefreshUpload(); break;
            case "temporary-selection-switch": temporarySelectionSwitch(); break;
            case "same-uid-slots-cache": independentSameUidSlotCaches(); break;
            case "fresh-session-restore": freshSameUidSessionRestore(); break;
            default: throw new AssertionError(args[0]);
        }
    }
}
