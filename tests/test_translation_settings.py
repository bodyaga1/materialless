"""Run translator settings callbacks and the fallback AI editor prompt on the JVM."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


@pytest.fixture(scope="module")
def settings_classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    output = tmp_path_factory.mktemp("translation-settings")
    settings = (JAVA / "tw/nekomimi/nekogram/settings/NekoTranslatorSettingsActivity.java").read_text(encoding="utf-8")
    cells = (JAVA / "tw/nekomimi/nekogram/config/CellGroup.java").read_text(encoding="utf-8")
    editor = (JAVA / "org/telegram/ui/Components/AIEditorAlert.java").read_text(encoding="utf-8")
    ai = (JAVA / "app/exteraless/ai/TelegramAiReplacement.java").read_text(encoding="utf-8")
    tones = (JAVA / "org/telegram/tgnet/tl/TL_aicompose.java").read_text(encoding="utf-8")
    picker = java_block(settings, "if (position == cellGroup.rows.indexOf(translationProviderRow))", "protected void onCustomCellClick(")
    start = settings.index("private final int initialTranslationProvider;")
    state = "\n".join(line for line in settings[start:settings.index("public NekoTranslatorSettingsActivity()")].splitlines()
                      if "AutoTranslateEnabled" in line or "restoreAutoTranslate" in line)
    init = "\n".join(line for line in java_block(settings, "public NekoTranslatorSettingsActivity()").splitlines()
                     if "isAutoTranslateEnabled =" in line)
    dispatch = editor.split("TelegramAiReplacement.compose(currentAccount, req, ", 1)[1].split(", from_lang,", 1)[0]
    ai_methods = ["private static String buildComposeTask(", "private static String styleOf(",
                  "private static String describeDefaultTone(", "private static String languageName(", "private static String replyLanguage("]
    template = (ROOT / "tests/ai/TranslationSettingsTest.java").read_text(encoding="utf-8")
    harness = template.replace("// STATE", state).replace("// INIT", init).replace("// PICKER", picker)
    harness = harness.replace("// DIVIDER", java_block(cells, "public boolean needSetDivider("))
    harness = harness.replace("// REQUEST", java_block(editor, "private TLRPC.TL_messages_composeMessageWithAI buildRequest("))
    harness = harness.replace("// PROMPT", "\n".join(java_block(ai, signature) for signature in ai_methods))
    harness = harness.replace("// TONES", "\n".join(java_block(tones, signature) for signature in (
        "public static InputAiComposeTone from(", "public static inputAiComposeToneDefault fromDefault(", "public static boolean equals(")))
    path = output / "TranslationSettingsTest.java"
    path.write_text(harness.replace("/* SELECTED */", dispatch), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", output, path], check=True)
    return output


@pytest.mark.parametrize("scenario", ["enable", "disable", "temporary-off", "premium", "translate-tone", "style-tone", "unrelated-tone", "divider"])
def test_translation_settings(settings_classes, scenario):
    subprocess.run(["java", "-ea", "-cp", settings_classes, "TranslationSettingsTest", scenario], check=True)
