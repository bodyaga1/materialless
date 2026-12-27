"""Regression checks for the native story card, compact reply and unchanged actions."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui/Stories"

def test_material_story_layout_and_reply(tmp_path):
    source = (ROOT / "PeerStoriesView.java").read_text()
    viewer = (ROOT / "StoryViewer.java").read_text()
    lines = (ROOT / "StoryLinesDrawable.java").read_text()
    like = (ROOT / "StoriesLikeButton.java").read_text()
    assert "layoutParams.leftMargin = layoutParams.rightMargin = dp(8)" in source
    assert "return useMaterialStoryLayout() ? 32 : 10" in source
    assert "final int reserve = dp(materialActions ? 92 : 64)" in source
    assert "top + viewPagerHeight + dp(12)" in source
    assert "replyParams.leftMargin = dp(16)" in source
    assert "replyParams.rightMargin = dp(16) + materialActionsWidth()" in source
    assert "share.width = share.height = dp(actions ? 56 : 40)" in source
    assert "share.rightMargin = dp(actions ? 8 : 0)" in source
    assert "materialReplyAttach, LayoutHelper.createFrame(56, 56" in source
    assert "if (showMaterialCollapsedReply()) openAttachMenu()" in source
    assert "chatActivityEnterView.openKeyboard()" in java_block(source, "private void createMaterialReplyView()")
    assert "if (showMaterialCollapsedReply()) return true" in source
    assert "if (showMaterialCollapsedReply()) return false" in source
    assert "view instanceof PeerStoriesView" in lines and "dp(material ? 12 : 5)" in lines and "dpf2(material ? 4 : 2)" in lines
    assert "setMaterialOutlineColor" in like and "sharedResources.likeDrawableFilled" in like
    assert "Math.max(getMeasuredWidth() / (float) renderer.getWidth()" in source
    assert "canvas.translate(storyAreasView.getLeft(), storyAreasView.getTop())" in source
    assert "storyAreasView.hasClickableViews(x - child.getX(), y - child.getY())" in source
    assert "ensureStoryVideoRenderer(context)" in viewer
    assert "SharedConfig.useSurfaceInStories && ATTACH_TO_FRAGMENT\n                && !app.exteraless.features.BuiltInFeatures.redesignsEnabled()" in viewer
    assert "SharedConfig.useSurfaceInStories =" not in viewer
    assert "peerStoriesView.getStoryCornerRadius()" in viewer
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    geometry = java_block(source, "if (materialStory) {\n            top = dp(8)")
    action_width = java_block(source, "private int materialActionsWidth()")
    reply = java_block(source, "private boolean showMaterialCollapsedReply()")
    f = tmp_path / "StoryProbe.java"
    f.write_text('''public class StoryProbe {
        static int dp(int d){return d;}
        static class AndroidUtilities {static int statusBarHeight=32;}
        static class View {static int VISIBLE=0,GONE=8;int visibility=0;int getVisibility(){return visibility;}}
        static class Gravity {static int CENTER=17;}
        static class LayoutParams {int leftMargin,rightMargin,height,width,topMargin,gravity;}
        static class Areas {LayoutParams lp=new LayoutParams();LayoutParams getLayoutParams(){return lp;}}
        static class Viewer {boolean ATTACH_TO_FRAGMENT=false;}
        Viewer storyViewer=new Viewer();Areas storyAreasView=new Areas();
        View shareButton=new View(),likeButtonContainer=new View();
        static class Enter {boolean popup,waiting,seekbar;boolean isPopupShowing(){return popup;}
            boolean isWaitingForKeyboard(){return waiting;}boolean seekbarVisible(){return seekbar;}}
        Enter chatActivityEnterView=new Enter();
        boolean materialActions=true,materialActionsApplied=true,BIG_SCREEN,keyboardVisible,isRecording,stealthModeIsActive;
        float progressToKeyboard;int starsPriceBlocked,enterViewBottomOffset;boolean allowed=true;
        boolean useMaterialStoryReply(){return allowed;}
        int[] measure(int width,int heightWithKeyboard){
            int top=0,viewPagerHeight=0; boolean materialStory=true;LayoutParams layoutParams=new LayoutParams();
    ''' + geometry + '''
            return new int[]{top,viewPagerHeight,layoutParams.leftMargin,layoutParams.rightMargin,
              storyAreasView.lp.width,storyAreasView.lp.height};
        }
    ''' + action_width + reply + '''
        static void check(boolean yes){if(!yes)throw new AssertionError();}
        public static void main(String[] args){
          StoryProbe p=new StoryProbe();
          int[] r=p.measure(390,972);
          check(r[0]==40&&r[1]==840&&r[2]==8&&r[3]==8);
          check(r[4]==473&&r[5]==840);
          check(p.materialActionsWidth()==128);
          check(p.showMaterialCollapsedReply());
          p.keyboardVisible=true;check(!p.showMaterialCollapsedReply());p.keyboardVisible=false;
          p.progressToKeyboard=.4f;check(!p.showMaterialCollapsedReply());p.progressToKeyboard=0;
          p.chatActivityEnterView.popup=true;check(!p.showMaterialCollapsedReply());p.chatActivityEnterView.popup=false;
          p.chatActivityEnterView.waiting=true;check(!p.showMaterialCollapsedReply());p.chatActivityEnterView.waiting=false;
          p.isRecording=true;check(!p.showMaterialCollapsedReply());p.isRecording=false;
          p.starsPriceBlocked=5;check(!p.showMaterialCollapsedReply());p.starsPriceBlocked=0;
          p.stealthModeIsActive=true;check(!p.showMaterialCollapsedReply());p.stealthModeIsActive=false;
          p.shareButton.visibility=View.GONE;check(p.materialActionsWidth()==64);
          p.allowed=false;check(!p.showMaterialCollapsedReply());
        }
    }''')
    subprocess.run([javac,"-d",str(tmp_path),str(f)],check=True,timeout=30)
    subprocess.run([java,"-cp",str(tmp_path),"StoryProbe"],check=True,timeout=30)
