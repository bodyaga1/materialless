import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/** Independent wire/legacy compatibility contract on the real cloud helper and fake storage. */
public class CloudPayloadCompatibilityFixture {
    static final CloudSettingsHelper helper = CloudIntegrationAudit.helper;
    static final int CHUNK = 3000; // Existing published wire format, not a reflected production constant.
    static final String ENCODING = "gzip_base64_v1";
    static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static void eq(Object actual, Object expected, String message) {
        if (!java.util.Objects.equals(actual, expected)) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }
    static String snapshot() {
        // UTF-8 includes Cyrillic and a surrogate pair. Entropy from the
        // existing synthetic fixture makes this a genuinely multi-chunk upload.
        String random = CloudIntegrationAudit.fixture(181, 14_400);
        return "{\"mainconfig\":{\"lang_code\":\"ru\",\"autoNightCityName\":\"Москва 😀\",\"bubbleRadius\":17}," + random.substring(1);
    }
    static String legacyGzip(String text) throws Exception {
        // The pre-change wire format is standard GZIP UTF-8 + standard Base64,
        // no wrapping. This reference does not invoke any production codec.
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
            gzip.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return Base64.getEncoder().encodeToString(output.toByteArray());
    }
    static void mainThread(String what) {
        require(Looper.myLooper() == Looper.getMainLooper(), what + " must run on UI/main thread");
    }
    static Utilities.Callback2<Boolean,String> callback(List<CloudIntegrationAudit.Result> results) {
        return (ok, error) -> {
            mainThread("cloud completion");
            results.add(new CloudIntegrationAudit.Result(ok, error));
        };
    }
    static void seed(Map<String,String> backing, String payload, String encoding) {
        int count = (payload.length() + CHUNK - 1) / CHUNK;
        backing.put("neko_settings", Integer.toString(count));
        backing.put("neko_settings_updated_at", "1700000000000");
        if (encoding != null) backing.put("neko_settings_encoding", encoding);
        else backing.remove("neko_settings_encoding");
        for (int i = 0; i < count; i++) {
            backing.put("neko_settings_" + i, payload.substring(i * CHUNK, Math.min(payload.length(), (i + 1) * CHUNK)));
        }
    }
    static void checkWire(CloudStorageHelper storage, String text) throws Exception {
        String expected = legacyGzip(text);
        int count = (expected.length() + CHUNK - 1) / CHUNK;
        require(count > 1, "multi-chunk fixture expected");
        String[] manifest=storage.backing.get(CloudIntegrationAudit.MANIFEST).split(":");
        eq(manifest[0],"2","v2 publication pointer");
        eq(manifest[4],ENCODING,"gzip/base64 format retained");
        eq(manifest[2],Integer.toString(count),"exact chunk count");
        eq(manifest[3],Integer.toString(expected.length()),"exact payload length");
        StringBuilder reconstructed = new StringBuilder();
        for (int i = 0; i < count; i++) {
            String expectedChunk = expected.substring(i * CHUNK, Math.min(expected.length(), (i + 1) * CHUNK));
            String chunk = storage.backing.get(CloudIntegrationAudit.PREFIX+manifest[1]+"_"+i);
            eq(chunk, expectedChunk, "wire bytes at ordered chunk " + i);
            reconstructed.append(chunk);
        }
        eq(reconstructed.toString(), expected, "wire payload identical to pre-change codec");
        require(Long.parseLong(manifest[6]) > 0, "manifest timestamp retained");
    }
    static void uploadWire() throws Exception {
        String text = snapshot();
        var storage = CloudStorageHelper.getInstance(0);
        storage.backing.put("unrelated", "keep me");
        SettingsBackupHelper.current = text;
        var results = new ArrayList<CloudIntegrationAudit.Result>();
        helper.sync(callback(results));
        CloudIntegrationAudit.runQueued();
        storage.ackAll();
        CloudIntegrationAudit.runQueued();
        CloudIntegrationAudit.result(results, true, "upload of same UTF-8 payload");
        checkWire(storage, text);
        eq(storage.backing.get("unrelated"), "keep me", "unrelated cloud key unaffected");
        results.clear();
        SettingsBackupHelper.onImport = () -> mainThread("preference apply");
        helper.restore(callback(results));
        CloudIntegrationAudit.runQueued();
        CloudIntegrationAudit.result(results, true, "fresh gzip backup restores");
        eq(SettingsBackupHelper.imported, text, "exact UTF-8 JSON restored");
    }
    static void legacyRestore(String encoding) throws Exception {
        String text = snapshot();
        var storage = CloudStorageHelper.getInstance(0);
        seed(storage.backing, ENCODING.equals(encoding) ? legacyGzip(text) : text, encoding);
        var results = new ArrayList<CloudIntegrationAudit.Result>();
        long before = helper.getLocalSyncedDate();
        int[] applies = {0};
        SettingsBackupHelper.onImport = () -> {
            mainThread("legacy preference apply");
            applies[0]++;
        };
        helper.restore(callback(results));
        CloudIntegrationAudit.runQueued();
        if (encoding != null && !ENCODING.equals(encoding)) {
            CloudIntegrationAudit.result(results,false,"unrecognized legacy encoding must not be interpreted as plaintext");
            require(applies[0]==0&&helper.getLocalSyncedDate()==before&&storage.attemptedWrites.isEmpty(),
                    "unsupported encoding has no local or remote effects");
            return;
        }
        CloudIntegrationAudit.result(results, true, "legacy restore succeeds for " + encoding);
        eq(SettingsBackupHelper.imported, text, "legacy payload is not reserialized or truncated");
        eq(applies[0], 1, "legacy preference apply exactly once");
        require(helper.getLocalSyncedDate() > 0 && helper.getLocalSyncedDate() >= before,
                "successful legacy restore publishes local timestamp");
        require(storage.pending.isEmpty() && storage.attemptedWrites.isEmpty(), "restore does not rewrite legacy backup in cloud");
    }
    static void queuedUploadConsent() throws Exception {
        var storage = CloudStorageHelper.getInstance(0);
        String text = snapshot();
        SettingsBackupHelper.current = text;
        helper.setIncludeApiKeys(false);
        var results = new ArrayList<CloudIntegrationAudit.Result>();
        int before = SettingsBackupHelper.snapshotCount;
        int beforeSerialization = SettingsBackupHelper.serializationCount;
        FakeWorker.defer = true;
        helper.sync(callback(results));
        CloudIntegrationAudit.runQueued();
        eq(SettingsBackupHelper.snapshotCount, before + 1, "one filtered snapshot captured at admission");
        eq(SettingsBackupHelper.serializationCount, beforeSerialization, "heavy backup serialization deferred from main");
        require(FakeWorker.pending.size() == 1 && storage.pending.isEmpty(), "one local prep, no cloud write before worker");
        require(results.isEmpty(), "local prep is not upload completion");
        // An edit and enabling API keys after admission must not broaden the
        // immutable snapshot already handed to the worker.
        helper.setIncludeApiKeys(true);
        SettingsBackupHelper.current = CloudIntegrationAudit.fixture(182);
        FakeWorker.runFirst();
        eq(SettingsBackupHelper.snapshotCount, before + 1, "worker never recaptures changed settings");
        eq(SettingsBackupHelper.serializationCount, beforeSerialization + 1, "one serialization produced on worker");
        eq(SettingsBackupHelper.lastIncludeApiKeys, false, "operation retains admitted API-key inclusion choice");
        require(storage.pending.isEmpty() && results.isEmpty(), "worker must marshal result back before transport/UI");
        FakeWorker.defer = false;
        CloudIntegrationAudit.runQueued();
        storage.ackAll();
        CloudIntegrationAudit.runQueued();
        CloudIntegrationAudit.result(results, true, "admitted local preparation uploads and verifies");
        checkWire(storage, text);
    }
    static void revokedUploadConsent(boolean awaitDispatch, boolean reenable) throws Exception {
        var storage = CloudStorageHelper.getInstance(0);
        String text = snapshot();
        SettingsBackupHelper.current = text;
        helper.setIncludeApiKeys(true);
        long previous = helper.getLocalSyncedDate();
        var results = new ArrayList<CloudIntegrationAudit.Result>();
        FakeWorker.defer = true;
        helper.sync(callback(results));
        CloudIntegrationAudit.runQueued();
        require(FakeWorker.pending.size() == 1 && storage.pending.isEmpty(), "credential option initially admitted, no write yet");
        if (awaitDispatch) {
            // Prepare with the admitted setting, then stop in the fake transport's
            // pre-dispatch/bot lookup stage: ownership exists but nothing was sent.
            storage.deferDispatch = true;
            FakeWorker.runFirst();
            eq(SettingsBackupHelper.lastIncludeApiKeys, true, "original consent used only in local preparation");
            CloudIntegrationAudit.runQueued();
            require(storage.lateDispatch.size() == 1 && storage.pending.isEmpty(), "first request not physically dispatched yet");
        }
        helper.setIncludeApiKeys(false);
        if (reenable) helper.setIncludeApiKeys(true);
        if (awaitDispatch) {
            storage.deferDispatch = false;
            storage.lateDispatch.removeFirst().run();
        } else if (!FakeWorker.pending.isEmpty()) {
            FakeWorker.runFirst();
        }
        FakeWorker.defer = false;
        CloudIntegrationAudit.runQueued();
        CloudIntegrationAudit.result(results, false, "revoked API-key consent aborts upload before any physical write");
        eq(results.get(0).error(), LocaleController.getString(R.string.CloudConfigApiKeysChanged), "localized revoked-consent reason");
        require(storage.pending.isEmpty() && storage.attemptedWrites.isEmpty(), "no cloud mutation after revocation");
        eq(helper.getLocalSyncedDate(), previous, "revocation does not publish sync date");
        // An explicitly new operation may use the current setting; re-enabling
        // must never revive the already revoked in-flight snapshot.
        helper.setIncludeApiKeys(false);
        var retry = new ArrayList<CloudIntegrationAudit.Result>();
        helper.sync(callback(retry));
        CloudIntegrationAudit.runQueued();
        storage.ackAll();
        CloudIntegrationAudit.runQueued();
        CloudIntegrationAudit.result(retry, true, "no uncertainty fence after pre-dispatch revocation");
        eq(SettingsBackupHelper.lastIncludeApiKeys, false, "explicit retry uses current privacy option");
        checkWire(storage, text);
    }
    static void staleAfterDecode() throws Exception {
        var storage = CloudStorageHelper.getInstance(0);
        String text = snapshot();
        seed(storage.backing, legacyGzip(text), ENCODING);
        long oldDate = helper.getLocalSyncedDate();
        long persisted = ApplicationLoader.applicationContext.prefs.getLong("updated_at_0_101_1", -1L);
        var results = new ArrayList<CloudIntegrationAudit.Result>();
        FakeWorker.defer = true;
        helper.restore(callback(results));
        CloudIntegrationAudit.runQueued();
        require(FakeWorker.pending.size() == 1, "decode/parse queued locally after cloud reads");
        require(results.isEmpty() && SettingsBackupHelper.imported == null, "queued decode cannot apply settings");
        FakeWorker.runFirst();
        require(results.isEmpty() && SettingsBackupHelper.imported == null, "parsed worker result still waits for main apply");
        UserConfig.selectedAccount = 1;
        FakeWorker.defer = false;
        CloudIntegrationAudit.runQueued();
        CloudIntegrationAudit.result(results, false, "switch account after worker before main apply");
        require(SettingsBackupHelper.imported == null, "old-account decode never applies preferences");
        eq(helper.getLocalSyncedDate(), oldDate, "stale restore must not advance date");
        eq(ApplicationLoader.applicationContext.prefs.getLong("updated_at_0_101_1", -1L), persisted, "stale restore never persists date");
        UserConfig.selectedAccount = 0;
        var retried = new ArrayList<CloudIntegrationAudit.Result>();
        SettingsBackupHelper.onImport = () -> mainThread("retried preference apply");
        helper.restore(callback(retried));
        CloudIntegrationAudit.runQueued();
        CloudIntegrationAudit.result(retried, true, "fresh restore allowed without stale fence");
        eq(SettingsBackupHelper.imported, text, "new account-bound operation restores exact payload");
    }
    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "upload-wire": uploadWire(); break;
            case "legacy-plain": legacyRestore(null); break;
            case "legacy-gzip": legacyRestore(ENCODING); break;
            case "legacy-other-marker": legacyRestore("legacy-plain"); break;
            case "queued-upload-consent": queuedUploadConsent(); break;
            case "stale-after-decode": staleAfterDecode(); break;
            case "revoked-before-worker": revokedUploadConsent(false, false); break;
            case "revoked-before-dispatch": revokedUploadConsent(true, false); break;
            case "revoked-then-reenabled": revokedUploadConsent(true, true); break;
            default: throw new AssertionError(args[0]);
        }
    }
}
