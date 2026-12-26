"""Exercise direct import routing and real migration status logic without Android."""
import json
import re
import xml.etree.ElementTree as ET
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
HOST = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding/MateriallessOnboardingActivity.java"

HARNESS = r"""
public class MigrationUxTest {
    private static final int WELCOME = 0, APPEARANCE = 1, MIGRATE = 2, READY = 3;
    private int page = WELCOME;
    private boolean directMigration, pickerOpen, pickerAwaiting, pickerNeedsRetry, completing, isFinished, appearanceCommitAttempted;
    private int reviewEditPage = -1, reviewOrigin = MIGRATE;
    private boolean draftChanges;
    private int completions;
    private boolean importBusy, importInterrupted, importCanceled;
    private int imported, skipped, failed, seenImported, seenSkipped, seenFailed, latestNotAttempted;
    private static class OnboardingImportSession {
        enum State { COPYING, INSTALLING, STOPPING, WAITING_INSTALLER, FINALIZING, DONE, CANCELED, INTERRUPTED, ENGINE_UNAVAILABLE }
    }
    private OnboardingImportSession.State importPhase;
    // RESOURCE_STUBS
    private static String getString(String value) { return value; }
    private static String formatString(String value, Object... args) { return String.format(java.util.Locale.US, value, args); }
    private void syncImport() {}
    private void retirePicker(boolean needsRetry) { pickerOpen = pickerAwaiting = false; pickerNeedsRetry = needsRetry; }
    private void renderPage(boolean animate) {}
    private boolean hasDraftChanges() { return draftChanges; }
    private static class ImportTransitionConsent {}
    private boolean validateImportTransition(ImportTransitionConsent consent) { return true; }
    private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin,
            ImportTransitionConsent consent) { complete(skipSetup); }
    private void complete(boolean skipSetup) {
        check(!skipSetup, "optional setup unexpectedly discarded a draft");
        completions++;
    }
    // PRODUCTION

    private static void check(boolean ok, String m) {
        if (!ok) throw new AssertionError(m);
    }

    public static void main(String[] args) {
        MigrationUxTest host = new MigrationUxTest();
        host.openMigrationFromWelcome();
        check(host.page == MIGRATE && host.directMigration, "direct transfer without appearance");
        host.page = READY;
        host.previousPage();
        check(host.page == MIGRATE, "review returns to migration");
        host.previousPage();
        check(host.page == WELCOME && !host.directMigration, "direct transfer returns to actual origin");
        host.page = MIGRATE;
        host.previousPage();
        check(host.page == APPEARANCE, "regular wizard keeps original back route");
        host.advanceFromAppearance();
        check(host.completions == 1 && host.page == APPEARANCE, "unchanged appearance must sign in/close without mandatory import/review");
        host.draftChanges = true;
        host.advanceFromAppearance();
        check(host.page == READY && host.reviewOrigin == APPEARANCE, "changed appearance reviews directly without import");
        host.previousPage();
        check(host.page == APPEARANCE, "review returns to actual appearance origin");
        host.openMigrationFromAppearance();
        check(host.page == MIGRATE && !host.directMigration, "optional migration originates from appearance");
        host.previousPage();
        check(host.page == APPEARANCE, "optional migration Back returns to appearance");
        host.advanceFromAppearance();
        host.editReview(MIGRATE);
        host.advanceFromMigration();
        check(host.page == READY && host.reviewOrigin == APPEARANCE && host.reviewEditPage == -1,
                "review edit must retire its edit state and preserve its original back route");
        host.previousPage();
        check(host.page == APPEARANCE, "review edit preserved appearance origin");
        host.openMigrationFromAppearance();
        host.advanceFromMigration();
        check(host.page == READY && host.reviewOrigin == MIGRATE, "explicit regular migration leads to review");
        host.editReview(APPEARANCE);
        host.advanceFromAppearance();
        check(host.page == READY && host.reviewOrigin == MIGRATE, "appearance edit preserves migration origin");
        host.previousPage();
        check(host.page == MIGRATE, "review returns to explicit migration");
        check(validReviewOrigin(APPEARANCE) == APPEARANCE && validReviewOrigin(MIGRATE) == MIGRATE &&
              validReviewOrigin(-1) == MIGRATE, "restored origin fallback");
        host.page = WELCOME;
        host.pickerOpen = true;
        host.openMigrationFromWelcome();
        check(host.page == WELCOME, "no navigation while picker owns request");
        host.pickerOpen = false;
        host.importBusy = true;
        host.importPhase = OnboardingImportSession.State.COPYING;
        check(host.migrationStatus().contains("Reading and checking"), "provider reading");
        host.importPhase = OnboardingImportSession.State.INSTALLING;
        check(host.migrationStatus().contains("metadata") && host.migrationStatus().contains("disabled"), "install distinguishes stage");
        host.importPhase = OnboardingImportSession.State.STOPPING;
        check(host.migrationStatus().contains("already handed to the installer may finish later")
                && host.migrationStatus().contains("You can leave"), "honest stop only warns about an admitted installer, not copying");
        host.importPhase = OnboardingImportSession.State.FINALIZING;
        check(host.migrationStatus().contains("temporary files"), "finishing != canceled");
        host.importBusy = false;
        host.importInterrupted = true;
        host.imported = 2;
        host.skipped = 1;
        host.failed = 3;
        check(host.migrationStatus().contains("result may be incomplete") && host.migrationStatus().contains("Added disabled: 2"), "interrupted known counts");
        host.importInterrupted = false;
        host.importPhase = OnboardingImportSession.State.DONE;
        host.seenFailed = 1;
        check(host.migrationStatus().contains("Some items could not") && host.migrationStatus().contains("files / plugins"), "mixed failures plus safe retry");
        host.seenFailed = 0;
        host.seenSkipped = 1;
        check(host.migrationStatus().contains("existing entries are unchanged"), "conflict isn't generic failure");
        host.seenSkipped = 0;
        host.seenImported = 1;
        check(host.migrationStatus().startsWith("Plugins added disabled.") && host.migrationStatus().contains("Known import totals"), "latest success despite historical failures");
        host.importPhase = OnboardingImportSession.State.ENGINE_UNAVAILABLE;
        host.latestNotAttempted = 7;
        check(host.migrationStatus().startsWith("The plugin engine was not ready.")
                && host.migrationStatus().contains("Not checked by the engine in this transfer: 7")
                && host.migrationStatus().contains("Known import totals"), "engine unavailable is distinct from individual failures");
    }
}
"""


