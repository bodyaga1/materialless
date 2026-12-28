"""Run actual settings import/check methods with deterministic JVM preference fakes."""
from pathlib import Path
import os
import re
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
BASE = JAVA / "tw/nekomimi/nekogram/helpers"
FIXTURE = ROOT / "tests/settings/SettingsBackupRestoreFixture.java"
METHODS = (
    "private static boolean portableFont(",
    "private static boolean isPortableFontEntry(",
    "private static boolean isCompatibleRestoredValue(",
    "public static void importSettings(JsonObject configJson)",
    "public static void importCloudSettings(JsonObject configJson)",
    "static synchronized void applyCloudSettings(",
    "public static final class CloudRestoreException",
    "static final class CloudNoSupportedSettingsException",
    "private static boolean validCloudValue(",
    "private static boolean validCloudFont(",
    "private static void putPreference(",
    "private static SharedPreferences preferences(",
    "public enum LocalRestoreResult",
    "public static void importLocalSettings(",
    "private static int importPreferenceSections(",
    "private static boolean isCompatibleConfigValue(",
    "private static boolean isDeviceSpecificPushKey(",
)


# Keep typed preference/storage test coverage in the JDK-only CI job. The
# strict-wire cases never use these stubs and always require project Gson.
TYPED_JSON_STUBS = r"""
class JsonElement {
    boolean isJsonPrimitive() { return this instanceof JsonPrimitive; }
    boolean isJsonObject() { return this instanceof JsonObject; }
    JsonPrimitive getAsJsonPrimitive() { return (JsonPrimitive) this; }
    JsonObject getAsJsonObject() { return (JsonObject) this; }
    BigDecimal getAsBigDecimal() { return getAsJsonPrimitive().getAsBigDecimal(); }
    String getAsString() { return getAsJsonPrimitive().getAsString(); }
}
class JsonObject extends JsonElement {
    final Map<String, JsonElement> fields = new LinkedHashMap<>();
    Set<Map.Entry<String, JsonElement>> entrySet() { return fields.entrySet(); }
    Set<String> keySet() { return fields.keySet(); }
    JsonElement get(String key) { return fields.get(key); }
    JsonObject getAsJsonObject(String key) { return (JsonObject) get(key); }
    boolean has(String key) { return fields.containsKey(key); }
    void add(String key, JsonElement value) { fields.put(key, value); }
    void addProperty(String key, Number value) { add(key, new JsonPrimitive(value)); }
    void addProperty(String key, Boolean value) { add(key, new JsonPrimitive(value)); }
    void addProperty(String key, String value) { add(key, new JsonPrimitive(value)); }
}
class JsonPrimitive extends JsonElement {
    final Object value;
    JsonPrimitive(Object value) { this.value = value; }
    boolean isNumber() { return value instanceof Number; }
    boolean isBoolean() { return value instanceof Boolean; }
    boolean isString() { return value instanceof String; }
    BigDecimal getAsBigDecimal() { return value instanceof BigDecimal ? (BigDecimal) value : new BigDecimal(value.toString()); }
    boolean getAsBoolean() { return (Boolean) value; }
    long getAsLong() { return ((Number) value).longValue(); }
    int getAsInt() { return ((Number) value).intValue(); }
    float getAsFloat() { return ((Number) value).floatValue(); }
    String getAsString() { return value.toString(); }
}
"""


