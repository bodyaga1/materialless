"""Execute the production AiResponseSheet callback against a small UI harness."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SHEET = ROOT / "TMessagesProj/src/main/java/app/exteraless/ai/ui/AiResponseSheet.java"


@pytest.fixture(scope="module")
def sheet_classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    output = tmp_path_factory.mktemp("ai-sheet-lifecycle")
    harness = (ROOT / "tests/ai/AiResponseSheetLifecycleTest.java").read_text(encoding="utf-8")
    source = SHEET.read_text(encoding="utf-8")
    (output / "AiResponseSheetLifecycleTest.java").write_text(
        harness.replace("// PRODUCTION_CALLBACK", java_block(source, "new GenerationCallback()", "private void start()"))
        .replace("// PRODUCTION_RENDER", java_block(source, "private void renderAnswer()"))
        .replace("// PRODUCTION_SCHEDULE", java_block(source, "private void scheduleAnswerRender()"))
        .replace("// PRODUCTION_PRIMARY", java_block(source, "private void onPrimaryClick()"))
        .replace("// PRODUCTION_FINISH", java_block(source, "private void finish()"))
        .replace("// PRODUCTION_DISMISS", java_block(source, "public void dismiss()")), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(output),
                    str(output / "AiResponseSheetLifecycleTest.java")], check=True)
    return output


@pytest.mark.parametrize("scenario", ["success", "stopped", "dismissed", "stopped-partial", "error-then-response"])
def test_ai_sheet_ignores_callbacks_after_stop_or_dismiss(sheet_classes, scenario):
    subprocess.run(["java", "-cp", str(sheet_classes), "AiResponseSheetLifecycleTest", scenario], check=True)
