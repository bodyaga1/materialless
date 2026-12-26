"""Exercise the onboarding pending result through the real UI adapter and session."""
import json
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
HOST = BASE / "MateriallessOnboardingActivity.java"
SESSION = BASE / "OnboardingImportSession.java"
FIXTURE = ROOT / "tests/onboarding/WaitingInstallerUxFixture.java"


@pytest.mark.parametrize("language", ["values", "values-ru-rRU"])
def test_waiting_installer_real_ui(language, tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    source = HOST.read_text(encoding="utf-8")
    methods = "\n".join(java_block(source, name) for name in (
        "private void refreshImport()", "private long importPollDelay()", "private void syncImport()",
        "private void stopImport(String expectedId)", "private void reviewChangedImport()",
        "private final class ImportTransitionConsent", "private ImportTransitionConsent beginImportConsent(",
        "private void retireImportConsent(", "private void showImportConsent(", "private boolean isCurrentImportConsent(",
        "private void rejectChangedImport(", "private void acceptImportConsent(", "private boolean validateImportTransition(",
        "private boolean isDirectPickerOwner(", "private void onPickerAction(", "private boolean preferPicker()", "private static void setTextIfChanged(",
        "private void updateChrome()", "private int latestFailed()", "private String migrationStatus()",
        "private String knownImportCounts()", "private void pickPlugins()", "private void retirePicker(",
        "private boolean canChoosePluginsForSession()", "private boolean hasImportReceipt()", "private boolean shouldReview()", "private void advanceFromAppearance()",
        "private void advanceFromMigration()", "private void advanceFromMigration(ImportTransitionConsent consent)", "private void nextPage()",
        "private void requestExit(boolean classic)", "private void requestCloudSettings()", "public UserConfig.AccountSession getCloudSetupSession()",
        "public boolean onFragmentCreate()", "private void complete(boolean skipSetup)",
        "private void complete(boolean skipSetup, boolean useClassicIntro)",
        "private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin)",
    ))
    # Runnable is a stateful member, so include its actual initializer as well.
    start = source.index("    private final Runnable importPoll =")
    end = source.index("\n    };", start) + len("\n    };")
    methods += "\n" + source[start:end]
    # Extract the real restart dialog and callbacks, not unrelated appearance/auth navigation.
    complete = java_block(source, "private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin,")
    # Execute actual consent admission AND the persistence-outcome handling;
    # fake only heavy navigation after the real appearance result block.
    # The appearance controller seam supplies checked bool/font results.
    admission = complete[:complete.index("        if (!fromSettings) {")]
    methods += "\n" + admission + "        recordCompletion(skipSetup, useClassicIntro, cloudAfterLogin);\n    }\n"
    restart = complete[complete.index("        if (restart) {"):complete.rindex("\n    }")]
    methods += "\nprivate void showActualRestart(boolean restart, Activity activity, boolean changed) {\n" + restart + "\n}\n"
    fixture = FIXTURE.read_text(encoding="utf-8")
    combined = fixture.replace("// PRODUCTION MEMBERS", methods)
    values = {}
    for filename in ("strings_oe_onboarding.xml", "strings_oe_onboarding_flow.xml"):
        resources = ET.parse(ROOT / "TMessagesProj/src/main/res" / language / filename)
        for e in resources.getroot():
            assert e.attrib["name"] not in values
            values[e.attrib["name"]] = e.text.replace(r"\n", "\n").replace(r"\'", "'").replace(r'\"', '"')
    keys = sorted(set(re.findall(r"R\.string\.(\w+)", combined)))
    fields = "\n".join(f"static final String {key} = {json.dumps(values[key], ensure_ascii=False)};" for key in keys)
    path = tmp_path / "WaitingInstallerUxFixture.java"
    path.write_text(combined.replace("// RESOURCE_STUBS", fields), encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", tmp_path, SESSION, path], check=True)
    subprocess.run([java, "-ea", "-cp", tmp_path, "app.exteraless.onboarding.WaitingInstallerUxFixture"], check=True)
