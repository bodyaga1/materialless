"""Late call capabilities and lazy fade-in must not occupy the title capsule."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CHAT = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
BAR = (ROOT / "org/telegram/ui/ActionBar/ActionBar.java").read_text()
ITEM = (ROOT / "org/telegram/ui/ActionBar/ActionBarMenuItem.java").read_text()


def test_direct_audio_call_routes_recheck_header_and_same_width():
    assert "audioCallIconItem = null;" in CHAT
    assert "lastWidth != widthSize || lastAudioCallAsIcon != showAudioCallAsIcon" in CHAT
    assert "lastAudioCallAsIcon = showAudioCallAsIcon" in CHAT
    assert CHAT.count("showAudioCallAsIcon = canShowDirectAudioCall(") >= 4
    preview = java_block(CHAT, "public void setInPreviewMode(boolean value)")
    assert "audioCallIconItem.setVisibility(showAudioCallAsIcon ? View.VISIBLE : View.GONE)" in preview
    assert "headerItem.showSubItem(call, true)" in CHAT
    assert "if (showAudioCallAsIcon && !showSearchAsIcon)" in CHAT
    mode = java_block(BAR, "public void setSeparateGlassButtons(boolean value)")
    assert "requestLayout();" in mode
    draw = java_block(BAR, "protected void dispatchDraw(Canvas canvas)", after="public void draw(@NonNull Canvas canvas)")
    assert "Math.max(animatedMenuWidth, liveMenuWidth)" in draw
    assert "menu.getItemsWidth() - dp(2)" in draw
    assert "rightDefault = getWidth() - rightOffset" in draw


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_actual_alpha_boundary_and_call_policy(tmp_path):
    alpha = java_block(ITEM, "public void setAlpha(float alpha)", after="private static boolean isCenterTitleEnabled()")
    policy = java_block(CHAT, "private boolean canShowDirectAudioCall(")
    policy = policy.replace("app.exteraless.appearance.ChatHeaderUiHelper", "ChatHeaderUiHelper")
    probe = tmp_path / "CallHeaderProbe.java"
    probe.write_text('''
class CallHeaderProbe {
  static final int VISIBLE=0, GONE=8, MODE_DEFAULT=0;
  static class ViewParent { ViewParent parent; ViewParent getParent(){return parent;} }
  static class View extends ViewParent {
    float alpha=1; int visibility=VISIBLE; int requests;
    float getAlpha(){return alpha;} int getVisibility(){return visibility;}
    public void setAlpha(float value){alpha=value;} void requestLayout(){requests++;}
  }
  static class ActionBar extends View {
    boolean separate; int checks; void checkMenuItemsWidth(){checks++;}
    boolean hasSeparateGlassButtons(){return separate;}
  }
  static class ActionBarMenu extends ViewParent { ActionBar parentActionBar; }
  static class Item extends View {
    boolean centerTitleVisibleForPartialAlpha, centered; ActionBarMenu parentMenu;
    boolean isCenterTitleEnabled(){return centered;}
    boolean isVisibleForCenterTitle(){return visibility==VISIBLE && (alpha>=1 || alpha>0 && centerTitleVisibleForPartialAlpha);}
    '''+alpha+'''
  }
  static class TLRPC { static class UserFull {boolean phone_calls_available=true;} }
  static class UserObject {static boolean reply; static boolean isReplyUser(Object u){return reply;}}
  static class ChatsConfig {static Flag hideCallButton=new Flag(); static class Flag {boolean state; boolean Bool(){return state;}}}
  static class ChatHeaderUiHelper {static boolean separate;static boolean isSeparateButtonsStyle(){return separate;}}
  Object audioCallIconItem=new Object(), currentUser=new Object();
  int chatMode=MODE_DEFAULT, threadMessageId=0;
  boolean isTopic, inPreviewMode, report, centered, bottomPreviewChromeExpanding;
  ActionBar actionBar=new ActionBar();
  boolean isReport(){return report;} boolean isTitleCentered(){return centered;}
  '''+policy+'''
  static void check(boolean b){if(!b)throw new AssertionError();}
  public static void main(String[] args){
    var p=new CallHeaderProbe(); var menu=new ActionBarMenu(); menu.parentActionBar=p.actionBar; menu.parent=p.actionBar;
    var item=new Item(); item.parentMenu=menu; item.parent=menu;
    // Layout ran while the delayed call fade had zero alpha; then the first
    // visible frame must refresh menu width even with left-aligned text.
    item.alpha=0; item.setAlpha(.01f);check(p.actionBar.checks==1);
    item.setAlpha(.5f);item.setAlpha(1);check(p.actionBar.checks==1);
    item.setAlpha(0);check(p.actionBar.checks==2);
    item.visibility=GONE;item.setAlpha(.5f);check(p.actionBar.checks==2);
    item.visibility=VISIBLE;item.centered=true;item.alpha=0;
    item.setAlpha(.1f);check(p.actionBar.checks==3 && p.actionBar.requests==1);
    var full=new TLRPC.UserFull();check(p.canShowDirectAudioCall(full));
    p.actionBar.separate=true;check(!p.canShowDirectAudioCall(full));
    p.actionBar.separate=false;ChatHeaderUiHelper.separate=true;check(!p.canShowDirectAudioCall(full));
    ChatHeaderUiHelper.separate=false;p.inPreviewMode=true;check(!p.canShowDirectAudioCall(full));
    p.inPreviewMode=false;p.centered=true;check(!p.canShowDirectAudioCall(full));
    p.centered=false;ChatsConfig.hideCallButton.state=true;check(!p.canShowDirectAudioCall(full));
    ChatsConfig.hideCallButton.state=false;full.phone_calls_available=false;check(!p.canShowDirectAudioCall(full));
    full.phone_calls_available=true;p.audioCallIconItem=null;check(!p.canShowDirectAudioCall(full));
    p.audioCallIconItem=new Object();p.threadMessageId=55;check(!p.canShowDirectAudioCall(full));
    p.isTopic=true;check(p.canShowDirectAudioCall(full));
  }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True, timeout=30)
    subprocess.run(["java", "-cp", str(tmp_path), "CallHeaderProbe"], check=True, timeout=30)