@pytest.fixture(scope="module")
def restore_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    gson = next(Path.home().glob(".gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.14.0/*/gson-2.14.0.jar"), None)
    if not gson and os.environ.get("SETTINGS_TEST_GSON_JAR"):
        candidate = Path(os.environ["SETTINGS_TEST_GSON_JAR"])
        if candidate.is_file():
            gson = candidate
    target = tmp_path_factory.mktemp("settings-backup-restore-jvm")
    source = (BASE / "SettingsBackupHelper.java").read_text(encoding="utf-8")
    # Extract the production restore/check bodies, not Android dialogs. The
    # fixture supplies deterministic in-memory preference storage, with real
    # Gson for wire checks and a typed-only seam for the JDK-only job.
    methods = "\n".join(java_block(source, signature) for signature in METHODS)
    if gson:
        methods += "\n" + java_block(source, "static JsonObject parseCloudSettings(")
    else:
        methods += "\nstatic JsonObject parseCloudSettings(String json, boolean includeApiKeys) throws JSONException { throw new UnsupportedOperationException(); }"
    methods += "\n" + re.search(r"(?m)^    private record CloudChange\([^\n]+\) \{\}$", source).group(0)
    policy = re.sub(r"(?m)^package .*;\n", "", (BASE / "SettingsBackupPolicy.java").read_text(encoding="utf-8"), count=1)
    policy = re.sub(r"(?m)^import .*;\n", "", policy).replace("app.exteraless.features.AvatarShapeIds", "AvatarShapeIds").replace("app.exteraless.settingslist.AvatarFrameValues", "AvatarFrameValues").replace("app.exteraless.settingslist.AvatarPhotoCropValues", "AvatarPhotoCropValues")
    # Exercise the actual sticker restore and framing decoder as well as policy.
    # The JVM stub provides tiny synthetic documents, active account slots and
    # an import queue recorder; real Telegram TL documents/SQLite are not run.
    fave = (JAVA / "app/exteraless/utils/FaveStickersBackup.java").read_text(encoding="utf-8")
    fave_methods = fave[fave.index("{", fave.index("public final class FaveStickersBackup")) + 1:fave.rfind("}")]
    for signature in ("public static JSONObject export(", "private static String encode("):
        fave_methods = fave_methods.replace(java_block(fave_methods, signature), "")
    serialized = (JAVA / "org/telegram/tgnet/SerializedData.java").read_text(encoding="utf-8")
    serialized = re.sub(r"(?m)^(package |import |\s*@Override).*$", "", serialized)
    serialized = serialized.replace("public class SerializedData extends AbstractSerializedData", "class SerializedData")
    fixture = FIXTURE.read_text(encoding="utf-8").replace("// PRODUCTION_STICKER_RESTORE", fave_methods)
    if not gson:
        fixture = re.sub(r"(?m)^import com\.google\.gson\..*;\n", "", fixture) + TYPED_JSON_STUBS
    combined = "import app.exteraless.features.AvatarShapeIds;\nimport app.exteraless.settingslist.AvatarFrameValues;\nimport app.exteraless.settingslist.AvatarPhotoCropValues;\nimport java.io.*;\n" + fixture + "\nclass SettingsBackupHelper {\n" + methods + "\n}\n" + policy + "\n" + serialized
    names = sorted(set(re.findall(r"R\.string\.(\w+)", combined)))
    combined += "\nclass R { static class string {\n" + "\n".join(f"static final int {name} = {i};" for i, name in enumerate(names, 1)) + "\n} }\n"
    # LocaleController.getString is the existing static import in production.
    combined = combined.replace("class SettingsBackupHelper {\n", "class SettingsBackupHelper {\n    static String getString(int resource) { return \"resource-\" + resource; }\n", 1)
    harness = target / "SettingsBackupRestoreFixture.java"
    harness.write_text(combined, encoding="utf-8")
    compiler_cp = ["-cp", str(gson)] if gson else []
    subprocess.run([javac, "-encoding", "UTF-8", *compiler_cp, "-d", str(target), str(harness), str(JAVA / "app/exteraless/features/AvatarShapeIds.java"), str(JAVA / "app/exteraless/settingslist/AvatarFrameValues.java"), str(JAVA / "app/exteraless/settingslist/AvatarPhotoCropValues.java")], check=True, timeout=30)
    return java, os.pathsep.join((str(target), str(gson))) if gson else str(target), bool(gson)


@pytest.mark.parametrize("scenario", ["all-filtered", "unchanged", "mixed-ranges", "range-bounds", "invalid-range-only", "legacy-portable", "strict-wire", "cloud-credential-consent",
                                      "cloud-rollback", "cloud-rollback-concurrent", "local-compatibility",
                                      "local-all-filtered", "local-unchanged", "local-mixed", "local-avatar-shape",
                                      "local-stickers-only", "local-invalid-stickers", "local-stickers-and-filtered",
                                      "local-stickers-failure", "local-partial-failure", "local-sticker-enable-failure", "local-legacy-entry",
                                      "local-stickers-relog-same-uid",
                                      "cloud-stickers-only"])
def test_settings_backup_restore(restore_jvm, scenario):
    java, classpath, has_gson = restore_jvm
    if scenario in ("strict-wire", "cloud-credential-consent") and not has_gson:
        pytest.skip("Project Gson 2.14.0 required in Gradle cache or SETTINGS_TEST_GSON_JAR for wire parsing")
    subprocess.run([java, "-ea", "-cp", classpath, "SettingsBackupRestoreFixture", scenario], check=True, timeout=15)
