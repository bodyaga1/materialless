"""Exercise the translation controller queues without a Telegram connection."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]


@pytest.fixture(scope="module")
def translations(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    out = tmp_path_factory.mktemp("dialog-translations")
    code = (ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/TranslateController.java").read_text(encoding="utf-8")
    template = (ROOT / "tests/ai/DialogTranslationsTest.java").read_text(encoding="utf-8")
    state = code.rindex("\n", 0, code.index(" loadingTranslations = new "))
    blocks = [code[state:code.index("//    private void systemTranslate")],
              code[code.index("    private static String getDetectLanguageText"):code.index("    private void checkDialogTranslatable")],
              code[code.index("    public void setDialogTranslateTo("):code.index("    public void updateDialogFull(")],
              code[code.index("    private final HashMap<Long, ArrayList<PendingPollTranslation>>"):code.index("    private void keepReplyMessage(")],
              code[code.index("    public boolean isManualTranslated("):code.index("    @Nullable\n    private String buildLlmAutoTranslateContext(")],
              java_block(code, "private static class MessageKey"),
              java_block(code, "public boolean toggleTranslatingDialog(long dialogId, boolean value)"),
              java_block(code, "public static String normalizeLanguage(")]
    path = out / "TranslateController.java"
    controller = "\n".join(blocks).replace("app.exteraless.ai.", "").replace("com.exteragram.messenger.ai.", "")
    path.write_text(template.replace("// CONTROLLER", controller), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", out, path], check=True)
    return out


@pytest.mark.parametrize("case", [
    "manual", "group", "toggle", "text", "poll", "rich", "transcript", "cancel", "cancel-sent",
    "all", "retry-poll", "stale", "external", "external-poll", "switch", "account-routes", "alternative", "fallback",
    "batch", "batch-cancel", "short-text", "short-rich", "short-poll", "poll-language", "late-fallback",
    "summary-collision", "summary-cancel", "summary-all", "summary-retry", "summary-plain", "summary-telegram",
    "detect-collision", "detect-retry", "detect-failed", "change-twice", "change-off", "change-cancel", "change-other",
])
def test_dialog_translation(translations, case):
    subprocess.run(["java", "-ea", "-cp", translations, "TranslateController", case], check=True)
