import re
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

from java_source import java_block
from plugin_version_fixture import versions_for_fixture

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"

@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginVersionConsent(unittest.TestCase):
    def test_explicit_digest_requires_second_confirmation(self):
        source = (MAIN / "java/app/exteraless/plugins/PluginInstallHelper.java").read_text(encoding="utf-8")
        methods = "\n".join(java_block(source, signature) for signature in (
            "private static void showConsentSheet(", "private static void grantOnConsent(",
        ))
        methods = re.sub(r"com\.exteragram\.messenger\.plugins\.ui\.components\s*\.InstallPluginBottomSheet\.PluginInstallParams", "Params", methods)
        install = java_block(source, "private static void install(")
        self.assertIn("installReviewedPlugin(file, enableAfterInstall,", install)
        self.assertIn("consentedId, reviewedFileDigest, approvedAppVersionDigest, applyReviewedPermissions,", install)
        harness = (ROOT / "tests/updater/PluginVersionConsentTest.java").read_text(encoding="utf-8")
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "PluginVersionConsentTest.java"
            path.write_text(versions_for_fixture(harness.replace("// METHODS", methods)), encoding="utf-8")
            subprocess.run(["java", "-ea", str(path)], check=True)
        for locale in ("values", "values-ru-rRU"):
            strings = ET.parse(MAIN / f"res/{locale}/strings_oe_plugins.xml").getroot()
            by_name = {s.attrib.get("name"): s.text for s in strings}
            self.assertIn("PluginsAppVersionWarning", by_name)
            self.assertIn("PluginsAppVersionTryAnyway", by_name)
            for placeholder in ("%1$s", "%2$s", "%3$s"):
                self.assertIn(placeholder, by_name["PluginsAppVersionWarningText"])
