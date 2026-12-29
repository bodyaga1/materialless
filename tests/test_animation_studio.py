"""Preset bounds, production motion-policy behavior and real settings route wiring."""
from pathlib import Path
import subprocess

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
APP = JAVA / "app/exteraless"
UI = JAVA / "org/telegram/ui"

def test_preset_tokens(tmp_path):
    test = tmp_path / "MotionTokensTest.java"
    test.write_text("""import app.exteraless.appearance.MotionPreset;
    public class MotionTokensTest {
        public static void main(String[] args) {
            assert MotionPreset.fromId(-1)==MotionPreset.SPRING;
            assert MotionPreset.fromId(4)==MotionPreset.SPRING;
            assert MotionPreset.SPRING.duration(240)==240;
            assert MotionPreset.SMOOTH.duration(240)==276;
            assert MotionPreset.FAST.duration(240)==156;
            assert MotionPreset.MINIMAL.duration(240)==108;
            assert MotionPreset.SPRING.tension(.9f)==.9f;
            assert MotionPreset.SMOOTH.tension(.9f)==0f;
            assert MotionPreset.MINIMAL.pressDepth(.1f)<.03f;
            for (MotionPreset p:MotionPreset.values()) {
                assert MotionPreset.fromId(p.ordinal())==p;
                assert p.duration(0)==0;
                assert p.duration(80)>0 && p.duration(350)<=403;
                assert p.pressDepth(.1f)>=0 && p.pressDepth(.1f)<=.1f;
            }
        }
    }""")
    subprocess.run(["javac", "-d", str(tmp_path), str(APP/"appearance/MotionPreset.java"), str(test)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "MotionTokensTest"], check=True)

def test_settings_entry_preview_and_real_consumers():
    settings = (APP/"settings/MateriallessSettingsActivity.java").read_text()
    studio = (APP/"settings/AnimationStudioActivity.java").read_text()
    motion = (APP/"appearance/MaterialMotion.java").read_text()
    preference = (APP/"settingslist/ExpressivePreference.java").read_text()
    header = (UI/"ActionBar/ActionBar.java").read_text()
    route = (UI/"ActionBar/ActionBarLayout.java").read_text()
    profile = (UI/"ProfileActivity.java").read_text()
    composer = (APP/"components/ComposerActionButton.java").read_text()
    tabs = (APP/"appearance/MainTabsUiHelper.java").read_text()
    assert 'link("animationStudio"' in settings and "presentFragment(new AnimationStudioActivity())" in settings
    assert "MaterialMotion.savePreset(preset)" in studio and "MaterialMotion.savePreset(MotionPreset.SPRING)" in studio
    assert "previewPress.setOnClickListener(v -> play())" in studio
    assert "if (!MaterialMotion.enabled() || from <= 0)" in studio
    assert "if (animator != null) animator.cancel();" in studio
    assert 'ValueAnimator.areAnimatorsEnabled()' in motion and 'view_animations' in motion and 'LiteMode.isPowerSaverApplied()' in motion
    assert "ScaleStateListAnimator.reset(view)" in motion and "preset.pressDepth(scale)" in motion
    assert "refreshPressMotion();" in preference and "super.setPressed(pressed)" in preference
    assert "if (separateGlassButtons)" in header and "MaterialMotion.duration(app.exteraless.appearance.MaterialMotion.EMPHASIS)" in header
    assert "materialRoute = !preview && !predictiveBackInProgress && MaterialMotion.navigationTransitions()" in route
    assert "sectionMotion.duration()" in route and "materialChatRouteDuration = Math.max(1, MaterialMotion.duration(" in route
    assert "animator.setDuration(MaterialMotion.duration(MaterialMotion.ENTER))" in profile
    assert "resize.setDuration(MaterialMotion.duration(230))" in composer
    assert "selected.setDuration(MaterialMotion.duration(MaterialMotion.EMPHASIS))" in tabs
