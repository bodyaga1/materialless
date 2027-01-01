"""Run the sheet's request routing and deliver network replies in reverse order."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SHEET = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components/TranslateAlert2.java"


@pytest.fixture(scope="module")
def sheet_classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = SHEET.read_text(encoding="utf-8")
    methods = "\n".join(java_block(source, signature) for signature in (
        "public void translate()", "private void translateWithProvider(", "private void translateAlt(",
        "private void onProviderSelected(", "public void dismissInternal()"))
    for prefix in ("app.exteraless.utils.text.", "app.exteraless.ai.", "com.exteragram.messenger.ai.",
                   "tw.nekomimi.nekogram.translate.", "tw.nekomimi.nekogram.settings.", "tw.nekomimi.nekogram.",
                   "org.telegram.messenger.", "org.telegram.ui."):
        methods = methods.replace(prefix, "")
    template = (ROOT / "tests/ai/TranslateSheetTest.java").read_text(encoding="utf-8")
    output = tmp_path_factory.mktemp("translate-sheet")
    path = output / "TranslateSheetTest.java"
    path.write_text(template.replace("// REQUESTS", methods), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", output, path], check=True)
    return output


@pytest.mark.parametrize("scenario", ["provider-telegram", "telegram-provider", "alternative", "dismiss", "rich",
                                      "summary", "native-summary-late-error", "native-summary-late-success", "protected-peer",
                                      "protected-summary", "protected-plaintext", "provider-error", "provider-pin"])
def test_translate_sheet(sheet_classes, scenario):
    subprocess.run(["java", "-ea", "-cp", sheet_classes, "TranslateSheetTest", scenario], check=True)
