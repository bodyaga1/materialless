"""Actual settings snapshot/filter/serialization methods with deterministic prefs."""
import re
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
HELPERS = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers"
FIXTURE = ROOT / "tests/settings/CloudBackupSnapshotFixture.java"


@pytest.fixture(scope="module")
def snapshot_jvm(tmp_path_factory):
    java, javac = shutil.which("java"), shutil.which("javac")
    if not java or not javac:
        pytest.skip("JDK required")
    source = (HELPERS / "SettingsBackupHelper.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(source, signature) for signature in (
        "public static String backupSettingsJson(boolean isCloud, int indentSpaces)",
        "public static String backupSettingsJson(boolean isCloud, int indentSpaces, boolean includeApiKeys)",
        "private static SharedPreferences preferences(",
        "private static boolean validCloudValue(",
        "private static boolean validCloudFont(",
        "private static boolean portableFont(",
        "private static void exportPortableAppearance(",
        "private static void spToJSON(String sp, JSONObject object, Function<String, Boolean> filter)",
        "private static void spToJSON(String sp, JSONObject object, Function<String, Boolean> filter, boolean includeApiKeys)",
        "private static boolean isDeviceSpecificPushKey(",
        "static final class CloudBackupSnapshot",
        "static CloudBackupSnapshot captureCloudBackup(",
        "static String serializeCloudBackup(CloudBackupSnapshot snapshot)",
        "private static String serializeCloudBackup(CloudBackupSnapshot snapshot, int indentSpaces)",
        "private static Map<String, Object> captureSection(",
        "private static Map<String, Map<String, Object>> capturePortableAppearance(",
        "private static void writeSnapshotSection(",
        "private static boolean allowsExportEntry(",
        "private static String encodedBackupKey(",
    ))
    policy = re.sub(r"(?m)^package .*;\n|^import .*;\n", "",
                    (HELPERS / "SettingsBackupPolicy.java").read_text(encoding="utf-8"))
    policy = policy.replace("app.exteraless.features.AvatarShapeIds", "AvatarShapeIds").replace("app.exteraless.settingslist.AvatarFrameValues", "AvatarFrameValues").replace("app.exteraless.settingslist.AvatarPhotoCropValues", "AvatarPhotoCropValues")
    fixture = "import app.exteraless.features.AvatarShapeIds;\nimport app.exteraless.settingslist.AvatarFrameValues;\nimport app.exteraless.settingslist.AvatarPhotoCropValues;\n" + FIXTURE.read_text(encoding="utf-8").replace(
        "// PRODUCTION_HELPER_AND_POLICY", "class SettingsBackupHelper {\n"+methods+"\n}\n"+policy
    )
    out = tmp_path_factory.mktemp("cloud-snapshot")
    harness = out / "CloudBackupSnapshotFixture.java"
    harness.write_text(fixture, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(harness), str(ROOT / "TMessagesProj/src/main/java/app/exteraless/features/AvatarShapeIds.java"), str(ROOT / "TMessagesProj/src/main/java/app/exteraless/settingslist/AvatarFrameValues.java"), str(ROOT / "TMessagesProj/src/main/java/app/exteraless/settingslist/AvatarPhotoCropValues.java")], check=True)
    return java, out


@pytest.mark.parametrize("scenario", ["include", "exclude", "local-font", "local-compatibility", "empty-cloud"])
def test_cloud_backup_snapshot(snapshot_jvm, scenario):
    java, out = snapshot_jvm
    subprocess.run([java, "-ea", "-cp", str(out), "CloudBackupSnapshotFixture", scenario], check=True)