def test_migration_route_and_phase_labels_run_actual_methods(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = HOST.read_text(encoding="utf-8")
    methods = "\n".join(java_block(source, name) for name in (
        "private void openMigrationFromWelcome()",
        "private void openMigrationFromAppearance()",
        "private void editReview(",
        "private boolean hasImportReceipt()",
        "private boolean shouldReview()",
        "private void advanceFromAppearance()",
        "private void advanceFromMigration()",
        "private void advanceFromMigration(ImportTransitionConsent consent)",
        "private static int validReviewOrigin(",
        "private void previousPage()",
        "private int latestFailed()",
        "private String migrationStatus()",
        "private String knownImportCounts()",
    ))
    java = tmp_path / "MigrationUxTest.java"
    resources = ET.parse(ROOT / "TMessagesProj/src/main/res/values/strings_oe_onboarding.xml")
    values = {e.attrib["name"]: e.text.replace(r"\n", "\n").replace(r"\'", "'").replace(r'\"', '"')
              for e in resources.getroot()}
    keys = sorted(set(re.findall(r"R\.string\.(\w+)", methods)))
    fields = "\n".join(f"static final String {key} = {json.dumps(values[key], ensure_ascii=False)};" for key in keys)
    stubs = "static class R { static class string { " + fields + " } }"
    java.write_text(HARNESS.replace("// PRODUCTION", methods).replace("// RESOURCE_STUBS", stubs), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "MigrationUxTest"], check=True)


def test_import_action_trust_and_disclosure_precede_art():
    source = HOST.read_text(encoding="utf-8")
    migration = source.split("case MIGRATE:", 1)[1].split("case READY:", 1)[0]
    assert migration.index("R.string.OBImportTrust") < migration.index("picker = button")
    resources = ET.parse(ROOT / "TMessagesProj/src/main/res/values/strings_oe_onboarding.xml")
    trust = resources.find(".//string[@name='OBImportTrust']").text
    assert "nothing is overwritten, no settings or permissions are copied" in trust
    assert "getString(R.string.OBChoosePluginFiles), true" in migration
    assert migration.index("picker = button") < migration.index("migrationHelp(context)") < migration.index("hero(context")
    bring = source.split("bringPlugins.setOnClickListener(v -> {", 1)[1].split("});", 1)[0]
    assert bring.index("if (v != bringPlugins) return;") < bring.index("onExplicitReadingInteraction();") < bring.index("openMigrationFromWelcome();")
    assert "if (page == WELCOME) directMigration = false;" in source
    assert "args.putBoolean(STATE_DIRECT_MIGRATION, directMigration)" in source
    assert "args.putInt(STATE_REVIEW_ORIGIN, reviewOrigin)" in source
    assert "reviewOrigin = validReviewOrigin(args.getInt(STATE_REVIEW_ORIGIN, MIGRATE))" in source
    appearance = source.split("appearanceImport.setOnClickListener(v -> {", 1)[1].split("});", 1)[0]
    assert appearance.index("if (v != appearanceImport || v.getParent() != body) return;") < appearance.index("onExplicitReadingInteraction();") < appearance.index("openMigrationFromAppearance();")
    next_page = java_block(source, "private void nextPage()")
    assert "if (page == APPEARANCE)" in next_page and "advanceFromAppearance();" in next_page
    assert "if (!status.contentEquals(importStatus.getText()))" in source


def test_stop_copy_messages_only_warn_about_admitted_installer():
    keys = ("OBStoppingRemainingFilesAnAdmitted", "OBTheCurrentFileMayFinish",
            "OBWeLlStopRemainingImports", "OBYouCanLeaveWithoutWaiting")
    for language, conditional in (
        ("values", "already handed to the installer may finish later"),
        ("values-ru-rRU", "Если файл уже передан установщику, его импорт может завершиться позже"),
    ):
        root = ET.parse(ROOT / "TMessagesProj/src/main/res" / language / "strings_oe_onboarding.xml").getroot()
        values = {item.attrib["name"]: "".join(item.itertext()) for item in root.findall("string")}
        for key in keys:
            assert conditional in values[key], (language, key)
