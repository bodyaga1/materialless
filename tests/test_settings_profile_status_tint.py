"""The actual Settings hero status follows Profile's resting colour, not cover pattern ink."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
SETTINGS = (JAVA / 'app/exteraless/settingslist/ExpressiveSettings.java').read_text()
PROFILE = (JAVA / 'org/telegram/ui/ProfileActivity.java').read_text()


def test_settings_rebind_and_theme_refresh_use_status_tint():
    entry = (JAVA / 'org/telegram/ui/SettingsActivity.java').read_text()
    assert 'expressive.setProfile(currentAccount, user, sb, getVersionName())' in entry
    assert 'expressive.applyColors()' in entry
    bind = java_block(SETTINGS, 'public void setProfile(')
    assert 'statusEmojiGift = badge != null' in bind
    assert bind.index('statusEmoji.set(status, false)') < bind.rindex('applyStatusEmojiColor()')
    assert bind.index('msg_premium_prolfilestar') < bind.rindex('applyStatusEmojiColor()')
    assert bind.index('applyStatusEmojiColor();', bind.index('statusEmoji.set(status, false)')) < bind.index('nameView.setRightDrawable(')
    assert 'profileAccount == account && profileOwner == user.id && statusEmojiGift' in bind
    assert 'applyStatusEmojiColor()' in java_block(SETTINGS, 'public void applyColors()')
    # The real renderer only applies color filters to text-color/default status emoji.
    animated = (JAVA / 'org/telegram/ui/Components/AnimatedEmojiDrawable.java').read_text()
    assert 'else if (canOverrideColor())' in java_block(animated, 'public void setColorFilter(@Nullable ColorFilter colorFilter)')
    assert 'MessageObject.isTextColorEmoji(document)' in java_block(animated, 'public boolean canOverrideColor()')


def test_settings_and_profile_real_color_methods_match(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    settings = java_block(SETTINGS, 'private void applyStatusEmojiColor()')
    profile = java_block(PROFILE, 'private void updateEmojiStatusDrawableColor(float progress)')
    probe = tmp_path / 'TintProbe.java'
    probe.write_text('''
import java.util.Objects;
public class TintProbe {
    static class Theme {
        static final int key_profile_verifiedBackground=1, key_player_actionBarTitle=2;
        static boolean dark;
        static boolean isCurrentThemeDark() {return dark;}
    }
    static class ColorUtils {
        static int blendARGB(int from, int to, float f) {
            int result=0;
            for(int bit=0;bit<=24;bit+=8)
                result |= (int)(((from>>>bit)&255)*(1-f) + ((to>>>bit)&255)*f) << bit;
            return result;
        }
    }
    static class AndroidUtilities {
        static int getOffsetColor(int a,int b,float f,float unit){return ColorUtils.blendARGB(a,b,f/unit);}
    }
    static class PeerColor {int getStoryColor1(boolean dark) {return dark ? 0xffec6a8b : 0xffb71b44;}}
    static class ColorSource {
        int color=0xff6997e9;
        int get(int key){return color;}
    }
    static class Status {
        Integer tint;
        void setColor(Integer color){tint=color;}
    }
    static class View {int redraws; void invalidate(){redraws++;}}
    PeerColor profileColor, peerColor;
    ColorSource colors=new ColorSource();
    boolean statusEmojiGift, wearingMateriallessGift;
    View nameView=new View();
    Status statusEmoji=new Status(), emojiStatusDrawable=new Status(), animatedStatusView=new Status();
    Status botVerificationDrawable, badgeDrawable;
    float mediaHeaderAnimationProgress, headerBlurFactor, lastEmojiStatusProgress;
    int getThemedColor(int key){return key==Theme.key_profile_verifiedBackground ? colors.color : 0xffeeeeee;}
    ''' + settings + '\n' + profile + '''
    void check(Integer expected) {
        applyStatusEmojiColor(); updateEmojiStatusDrawableColor(0f);
        if (!Objects.equals(statusEmoji.tint, emojiStatusDrawable.tint) || !Objects.equals(statusEmoji.tint, expected))
            throw new AssertionError("Settings="+statusEmoji.tint+" Profile="+emojiStatusDrawable.tint+" expected="+expected);
    }
    public static void main(String[] args) {
        TintProbe p=new TintProbe();
        p.check(0xff6997e9);
        p.colors.color=0xff00aaff; p.check(0xff00aaff);
        p.profileColor=p.peerColor=new PeerColor();
        Theme.dark=true; p.check(ColorUtils.blendARGB(0xffec6a8b,0xffffffff,.25f));
        Theme.dark=false; p.check(ColorUtils.blendARGB(0xffb71b44,0xffffffff,.25f));
        p.statusEmojiGift=p.wearingMateriallessGift=true; p.check(null);
        p.statusEmojiGift=p.wearingMateriallessGift=false; p.check(ColorUtils.blendARGB(0xffb71b44,0xffffffff,.25f));
        if(p.nameView.redraws!=6) throw new AssertionError("theme refresh must invalidate name");
    }
}
''')
    subprocess.run(['javac', str(probe)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'TintProbe'], check=True, timeout=30)
