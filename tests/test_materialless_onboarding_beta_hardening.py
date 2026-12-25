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
    assert "MaterialMotion.enabled()" in post
    assert post.index("isClientActivated()") < post.index("showStartSplash()")

def test_cloud_missing_date_or_count_is_not_exception():
    cloud = read("tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java")
    date = java_block(cloud, "public void fetchCloudSyncedDate(")
    assert "res != null" in date and "Long.parseLong(res)" in date and "isNumeric(res)" not in date
    restore = java_block(cloud, "private void restoreFromCloud(")
    assert "countStr == null" in restore and "MAX_CLOUD_CHUNKS" in restore
    assert "AndroidUtilities.isNumeric(countStr)" not in restore

def test_cloud_bounded_receipt_and_upload_ack():
    cloud = read("tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java")
    fetch = java_block(cloud, "private void fetchChunksFromCloud(")
    assert "MAX_CLOUD_PAYLOAD_CHARS" in fetch and "chunk.length()" in fetch
    decode = java_block(cloud, "private static String gzipBase64Decode(")
    assert "MAX_CLOUD_JSON_BYTES" in decode and "baos.size()" in decode
    upload = java_block(cloud, "private void syncToCloud(CloudOperation operation,")
    assert "MAX_CLOUD_PAYLOAD_CHARS" in upload
    finalize = java_block(cloud, "private void finishCloudUpload(")
    assert finalize.index("SETTINGS_ENCODING_KEY") < finalize.index("SETTINGS_CHUNKS_COUNT_KEY") < finalize.index("SETTINGS_UPDATED_AT_KEY") < finalize.index("callback.run(true")
    assert finalize.count("operation.valid()") >= 3

def test_cloud_response_schema_and_auto_sync_consent():
    storage = read("tw/nekomimi/nekogram/helpers/CloudStorageHelper.java")
    assert "JsonParser.parseString" in storage and "INVALID_RESPONSE" in storage
    assert "isString()" in storage
    cloud = read("tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java")
    schedule = java_block(cloud, "public void doAutoSync()")
    assert "new CloudOperation()" in schedule and "pendingAutoSync" in schedule
    toggle = java_block(cloud, "public void setAutoSync(")
    assert "removeCallbacks" in toggle
    assert "pendingAutoSync = null" in toggle


def test_new_settings_wizard_does_not_adopt_historical_terminal_receipt():
    host = read("app/exteraless/onboarding/MateriallessOnboardingActivity.java")
    sync = java_block(host, "private void syncImport()")
    assert "fromSettings && importId == null" in sync and "value.busy()" in sync
    assert "State.INTERRUPTED" in sync


def test_migration_metadata_never_caches_temporary_paths():
    controller = read("app/exteraless/plugins/PluginsController.java")
    install = java_block(controller, "public void installPluginForMigration(")
    assert "readPluginMetadata(source, false)" in install
    uncached = java_block(controller, "private Plugin readPluginMetadata(File f, boolean cache)")
    assert "readMigrationMetadataJson(path)" in uncached
    parser = ROOT / "TMessagesProj/src/main/python/extera_utils/metadata_parser.py"
    assert "def discard_metadata_cache(" in parser.read_text()
