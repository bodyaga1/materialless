"""Layout presets operate only on advertised draft fields."""
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
ONBOARDING = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"

HARNESS = r"""
import app.exteraless.onboarding.OnboardingPreferenceDraft;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;

public class LayoutPresetTest {
    static void expect(boolean ok, String m) { if (!ok) throw new AssertionError(m); }
    public static void main(String[] args) {
        OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(STYLE_MATERIAL, true, false, false, true, 3);
        expect(d.selectedLayoutPreset() == PRESET_CURRENT && !d.hasChanges(), "opening unchanged");
        d.theme = THEME_DARK;
        d.font = 2;
        d.chooseLayoutPreset(PRESET_SIGNATURE);
        expect(d.style == STYLE_EXPRESSIVE && d.cards && d.dock, "signature matches visible description");
        expect(d.theme == THEME_DARK && d.font == 2 && !d.motion && d.large, "other draft choices preserved");
        d.cards = false;
        expect(d.selectedLayoutPreset() == PRESET_CUSTOM, "advanced override has custom selection");
        d.chooseLayoutPreset(PRESET_CLASSIC);
        expect(d.style == STYLE_CLASSIC && d.dock && !d.cards, "classic preserves hidden draft fields");
        d.chooseLayoutPreset(PRESET_COMPACT);
        expect(d.style == STYLE_MATERIAL && !d.cards && !d.dock, "compact matches description");
        OnboardingPreferenceDraft copy = d.copy();
        expect(copy.selectedLayoutPreset() == PRESET_COMPACT && copy.dockChanges(), "preserve choice and baseline");
        copy.restoreLayoutPreset(PRESET_SIGNATURE);
        expect(copy.selectedLayoutPreset() == PRESET_COMPACT && !copy.dock, "restore selection metadata cannot change prefs");
        copy.chooseLayoutPreset(PRESET_CURRENT);
        expect(copy.style == STYLE_MATERIAL && copy.dock && !copy.cards && !copy.dockChanges(), "current resets layout only");
        expect(copy.theme == THEME_DARK && copy.font == 2 && copy.hasChanges(), "explicit theme/font remain");
        copy.theme = THEME_KEEP;
        copy.font = FONT_KEEP;
        expect(!copy.hasChanges(), "return to baseline no writes");
        OnboardingPreferenceDraft currentSignature = new OnboardingPreferenceDraft(STYLE_EXPRESSIVE,true,true,true,false,0);
        currentSignature.chooseLayoutPreset(PRESET_SIGNATURE);
        expect(currentSignature.selectedLayoutPreset() == PRESET_SIGNATURE && !currentSignature.hasChanges(), "matching preset selected without writes");
    }
}
"""


def test_layout_presets_and_copy_are_non_destructive(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    java = tmp_path / "LayoutPresetTest.java"
    java.write_text(HARNESS, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                    str(ONBOARDING / "OnboardingPreferenceDraft.java"), str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "LayoutPresetTest"], check=True)


def test_progressive_controls_and_preview_reuse():
    source = (ONBOARDING / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    host = (ONBOARDING / "MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    assert "advancedOptions.setVisibility(advancedExpanded ? View.VISIBLE : View.GONE)" in source
    assert "draft.chooseLayoutPreset(preset)" in source and "toggleRefreshers" in source
    assert 'b.putBoolean("advancedExpanded", advancedExpanded)' in source
    assert 'b.putInt("layoutPreset", value.selectedLayoutPreset())' in source
    assert "personalization.placePreview(pinPreview)" in host
    assert "appearancePreviewSlot.removeAllViews()" in host
    resources = (ROOT / "TMessagesProj/src/main/res/values/strings_oe_onboarding.xml").read_text()
    assert "Settings styling and motion aren\\'t shown here" in resources
    assert "More space in settings · not chat rows" in resources
    assert "checked ? \"✓ \" + title : title" in source
