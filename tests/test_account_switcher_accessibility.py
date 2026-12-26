"""Exercise the account popup row and switch action with lightweight Android stubs."""
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
MAIN_TABS = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/MainTabsActivity.java"

@unittest.skipUnless(shutil.which("java"), "JDK required")
class AccountMenuAccessibility(unittest.TestCase):
    def test_account_popup_keeps_current_state_and_supports_large_text(self):
        source = MAIN_TABS.read_text(encoding="utf-8")
        constants = re.findall(r"^    private static final int ACCOUNT_[A-Z_]+_DP = \d+;", source, re.MULTILINE)
        methods = [java_block(source, signature) for signature in (
            "private LinearLayout createAccountMenuRow(",
            "private TextView createAccountMenuTextView(",
            "private LinearLayout.LayoutParams createAccountMenuTextParams(",
            "private void addAccountMenuLabel(",
        )]
        loop = java_block(source, "for (int acc : accountNumbers) {", after="public boolean openAccountSelector(")
        harness = (ROOT / "tests/updater/AccountMenuAccessibilityTest.java").read_text(encoding="utf-8")
        harness = harness.replace("// ROW_METHODS", "\n".join(constants + methods))
        harness = harness.replace("// ACCOUNT_LOOP", loop)
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "AccountMenuAccessibilityTest.java"
            path.write_text(harness, encoding="utf-8")
            subprocess.run(["java", "-ea", str(path)], check=True)
