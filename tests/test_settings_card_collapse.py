"""Profile card animation is reversible, sequential and follows the visible settings list."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
CARD = JAVA / "app/exteraless/settingslist/ExpressiveSettings.java"
ACTIVITY = JAVA / "org/telegram/ui/SettingsActivity.java"


def test_stages_follow_scroll_without_relayout(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    method = java_block(CARD.read_text(), "static float collapseStage(")
    probe = tmp_path / "CollapseProbe.java"
    probe.write_text("public class CollapseProbe {\n" + method + """
        static void check(boolean b) { if (!b) throw new AssertionError(); }
        public static void main(String[] args) {
            for (float height : new float[]{100, 148, 240, 340, 480}) {
                for (float split : new float[]{1, height*.25f, height*.7f, height-1}) {
                    float lastI=0, lastA=0;
                    for (int n=-10; n<=height+10; n++) {
                        float i=collapseStage(n,0,split), a=collapseStage(n,split,height);
                        check(i>=lastI && a>=lastA && i>=0 && a>=0 && i<=1 && a<=1);
                        check(a==0 || i==1); // no action begins before identity is gone
                        lastI=i; lastA=a;
                    }
                    check(collapseStage(split,0,split)==1);
                    check(collapseStage(split,split,height)==0);
                    check(collapseStage(height,split,height)==1);
                    check(collapseStage(-10,0,split)==0); // reverse and overscroll restore
                    check(collapseStage(-10,split,height)==0);
                }
            }
        }
    }
""")
    subprocess.run([javac, str(probe)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "CollapseProbe"], check=True)


def test_settings_entrypoint_and_toggle_restore_normal_layout():
    activity = ACTIVITY.read_text()
    card = CARD.read_text()
    callback = java_block(activity, "private void updateExpressiveCardCollapse()")
    assert "updateExpressiveCardCollapse();" in activity
    assert "plateBottomPx() - listView.getY() - getListItemTop(card)" in callback
    assert "findContainingItemView(card)" in callback
    assert "settingsCardCollapse()" in callback and "MaterialMotion.enabled()" in callback
    assert "searchItem.isSearchFieldVisible2()" in callback
    assert "expressive.setCollapseOffset(0f)" in callback
    assert "simpleActionBar.setTitle(getString(R.string.Settings))" in activity
    morph = java_block(card, "public void setCollapseOffset(")
    assert "setLayoutParams" not in morph and "requestLayout" not in morph
    assert "avatarView.setStateListAnimator(null)" in morph and "press(avatarView)" in morph
    assert "collapseText(nameView, identity)" in morph and "collapseText(subView, identity)" in morph
    assert "buttons.setScaleX" in morph and "cardSurface.setAlpha" in morph
    assert "View.INVISIBLE" in morph
    config = (JAVA / "app/exteraless/features/BuiltInFeatures.java").read_text()
    settings = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    backup = (JAVA / "tw/nekomimi/nekogram/helpers/SettingsBackupPolicy.java").read_text()
    assert 'SETTINGS_CARD_COLLAPSE = "settings_card_collapse"' in config
    assert 'toggle("settingsCardCollapse"' in settings
    assert backup.count('"settings_card_collapse"') == 2
