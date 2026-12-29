"""Regression for stable inline action geometry during the pin navigation crossfade."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
CHAT = (ROOT / 'org/telegram/ui/ChatActivity.java').read_text()


def test_inline_action_uses_real_pinned_update_and_no_late_position_change():
    update = java_block(CHAT, 'private void updatePinnedMessageView(boolean animated, int animateToNext)')
    assert update.index('pinnedMessageButtonShown =') < update.index('updatePinnedListButton(animated)')
    assert 'buttonTextView.setOnClickListener(e -> {' in update
    assert 'chatActivityEnterView.didPressedBotButton(botButton, buttonMessage, buttonMessage)' in update
    assert 'GroupCallSheet.show(getContext(), currentAccount, 0L, slug, null)' in update
    assert 'openClickableLink(null, buttonTypeUrl.url, true, null, buttonMessage, false)' in update
    assert 'animateName || animateText || animateButton || animateImage != null' in update
    styled_action = java_block(update[update.index('boolean animateButton;'):], 'if (pinnedPlateStyle())')
    assert 'buttonTextView.setTranslationY(0f)' in styled_action
    assert 'pinnedMessageButton[0].setTranslationY(0f)' in styled_action
    assert 'ObjectAnimator.ofFloat(pinnedMessageButton[0], View.ALPHA, 0f)' in styled_action
    assert 'View.TRANSLATION_Y' not in styled_action
    assert 'buttonTextView.setAlpha(1f)' in update
    margins = java_block(CHAT, 'private void applyPinnedPlateMargins()')
    assert 'setPinnedMargins(pinnedMessageButton[a], -1, buttonRight)' in margins
    assert 'pinnedPlateRightInsetPx() + dp(12)' not in margins
    assert 'applyPinnedPlateMargins();' in java_block(CHAT[CHAT.index('private void createPinnedMessageView('):], 'protected void onMeasure(')
    circles = java_block(CHAT, 'private void alignPinnedButtonsWithActionBarMenu()')
    assert 'pinnedMessageView.getWidth() - dp(23)' in circles
    assert 'new View[]{pinnedListButton, closePinned, pinnedProgress}' in circles
    assert 'v.setTranslationX(target - current)' in circles
    assert 'pinnedMessageButtonShown' not in circles



@pytest.mark.skipif(not shutil.which('javac'), reason='JDK required')
def test_real_geometry_helpers_stay_anchored_across_animation_and_reversal(tmp_path):
    methods = '\n'.join(java_block(CHAT, method) for method in (
        'private boolean pinnedHasRightCircle()',
        'private int pinnedPlateRightInsetPx()',
        'private int pinnedTextRightMarginPx()',
        'private void applyPinnedPlateMargins()',
    ))
    probe = tmp_path / 'PinnedActionProbe.java'
    probe.write_text("""
class View {
    static final int VISIBLE=0, INVISIBLE=4, GONE=8;
    int visibility=INVISIBLE,right,left;
    int getVisibility(){return visibility;}
}
public class PinnedActionProbe {
    boolean styled=true,pinnedMessageButtonShown,lastPinnedHasRightCircle;
    View pinnedListButton=new View(), closePinned=new View(), pinnedProgress=new View();
    View pinnedMessageView=new View(), pinnedCounterTextView=new View(), pinnedLineView=new View();
    View[] pinnedNameTextView={new View(),new View()}, pinnedMessageTextView={new View(),new View()};
    View[] pinnedMessageButton={new View(),new View()}, pinnedMessageImageView={new View(),new View()};
    int pinnedButtonWidthPx;
    float density=1f;
    boolean pinnedPlateStyle(){return styled;}
    int dp(int x){return (int)Math.ceil(x*density);}
    int pinnedPlateShiftPx(){return dp(18)-dp(13);}
    void setPinnedMargins(View v,int left,int right){
        if(left>=0)v.left=left;
        if(right>=0)v.right=right;
    }
""" + methods + """
    void check(boolean b){if(!b)throw new AssertionError();}
    void anchored(int width){
        applyPinnedPlateMargins();
        for(int i=0;i<2;i++)check(pinnedMessageButton[i].right==dp(4)+dp(12));
        for(int i=0;i<2;i++)check(pinnedMessageTextView[i].right==width && pinnedNameTextView[i].right==width);
    }
    void run(){
        for(float d:new float[]{1f,1.25f,2.625f,3.5f}){
            density=d;
            pinnedListButton.visibility=View.VISIBLE;
            pinnedMessageButtonShown=false;pinnedButtonWidthPx=0;
            anchored(dp(46)+dp(12)); // old pin has no inline action
            pinnedMessageButtonShown=true;pinnedButtonWidthPx=dp(150);
            int inlineMargin=dp(4)+dp(12)+dp(150)+dp(8);
            for(int i=0;i<8;i++){ // outgoing circle may stay visible until its animator ends
                pinnedListButton.visibility=(i&1)==0?View.VISIBLE:View.INVISIBLE;
                closePinned.visibility=(i&2)==0?View.VISIBLE:View.GONE;
                pinnedProgress.visibility=(i&4)==0?View.VISIBLE:View.INVISIBLE;
                anchored(inlineMargin);
            }
            // Return to a pin with a visible circle while the previous inline action fades away.
            pinnedMessageButtonShown=false;pinnedButtonWidthPx=0;
            pinnedListButton.visibility=View.VISIBLE;
            anchored(dp(46)+dp(12));
            // Rapid reversal (including a progress spinner) must never alter the action edge.
            pinnedMessageButtonShown=true;pinnedButtonWidthPx=dp(150);
            anchored(inlineMargin);
            pinnedMessageButtonShown=false;pinnedButtonWidthPx=0;
            pinnedListButton.visibility=View.INVISIBLE;pinnedProgress.visibility=View.VISIBLE;
            anchored(dp(46)+dp(12));
            // Classic geometry is unchanged.
            styled=false;
            check(pinnedTextRightMarginPx()==dp(44));
            pinnedButtonWidthPx=dp(150);check(pinnedTextRightMarginPx()==dp(150)+dp(22));
            styled=true;
        }
    }
    public static void main(String[] args){new PinnedActionProbe().run();}
}
""")
    subprocess.run(['javac', str(probe)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'PinnedActionProbe'], check=True)
