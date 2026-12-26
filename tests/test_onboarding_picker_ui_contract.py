"""The onboarding picker retry is a selection hint, never a restored import authorization."""
from pathlib import Path
import xml.etree.ElementTree as ET

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
HOST = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding/MateriallessOnboardingActivity.java"
RES = ROOT / "TMessagesProj/src/main/res"


def test_onboarding_picker_ui_retry_wiring():
    source = HOST.read_text(encoding="utf-8")
    render = java_block(source, "private void renderPage(boolean animate)")
    clicked = render.split("picker.setOnClickListener(v -> {", 1)[1].split("});", 1)[0]
    assert clicked.index("if (v != picker) return;") < clicked.index("onExplicitReadingInteraction();") < clicked.index("onPickerAction(v);")
    back = java_block(source, "public boolean onBackPressed(boolean invoked)")
    assert "if (invoked) onExplicitReadingInteraction();" in back
    pick = java_block(source, "private void pickPlugins()")
    assert pick.index("retirePicker(false)") < pick.index("origin.registerRequest()") < pick.index("activity.startActivityForResult(")
    assert "canChoosePluginsForSession()" in pick and "R.string.OBPickerSessionChanged" in pick
    assert "R.string.OBPickerUnavailableRetry" in pick
    assert pick.index("try {") < pick.index("updateChrome();", pick.index("try {")) < pick.index("activity.startActivityForResult(")
    result = java_block(source, "public void onActivityResultFragment(")
    assert result.index("origin.matchesDispatchedResult(requestCode)") < result.index("retirePicker(") < result.index("syncImport()")
    assert result.index("syncImport()") < result.index("origin.currentActivity() != activity") < result.index("OnboardingPluginImport.importResult(")
    assert "origin.wasAbandoned()" in result and "failed++" not in result
    resume = java_block(source, "public void onResume()")
    assert "pickerOpen = false" in resume and "pickerOrigin.currentActivity() == null" in resume
    assert "retirePicker(page == MIGRATE && !completing)" in resume
    # Every explicit route out of an awaiting picker retires its live ticket.
    for signature in ("private void openMigrationFromWelcome()", "private void editReview(",
                      "private void advanceFromMigration(ImportTransitionConsent consent)", "private void nextPage()", "private void previousPage()",
                      "private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin,",
                      "public void onFragmentDestroy()"):
        assert "retirePicker(" in java_block(source, signature), signature
    saved = java_block(source, "public void saveSelfArgs(Bundle args)")
    restored = java_block(source, "public void restoreSelfArgs(Bundle args)")
    assert "args.putBoolean(STATE_PICKER_PENDING, pickerAwaiting)" in saved
    assert "args.putBoolean(STATE_PICKER_RETRY, pickerNeedsRetry)" in saved
    assert "STATE_PICKER_CODE" not in saved and "STATE_PICKER_CODE" not in restored
    assert "retirePicker(false)" in restored and "pickerNeedsRetry = page == MIGRATE" in restored
    assert "pickerAwaiting = args" not in restored
    assert "pickerNeedsRetry || pickerAwaiting" in java_block(source, "private boolean preferPicker()")
    chrome = java_block(source, "private void updateChrome()")
    assert "pickerNeedsRetry || pickerAwaiting" in chrome and "R.string.OBChooseFilesAgain" in chrome
    status = java_block(source, "private String migrationStatus()")
    assert "R.string.OBPickerSelectionInterrupted" in status and "hasImportReceipt() ? status" in status
    assert status.index("else if (pickerOpen || pickerAwaiting)") < status.index("else if (importInterrupted)")
    assert "!importBusy && pickerNeedsRetry && !pickerAwaiting" in status


def test_onboarding_picker_retry_localizations():
    values = {}
    for directory in ("values", "values-ru-rRU"):
        strings = ET.parse(RES / directory / "strings_oe_onboarding.xml").getroot()
        found = {}
        for name in ("OBPickerSelectionInterrupted", "OBPickerUnavailableRetry", "OBPickerSessionChanged", "OBChooseFilesAgain"):
            entries = [item for item in strings.findall("string") if item.attrib.get("name") == name]
            assert len(entries) == 1, (directory, name)
            found[name] = "".join(entries[0].itertext()).strip()
            assert found[name] and "%" not in found[name], (directory, name)
        values[directory] = found
    en, ru = values["values"], values["values-ru-rRU"]
    assert "selection" in en["OBPickerSelectionInterrupted"].lower() and "again" in en["OBPickerSelectionInterrupted"].lower()
    assert "выбор файлов" in ru["OBPickerSelectionInterrupted"].lower() and "снова" in ru["OBPickerSelectionInterrupted"].lower()
    assert "restart" in en["OBPickerUnavailableRetry"].lower() and "перезапусти" in ru["OBPickerUnavailableRetry"].lower()
    assert "reopen" in en["OBPickerSessionChanged"].lower() and "заново" in ru["OBPickerSessionChanged"].lower()
    assert all(en[name] != ru[name] for name in en)
