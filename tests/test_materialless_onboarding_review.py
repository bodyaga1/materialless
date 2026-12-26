"""Exercise exact review delta semantics and source ownership without Android."""
import shutil
import subprocess
from pathlib import Path

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
HARNESS = r"""
import app.exteraless.onboarding.OnboardingPreferenceDraft;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;

public class SetupReviewTest {
    static void expect(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
    public static void main(String[] args) {
        OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(STYLE_MATERIAL, false, true, true, false, 2);
        expect(d.changeMask() == 0 && !d.hasChanges(), "empty review skips apply");
        d.chooseLayoutPreset(PRESET_SIGNATURE);
        expect(d.changeMask() == (CHANGE_STYLE | CHANGE_DOCK), "only actual changes appear");
        d.theme = THEME_DARK;
        d.font = 3;
        d.motion = false;
        d.large = true;
        expect(d.changeMask() == (CHANGE_STYLE | CHANGE_DOCK | CHANGE_THEME | CHANGE_FONT | CHANGE_MOTION | CHANGE_LARGE),
                "all scheduled changes and only those");
        expect(d.dockChanges(), "effective dock change may need restart");
        d.style = STYLE_CLASSIC;
        expect(d.changeMask() == (CHANGE_STYLE | CHANGE_THEME), "hidden staged choices not listed as writes");
        expect(d.dock, "classic preserves hidden draft choices");
        OnboardingPreferenceDraft copy = d.copy();
        copy.chooseLayoutPreset(PRESET_CURRENT);
        expect(copy.changeMask() == (CHANGE_THEME | CHANGE_FONT | CHANGE_MOTION | CHANGE_LARGE),
                "layout reset keeps other planned deltas");
        expect(d.style == STYLE_CLASSIC, "snapshot does not mutate live draft");
    }
}
"""


def test_review_deltas_match_production_draft(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    harness = tmp_path / "SetupReviewTest.java"
    harness.write_text(HARNESS, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                    str(BASE / "OnboardingPreferenceDraft.java"), str(harness)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "SetupReviewTest"], check=True)


def test_review_edit_and_commit_are_not_false_success():
    host = (BASE / "MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    page = java_block(host, "private void renderPage(boolean animate)")
    review = page.split("case READY:", 1)[1].split("default:", 1)[0]
    assert "review.describeChanges()" in review
    assert "importStatus.setAccessibilityLiveRegion" in review
    assert "editReview(APPEARANCE)" in review and "editReview(MIGRATE)" in review
    assert "You're all set" not in review
    route = java_block(host, "private void advanceFromMigration(ImportTransitionConsent consent)")
    assert "!returning && !shouldReview()" in route and "complete(false, false, false, consent);" in route
    back = java_block(host, "private void previousPage()")
    assert "if (reviewEditPage == page)" in back and "page = READY;" in back
    assert "args.putInt(STATE_REVIEW_EDIT, reviewEditPage)" in host
    assert "reviewEditPage == APPEARANCE" in java_block(host, "public void restoreSelfArgs(Bundle args)")
    complete = java_block(host, "private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin,")
    assert "!appearanceCommitAttempted && current != null && current.hasChanges()" in complete
    assert complete.index("appearanceCommitAttempted = true") < complete.index("current.apply()")
    assert complete.index("appearanceCommitRestart = false;") < complete.index("current.apply()")
    assert "appearanceCommitPartial = current.didApplyFail()" in complete
    assert "current.didBooleanApplyFail()" in complete and "current.didThemeApplyFail()" in complete and "current.didFontApplyUnconfirmed()" in complete and "R.string.OBAppearanceSavePartial" in complete
    assert "current.snapshot().needsNavigationRestart()" not in complete
    assert "if (appearanceCommitAttempted) renderPage(false)" in complete
    assert "args.putBoolean(STATE_APPLY_ATTEMPTED, appearanceCommitAttempted)" in host


def test_review_handoff_recovery_and_live_receipt():
    host = (BASE / "MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    complete = java_block(host, "private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin,")
    assert "appearanceCommitPartial = true" in complete
    failure = complete.split("} catch (RuntimeException e) {", 1)[1].split("\n            }", 1)[0]
    assert "appearanceCommitRestart = false;" in failure and "appearanceCommitPartial = true;" in failure
    assert "if (!handled[0] && !isFinished) recoverCompletion();" in complete
    assert "appearanceCommitRestart = false;" in complete
    recovery = java_block(host, "private void recoverCompletion()")
    assert "completing = false" in recovery and "page = READY" in recovery
    assert "apply()" not in recovery
    chrome = java_block(host, "private void updateChrome()")
    assert "R.string.OBLatestImportReceipt" in chrome and "seenImported" in chrome
