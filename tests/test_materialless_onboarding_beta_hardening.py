"""Release-gating regressions found by the independent beta reviewers."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main/java"

def read(path):
    return (MAIN / path).read_text(encoding="utf-8")

def test_launcher_and_modal_cloud_gates():
    state = read("app/exteraless/onboarding/OnboardingState.java")
    assert "hasIntentPayload(intent)" in java_block(state, "public static boolean tryStart(")
    assert "hasIntentPayload(intent)" in java_block(state, "public static boolean tryResumeLogin(")
    payload = java_block(state, "static boolean hasIntentPayload(")
    assert "getClipData()" in payload and "getExtras()" in payload and "getData()" in payload
    launch = read("org/telegram/ui/LaunchActivity.java")
    handoff = java_block(launch, "public void maybeOpenOnboardingCloud(")
    assert "sheetFragmentsStack.isEmpty()" in handoff
    assert "main.hasShownSheet()" in handoff
    assert "isSwipeInProgress()" in handoff and "isInPreviewMode()" in handoff
    assert "PasscodeHelper.isAccountHidden" in handoff
    assert "getCurrentVisibleFragment()" in handoff

def test_first_run_does_not_wait_for_custom_splash():
    launch = read("org/telegram/ui/LaunchActivity.java")
    post = java_block(launch, "protected void onPostCreate(")
    assert "isClientActivated()" in post
    assert "MaterialMotion.previewAllowed()" in post
    assert post.index("isClientActivated()") < post.index("showStartSplash()")

def test_cloud_missing_date_or_count_is_not_exception():
    cloud = read("tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java")
    parse = java_block(cloud, "private static long positiveLong(")
    assert "value == null" in parse and "Long.parseLong(value)" in parse
    assert "NumberFormatException" in parse and "isNumeric" not in parse
    legacy = java_block(cloud, "private static int legacyCount(")
    assert "values == null" in legacy and "MAX_CLOUD_CHUNKS" in legacy and "positiveLong" in legacy
    date = java_block(cloud, "private void fetchCloudSyncedDate(CloudOperation operation,")
    restore = java_block(cloud, "private void restoreLegacy(")
    assert "positiveLong(legacy.get(SETTINGS_UPDATED_AT_KEY))" in date
    assert "legacyCount(legacy)" in restore and "legacy.containsKey(SETTINGS_CHUNKS_COUNT_KEY)" in restore
    assert "isNumeric(" not in date and "isNumeric(" not in restore


def test_cloud_bounded_receipt_and_upload_ack():
    cloud = read("tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java")
    fetch = java_block(cloud, "private void fetchChunksFromCloud(")
    assert "MAX_CLOUD_PAYLOAD_CHARS" in fetch and "chunk.length()" in fetch
    decode = java_block(cloud, "private static String gzipBase64Decode(")
    assert "MAX_CLOUD_JSON_BYTES" in decode and "baos.size()" in decode
    upload = java_block(cloud, "private static String prepareCloudPayload(")
    assert "MAX_CLOUD_PAYLOAD_CHARS" in upload
    chunks = java_block(cloud, "private void syncChunk(")
    assert chunks.index("fetchChunksFromCloud(") < chunks.index("finishCloudUpload(")
    encode = java_block(cloud, "private static String gzipBase64Encode(")
    assert "MAX_CLOUD_JSON_BYTES" in encode
    assert "SettingsBackupHelper.serializeCloudBackup(" in upload
    assert "gzipBase64Encode(settingsJson)" in upload
    admission = java_block(cloud, "private void syncToCloudInternal(")
    assert admission.index("SettingsBackupHelper.captureCloudBackup(") < admission.index("requestPayload(")
    finalize = java_block(cloud, "private void finishCloudUpload(")
    assert finalize.index("saveReceipts(operation, receipts)") < finalize.index("writeItem(operation, MANIFEST_KEY")
    assert finalize.index("writeItem(operation, MANIFEST_KEY") < finalize.index("readItem(operation, MANIFEST_KEY, (current") < finalize.index("done.run(true")
    assert finalize.index("!next.wire().equals(current)") < finalize.index("done.run(true")
    assert "SETTINGS_CHUNKS_COUNT_KEY" not in finalize and "SETTINGS_UPDATED_AT_KEY" not in finalize


def test_cloud_response_schema_and_auto_sync_consent():
    storage = read("tw/nekomimi/nekogram/helpers/CloudStorageHelper.java")
    assert "Strictness.STRICT" in storage and "INVALID_RESPONSE" in storage
    assert "JsonToken.STRING" in storage and "missing.remove(name)" in storage
    cloud = read("tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java")
    schedule = java_block(cloud, "public void doAutoSync()")
    assert "new CloudOperation(Kind.AUTO_UPLOAD)" in schedule and "pendingAutoSync" in schedule
    toggle = java_block(cloud, "public void setAutoSync(")
    disabled = java_block(toggle, "if (!value)")
    assert "clearPendingAutoSync()" in disabled
    assert "activeOperation.kind == Kind.AUTO_UPLOAD" in disabled
    assert "activeOperation.session == operation.session" in disabled
    assert "activeOperation.autoSyncRevoked = true" in disabled
    refusal = java_block(cloud, "private String uploadRefusal(")
    dispatch = java_block(cloud, "boolean dispatch()")
    publish = java_block(cloud, "private void finishCloudUpload(")
    assert "operation.autoSyncRevoked" in refusal and 'operation.allowed("auto_sync")' in refusal
    assert dispatch.index("uploadRefusal(operation)") < dispatch.index("gate.dispatch(")
    assert "writeItem(operation, MANIFEST_KEY, next.wire(), true" in publish
    clear = java_block(cloud, "private void clearPendingAutoSync(")
    assert "removeCallbacks" in clear and "pendingAutoSync = null" in clear


def test_new_settings_wizard_does_not_adopt_historical_terminal_receipt():
    host = read("app/exteraless/onboarding/MateriallessOnboardingActivity.java")
    sync = java_block(host, "private void syncImport()")
    assert "fromSettings && importId == null" in sync and "value.busy()" in sync
    assert "State.INTERRUPTED" in sync


def test_migration_metadata_never_caches_temporary_paths():
    controller = read("app/exteraless/plugins/PluginsController.java")
    install = java_block(controller, "public void installPluginForMigration(")
    assert "readPluginMetadata(staged, false)" in install
    assert install.index("copyFile(source, staged)") < install.index("readPluginMetadata(staged, false)")
    assert "matchesReview(staged, stagedDigest)" in install
    assert "lifecycleMutation.tryLock()" in install and "publishMigration(staged, dest)" in install
    uncached = java_block(controller, "private Plugin readPluginMetadata(File f, boolean cache)")
    assert "readMigrationMetadataJson(path)" in uncached
    parser = ROOT / "TMessagesProj/src/main/python/extera_utils/metadata_parser.py"
    assert "def discard_metadata_cache(" in parser.read_text()
