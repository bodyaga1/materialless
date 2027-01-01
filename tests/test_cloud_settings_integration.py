"""Exercise the actual CloudSettingsHelper against deterministic Android and transport fakes."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest

from java_source import java_block


ROOT = Path(__file__).resolve().parents[1]
HELPERS = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers"
FIXTURE = ROOT / "tests/cloud/CloudSettingsIntegrationFixture.java"
UI_ONLY_METHODS = (
    "public void showDialog(",
    "public static String formatSyncDate(",
    "public String formatCloudBackupStatus(",
    "private static String formatDateUntil(",
    "private static boolean matchesLegacyDialogAccount(",
    "private static void confirmLegacyCloudAction(",
    "private static void showLegacyCloudError(",
    "private String formatSyncedDate(",
    "private CloudStorageHelper getCloudStorageHelper(",
    "private static class MiniCheckBoxCell",
)
SCENARIOS = (
    "serialization",
    "duplicate",
    "auto",
    "timeout",
    "account",
    "date",
    "readtimeout",
    "opaqueerror",
    "autodelete",
    "crossepoch",
    "preflight",
    "statusobserver",
    "missingmetadata",
    "rejectedsettings",
    "autobulletin",
    "autobulletinswitched",
    "dropmiddle",
    "droplaterbatch",
    "badverifycount",
    "badverifyencoding",
    "badverifydate",
    "partialdelete",
    "uploadverifytimeout",
    "deleteverifytimeout",
    "missingverifymetadata",
    "changedverifymetadata",
    "concurrentdeletekey",
    "verifytotaldeadline",
    "localprep", "localupreject", "localrestorereject", "localuptimeout", "localupswitch",
    "localrestoretimeout", "localrestoreswitch", "localrestoreuid", "localblockedworker", "localparsefailure",
    "localtimeoutnewowner", "localcapturefailure", "localserializefailure",
    "localautodisable", "localautopreflightdisable", "localautocoalesce", "localdirtyrepairfailure",
    "epochworker", "epochpreflight", "epochack", "epochlateack", "epochopaque", "epochautoopaque",
    "epochrestore", "epochdeletelist", "epochdeleteack", "epochdirtyotheruid", "epochcache", "epochstatus", "epochstatusfreshfirst", "epochqueuedauto", "epochmanualauto",
    "guarded-unsent", "guarded-late-unsent",
)


def fixture_class(source):
    """Move source into the fixture's unnamed package, preserving operation bodies."""
    source = re.sub(r"(?m)^(package|import) .*;\n", "", source)
    return re.sub(r"(?m)^public (final )?class ", r"\1class ", source)


def fixture_helper(source):
    for signature in UI_ONLY_METHODS:
        if signature in source:
            source = source.replace(java_block(source, signature), "", 1)
    source = re.sub(r'(?m)^    @SuppressLint\("ViewConstructor"\)\s*\n', "", source)
    source = fixture_class(source)

    # Replace the Android static resource import, not the call sites or their logic.
    signature = "class CloudSettingsHelper {"
    assert signature in source
    return source.replace(
        signature,
        signature + "\n    private static String getString(int key) { return LocaleController.getString(key); }",
        1,
    )


@pytest.fixture(scope="module")
def cloud_jvm(tmp_path_factory):
    javac = shutil.which("javac")
    java = shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    target = tmp_path_factory.mktemp("cloud-settings-jvm")
    java_file = target / "CloudIntegrationAudit.java"
    combined = (
        FIXTURE.read_text(encoding="utf-8")
        + fixture_helper((HELPERS / "CloudSettingsHelper.java").read_text(encoding="utf-8"))
        + fixture_class((HELPERS / "CloudOperationGate.java").read_text(encoding="utf-8"))
    )
    resource_names = sorted(set(re.findall(r"R\.string\.(\w+)", combined)))
    resources = "\n".join(f"static final int {name} = {i};" for i, name in enumerate(resource_names, 100))
    combined += "\nclass R { static class string {\n" + resources + "\n} static class raw { static final int error = 1; } }\n"
    java_file.write_text(combined, encoding="utf-8")
    subprocess.run([javac, "-d", str(target), str(java_file)], check=True)
    return java, target


@pytest.mark.parametrize("scenario", SCENARIOS)
def test_cloud_settings_integration(cloud_jvm, scenario):
    java, target = cloud_jvm
    subprocess.run([java, "-ea", "-cp", str(target), "CloudIntegrationAudit", scenario], check=True, timeout=20)


def test_sync_date_placeholders_are_positional_in_all_translations():
    import xml.etree.ElementTree as ET
    res = ROOT / 'TMessagesProj/src/main/res'
    localized = 0
    for path in res.glob('values*/strings_neko.xml'):
        value = ET.parse(path).find("string[@name='CloudConfigSyncDate']")
        if value is not None:
            text = ''.join(value.itertext())
            assert text.count('%1$s') == text.count('%2$s') == 1, str(path)
            assert '%s' not in text, str(path)
            localized += 1
    assert localized >= 2
