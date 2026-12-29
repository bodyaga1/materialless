"""Exercise the onboarding draft with the real production class, without Android."""
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
DRAFT = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding/OnboardingPreferenceDraft.java"

HARNESS = r"""
import app.exteraless.onboarding.OnboardingPreferenceDraft;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;

public class OnboardingPreferenceDraftTest {
    private static void check(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }

    private static void unchanged() {
        OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(STYLE_EXPRESSIVE, true, true, true, false, 2);
        check(!d.hasChanges(), "Opening the wizard must not dirty existing settings");
        check(!d.dockChanges(), "Opening the wizard must not restart navigation");
        check(d.appearanceOptionsEnabled(), "Expressive appearance choices should be available");
        check(d.style == STYLE_EXPRESSIVE && d.dock && d.cards && d.motion && !d.large,
                "Existing choices must be reflected in the draft");
        check(d.theme == THEME_KEEP, "Opening must preserve the current theme");
    }

    private static void changeAndRevert() {
        OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(STYLE_MATERIAL, false, true, true, false, 2);
        d.cards = false;
        check(d.hasChanges(), "Changed card setting must be staged");
        check(!d.dockChanges(), "Changing cards does not require dock reconstruction");
        d.cards = true;
        check(!d.hasChanges(), "Returning to the initial value must clear the staged change");
        d.dock = true;
        check(d.hasChanges() && d.dockChanges(), "Changing effective dock must be detected");
        d.dock = false;
        check(!d.hasChanges() && !d.dockChanges(), "Returning dock to initial state must clear restart");
    }

    private static void classicPreservesOptions() {
        OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(STYLE_CLASSIC, true, true, true, false, 2);
        check(!d.appearanceOptionsEnabled(), "Classic mode hides redesign-specific options");
        d.dock = false;
        d.cards = false;
        d.motion = false;
        d.large = true;
        d.font = 3;
        check(!d.hasChanges(), "Invisible redesign subpreferences must not be overwritten");
        check(!d.dockChanges(), "Hidden dock preference must not trigger a restart");
        d.style = STYLE_EXPRESSIVE;
        check(d.appearanceOptionsEnabled() && d.hasChanges(), "Switching from Classic must apply requested style");
    }

    private static void effectiveDock() {
        OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(STYLE_EXPRESSIVE, true, true, true, false, 2);
        d.style = STYLE_CLASSIC;
        check(d.hasChanges(), "Turning redesigns off changes the style");
        check(d.dockChanges(), "Turning redesigns off removes an effective floating dock");
        check(d.dock, "Turning redesigns off must not clear the hidden dock preference");
        d.style = STYLE_EXPRESSIVE;
        check(!d.hasChanges() && !d.dockChanges(), "Restoring style restores effective initial state");

        OnboardingPreferenceDraft classic = new OnboardingPreferenceDraft(STYLE_CLASSIC, true, true, true, false, 2);
        classic.style = STYLE_EXPRESSIVE;
        check(classic.dockChanges(), "Turning redesigns on with saved enabled dock must recreate effective dock");
    }

    private static void copyPreservesBaseline() {
        OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(STYLE_MATERIAL, true, false, true, false, 2);
        d.style = STYLE_EXPRESSIVE;
        d.cards = true;
        d.theme = THEME_LIGHT;
        d.large = true;
        OnboardingPreferenceDraft copy = d.copy();
        check(copy != d && copy.hasChanges(), "Snapshot must keep the original dirty baseline");
        check(copy.style == d.style && copy.dock == d.dock && copy.cards == d.cards
                && copy.motion == d.motion && copy.large == d.large && copy.theme == d.theme
                && copy.font == d.font, "Snapshot must preserve all working choices");
        copy.cards = false;
        copy.style = STYLE_MATERIAL;
        copy.theme = THEME_KEEP;
        copy.large = false;
        check(!copy.hasChanges(), "Snapshot revert compares to original, not to staged values at copy time");
        check(d.hasChanges() && d.cards && d.style == STYLE_EXPRESSIVE && d.large,
                "Changing a recreated draft must not mutate old instance");
    }

    private static void expandedStudio() {
        OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(STYLE_EXPRESSIVE, false, true, true, false, 1, 2, 0, 1);
        check(!d.hasChanges(), "reading shape preferences never stages writes");
        d.avatarShape = 13; d.composerShape = 26; d.avatarPosition = 2;
        check(d.changeMask() == (CHANGE_AVATAR_SHAPE | CHANGE_COMPOSER_SHAPE | CHANGE_AVATAR_POSITION), "three staged appearance deltas");
        OnboardingPreferenceDraft copy = d.copy(); check(copy.changeMask()==d.changeMask(), "snapshot retains new choices");
        copy.style=STYLE_CLASSIC;
        check(copy.changeMask()==CHANGE_STYLE, "classic preserves dormant shapes");
        copy.style=STYLE_EXPRESSIVE; copy.avatarShape=2; copy.composerShape=0; copy.avatarPosition=1;
        check(!copy.hasChanges(), "return to initial choices does not write");
        int[] baseline={1,300,1,1,1,1,0,1,1,1,1,1,2,1,1,0,1,100,0,1};
        copy.animations.fillMissing(baseline);
        check(!copy.hasChanges(), "reading old animation preferences is not an edit");
        copy.animations.set(OnboardingPreferenceDraft.MotionChoices.TYPE_SPEED,450);
        copy.animations.set(OnboardingPreferenceDraft.MotionChoices.WAVE,0);
        copy.animations.set(OnboardingPreferenceDraft.MotionChoices.TYPE_PARTICLES,99);
        check(copy.changeMask()==CHANGE_ANIMATIONS && copy.animations.get(OnboardingPreferenceDraft.MotionChoices.TYPE_PARTICLES)==0, "valid staged animation changes only");
        OnboardingPreferenceDraft motionCopy=copy.copy();
        check(motionCopy.animations.changed(OnboardingPreferenceDraft.MotionChoices.TYPE_SPEED), "motion snapshot preserves pending changes");
        motionCopy.style=STYLE_CLASSIC;
        check(motionCopy.changeMask()==CHANGE_STYLE, "classic does not write dormant animation options");
        copy.initialPlayerStyle=0; copy.playerStyle=1;
        copy.initialMessageActions="1:0:"; copy.messageActions="1:1:";
        check(copy.changeMask()==(CHANGE_ANIMATIONS|CHANGE_PLAYER|CHANGE_ACTIONS), "player and message choices are staged");
        OnboardingPreferenceDraft extra=copy.copy();
        check(extra.playerStyle==1 && "1:1:".equals(extra.messageActions), "snapshot preserves extra choices");
        extra.style=STYLE_CLASSIC; check(extra.changeMask()==CHANGE_STYLE, "classic leaves extras dormant");
    }

    private static void themeAndFont() {
        OnboardingPreferenceDraft d = new OnboardingPreferenceDraft(STYLE_CLASSIC, true, true, true, false, 2);
        d.font = 3;
        check(!d.fontChanges() && !d.hasChanges(), "Classic mode must preserve hidden font preference");
        d.theme = THEME_DARK;
        check(d.hasChanges() && !d.dockChanges(), "Theme remains independent of redesigns");
        d.theme = THEME_KEEP;
        d.style = STYLE_MATERIAL;
        check(d.fontChanges(), "Exposed font choice must now be detected");
        d.font = 2;
        check(!d.fontChanges(), "Re-selecting active font is not a new font setting");
        d.font = FONT_KEEP;
        check(!d.fontChanges(), "Keep-current font is not a write");

        OnboardingPreferenceDraft invalid = new OnboardingPreferenceDraft(99, false, false, false, false, -10);
        check(invalid.style == STYLE_MATERIAL && invalid.initialFont == 0,
                "Invalid persisted values must have a safe baseline");
        check(validTheme(99) == THEME_KEEP && validStyle(-1) == STYLE_MATERIAL,
                "Invalid saved draft values must be normalized");
    }

    public static void main(String[] args) {
        switch (args[0]) {
            case "unchanged": unchanged(); break;
            case "expanded": expandedStudio(); break;
            case "revert": changeAndRevert(); break;
            case "classic": classicPreservesOptions(); break;
            case "effective-dock": effectiveDock(); break;
            case "copy": copyPreservesBaseline(); break;
            case "theme-font": themeAndFont(); break;
            default: throw new AssertionError(args[0]);
        }
    }
}
"""


@pytest.fixture(scope="module")
def draft_classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    out = tmp_path_factory.mktemp("onboarding-preferences")
    harness = out / "OnboardingPreferenceDraftTest.java"
    harness.write_text(HARNESS, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), str(DRAFT), str(harness)], check=True)
    return out


@pytest.mark.parametrize("scenario", ["unchanged", "expanded", "revert", "classic", "effective-dock", "copy", "theme-font"])
def test_welcome_draft_preserves_existing_choices(draft_classes, scenario):
    subprocess.run(["java", "-ea", "-cp", str(draft_classes), "OnboardingPreferenceDraftTest", scenario], check=True)
