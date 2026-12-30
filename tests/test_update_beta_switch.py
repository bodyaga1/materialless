"""Update-screen beta switch uses the same slot and theme roles as Settings."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
SCREEN = (ROOT / 'app/exteraless/settings/MateriallessUpdateActivity.java').read_text()
PREFERENCE = (ROOT / 'app/exteraless/settingslist/ExpressivePreference.java').read_text()
HELPER = (ROOT / 'app/exteraless/appearance/Material3SwitchHelper.java').read_text()
SWITCH = (ROOT / 'org/telegram/ui/Components/Switch.java').read_text()


def test_entrypoint_style_accessibility_and_preference_binding():
    settings = (ROOT / 'app/exteraless/settings/MateriallessSettingsActivity.java').read_text()
    assert 'presentFragment(new MateriallessUpdateActivity())' in settings
    roles = 'Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite'
    assert roles in ' '.join(PREFERENCE.split())
    assert roles in ' '.join(SCREEN.split())
    assert 'dp(37), dp(36)' in SCREEN and 'dp(37), dp(36)' in PREFERENCE
    assert 'll(dp(37), dp(36), 0, dp(8), 0, dp(7), 0)' in SCREEN
    assert 'betaRow.setClipChildren(false)' in SCREEN
    assert 'betaSwitch.setClickable(false)' in SCREEN and 'betaSwitch.setFocusable(false)' in SCREEN
    assert 'betaSwitch.setCheckedImmediately(GitHubUpdater.betaUpdates())' in SCREEN
    assert 'info.setChecked(GitHubUpdater.betaUpdates())' in SCREEN
    assert 'betaSwitch.setChecked(betaEnabled, betaSwitch.isAttachedToWindow()' in SCREEN
    assert 'betaRow.setLayoutDirection(LocaleController.isRTL' in SCREEN
    assert 'betaRow.setBaselineAligned(false)' in SCREEN
    assert 'betaSwitch.invalidate()' in SCREEN


def test_actual_switch_geometry_fits_reserved_slot_and_click_uses_current_preference(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    helper = ''.join(java_block(HELPER, start) for start in ('private static float scaled(', 'public static void setTrackBounds(', 'public static float thumbCenterX('))
    helper = helper.replace('org.telegram.messenger.LocaleController', 'LocaleController')
    callback_block = java_block(SCREEN, 'betaRow.setOnClickListener(v -> {')
    # The actual click listener wrapper is not a method; reuse its body verbatim.
    callback = callback_block[callback_block.index('{')+1:callback_block.rindex('}')]
    extera = java_block(SWITCH, 'private void drawExteraSwitch(')
    left = next(line.strip() for line in extera.splitlines() if 'final float trackLeft =' in line)
    right = next(line.strip() for line in extera.splitlines() if 'final float trackRight =' in line)
    probe = tmp_path / 'UpdateSwitchProbe.java'
    probe.write_text('''class UpdateSwitchProbe {
        static float density=1;
        static int dp(float d){return (int)Math.ceil(d*density);}
        static class AndroidUtilities {static float dpf2(float d){return d*density;}}
        static class Utilities {static float clamp01(float f){return Math.min(1,Math.max(0,f));}}
        static class LocaleController {static boolean isRTL;}
        static class RectF {
            float left, right, top, bottom;
            void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
        }
        static class GitHubUpdater {
            static boolean beta,checking,downloading;static int calls;
            static boolean betaUpdates(){return beta;}
            static void setBetaUpdates(boolean enabled){beta=enabled;}
            static boolean isChecking(){return checking;}
            static boolean isDownloading(){return downloading;}
            static void checkNow(Runnable done){calls++;done.run();}
        }
        boolean destroyed;int refreshes;void refresh(){refreshes++;}
        void tap(){''' + callback + '''}
    ''' + helper + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args){
            UpdateSwitchProbe ui=new UpdateSwitchProbe();
            ui.tap();check(GitHubUpdater.beta&&GitHubUpdater.calls==1);
            ui.tap();check(!GitHubUpdater.beta&&GitHubUpdater.calls==2);
            GitHubUpdater.checking=true;ui.tap();check(GitHubUpdater.beta&&GitHubUpdater.calls==2);
            GitHubUpdater.checking=false;GitHubUpdater.downloading=true;
            ui.tap();check(!GitHubUpdater.beta&&GitHubUpdater.calls==2);
            GitHubUpdater.downloading=false;
            ui=new UpdateSwitchProbe();ui.tap();check(GitHubUpdater.beta&&GitHubUpdater.calls==3);
            for(float d:new float[]{.75f,1,1.25f,1.5f,2,2.625f,3,3.5f,4}){
                density=d;int measuredWidth=dp(37),height=dp(36);
                RectF rect=new RectF();setTrackBounds(rect,measuredWidth,height);
                for(boolean rtl:new boolean[]{false,true}){
                    LocaleController.isRTL=rtl;
                    int start=dp(rtl?7:8),end=dp(rtl?8:7);
                    check(rect.left>=-start&&rect.right<=measuredWidth+end);
                    check(rect.top>=0&&rect.bottom<=height);
                    check((thumbCenterX(measuredWidth,1)>thumbCenterX(measuredWidth,0))!=rtl);
                    ''' + left + '\n' + right + '\n' + '''
                    check(trackLeft>=-start&&trackRight<=measuredWidth+end);
                }
            }
        }
    }''')
    subprocess.run(['javac',str(probe)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'UpdateSwitchProbe'],check=True)
