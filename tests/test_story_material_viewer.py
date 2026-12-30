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
    assert "layoutParams.leftMargin = layoutParams.rightMargin = materialEdge" in source
    assert "return useMaterialStoryLayout() ? 32 : 10" in source
    assert "final int reserve = dp(materialActions || ownActions ? 92 : 64)" in source
    assert "top + viewPagerHeight + dp(12)" in source
    assert "replyParams.leftMargin = materialEdge" in source
    assert "replyParams.rightMargin = materialEdge + materialActionsWidth()" in source
    assert "share.width = share.height = dp(actions ? 56 : 40)" in source
    assert "share.rightMargin = rtl ? 0 : gap" in source
    assert "materialReplyAttach, LayoutHelper.createFrame(56, 56" in source
    assert "if (showMaterialCollapsedReply()) openAttachMenu()" in source
    assert "chatActivityEnterView.openKeyboard()" in java_block(source, "private void createMaterialReplyView()")
    assert "if (showMaterialCollapsedReply()) return true" in source
    assert "if (showMaterialCollapsedReply()) return false" in source
    assert "view instanceof PeerStoriesView" in lines and "dp(material ? 0 : 5)" in lines and "dpf2(material ? 4 : 2)" in lines
    assert "setMaterialOutlineColor" in like and "sharedResources.likeDrawableFilled" in like
    assert "float fit = storyVideoScale(getMeasuredWidth(), cardHeight, renderer.getWidth(), renderer.getHeight()," in source
    assert "imageReceiver.setAspectFit(material);" in source
    assert "canvas.drawRoundRect(left, top, right, top + optionsIconView.getHeight(), radius, radius, storyHeaderSurface)" in source
    assert "params.rightMargin = edge + (allowShare ? dp(56) + dp(8) : 0)" in source
    assert "share.width = share.height = dp(own ? 56 : 40)" in source
    assert "selfView.setBackground(own ? Theme.createSimpleSelectorRoundRectDrawable(dp(28), storyTones.surface" in source
    assert "areas.width = video ? cardWidth" in source
    assert "int cardWidth = Math.max(1, width - 2 * materialEdge)" in source
    assert "avatarParams.leftMargin = dp(material ? 0 : 12)" in source
    assert "more.rightMargin = dp(material ? 0 : 2)" in source
    assert "mute.rightMargin = dp(material ? 40 : 42)" in source
    assert "privacy.rightMargin = mute.rightMargin" in source
    assert "((LayoutParams) bottomActionsLinearLayout.getLayoutParams()).rightMargin = materialStory ? materialEdge : dp(4)" in source
    assert "params.leftMargin = edge" in source
    assert "share.leftMargin = rtl ? gap : 0" in source
    assert "setStoryCardImageCoords(material, cardTop, cardHeight, getMeasuredWidth())" in source
    assert "clipMaterialStoryMedia(canvas)" in source
    assert "materialMediaClip.addRoundRect(0, getStoryMediaTop()," in source
    assert "canvas.restoreToCount(mediaTransformSave);" in source
    assert "canvas.clipRect(0, storyContainer.getTop() + getStoryMediaBottom() + dp(12), getWidth(), materialReplyBounds.top);" in source
    assert "enterParams.leftMargin = enterParams.rightMargin = margin" in source
    assert "int margin = useMaterialReplyMorph() ? materialEdge : dp(7)" in source
    assert "page.getStoryMediaTop()" in viewer and "page.getStoryMediaBottom()" in viewer
    assert "canvas.restoreToCount(mediaClipSave); // header is outside the media card" in source
    assert "canvas.translate(storyAreasView.getLeft(), storyAreasView.getTop())" in source
    assert "storyAreasView.hasClickableViews(x - child.getX(), y - child.getY())" in source
    assert "ensureStoryVideoRenderer(context)" in viewer
    assert "SharedConfig.useSurfaceInStories && ATTACH_TO_FRAGMENT\n                && !app.exteraless.features.BuiltInFeatures.redesignsEnabled()" in viewer
    assert "SharedConfig.useSurfaceInStories =" not in viewer
    assert "peerStoriesView.getStoryCornerRadius()" in viewer
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    geometry = java_block(source, "if (materialStory) {\n            top = dp(4)")
    edge = next(line for line in source.splitlines() if "final int materialEdge =" in line)
    action_width = java_block(source, "private int materialActionsWidth()")
    reply = java_block(source, "private boolean showMaterialCollapsedReply()")
    top_inset = java_block(viewer, "int getRemainingStoryTopInset()")
    fade = java_block(source, "private static float replyFade(float progress, float start, float end)")
    card_height = java_block(source, "private static int materialStoryHeightForReply")
    card_top = java_block(source, "private static int materialCardTop")
    video_geometry = java_block(source, "private static int storyVideoHeight") + java_block(source, "private static float storyVideoScale")
    assert "reactionsContainerLayout.setHint(useMaterialReplyMorph() ? null" in source
    assert "reactionsBottom - reactionsContainerLayout.getMeasuredHeight()" in source
    assert "AndroidUtilities.lerp(materialReplyClosedBounds, materialReplyOpenBounds, progress, materialReplyBounds)" in source
    assert "materialReplyView.setTranslationY(offsetY)" in source
    assert "final float collapsedAlpha = morph ? 1f - editorAlpha : 0f;" in source
    assert "reactionsBottom = materialReplyBounds.top - dp(12)" in source
    assert "if (cancelled && materialStory) return" in source
    assert "heightWithKeyboard = materialViewportHeight" in source
    f = tmp_path / "StoryProbe.java"
    f.write_text('''public class StoryProbe {
        static int dp(int d){return d;}
        static class AndroidUtilities {static int statusBarHeight=32;}
        static class View {static int VISIBLE=0,GONE=8;int visibility=0;int getVisibility(){return visibility;}}
        static class Gravity {static int CENTER=17, TOP=48, CENTER_HORIZONTAL=1;}
        static class LayoutParams {int leftMargin,rightMargin,height,width,topMargin,gravity;}
        static class Areas {LayoutParams lp=new LayoutParams();LayoutParams getLayoutParams(){return lp;}}
        static class ViewGroup {
            static class MarginLayoutParams {int topMargin;}
        }
        static class MathUtils {static float clamp(float x,float min,float max){return Math.max(min,Math.min(x,max));}}
        static class Container {
            ViewGroup.MarginLayoutParams lp=new ViewGroup.MarginLayoutParams();
            Object getLayoutParams(){return lp;}
        }
        static class Viewer {
            Container containerView=new Container();
    ''' + top_inset + '''
        }
        Viewer storyViewer=new Viewer();Areas storyAreasView=new Areas();
        View shareButton=new View(),likeButtonContainer=new View();
        static class Story {boolean video=true; boolean isVideo(){return video;}}
        Story currentStory=new Story();
        float aspect=9f/16f;
        float getStoryMediaAspect(){return aspect;}
        boolean ownActions=false;
        static class Enter {boolean popup,waiting,seekbar;boolean isPopupShowing(){return popup;}
            boolean isWaitingForKeyboard(){return waiting;}boolean seekbarVisible(){return seekbar;}}
        Enter chatActivityEnterView=new Enter();
        boolean materialActions=true,materialActionsApplied=true,BIG_SCREEN,keyboardVisible,isRecording,stealthModeIsActive;
        float progressToKeyboard;int starsPriceBlocked,enterViewBottomOffset;boolean allowed=true;
        boolean useMaterialStoryReply(){return allowed;}
        int[] measure(int width,int heightWithKeyboard){
            int top=0,viewPagerHeight=0; boolean materialStory=true;LayoutParams layoutParams=new LayoutParams();
    ''' + edge + geometry + '''
            return new int[]{top,viewPagerHeight,layoutParams.leftMargin,layoutParams.rightMargin,
              storyAreasView.lp.width,storyAreasView.lp.height};
        }
    ''' + action_width + reply + fade + card_height + card_top + video_geometry + '''
        static void check(boolean yes){if(!yes)throw new AssertionError();}
        public static void main(String[] args){
          StoryProbe p=new StoryProbe();
          int[] r=p.measure(390,972);
          check(r[0]==36&&r[1]==844&&r[2]==8&&r[3]==8);
          check(r[4]==374&&r[5]==665);
          for (int width=1;width<600;width++) {
            int[] n=p.measure(width,972);
            check(n[2]==n[3] && n[4]==width-n[2]-n[3] && n[4]>=1);
          }
          p.aspect=9f/16f;
          for(int width: new int[]{280,320,344,374,480,600}) {
            for(int height: new int[]{320,560,640,760,980}) {
              float fit=storyVideoScale(width,height,1080,1920,true);
              check(Math.abs(1080*fit-width)<.01f);
              check(Math.abs(1920*fit-storyVideoHeight(width,9f/16f))<=.51f);
              float preview=storyVideoScale(width,height,1080,1920,false);
              check(1080*preview<=width+.01f&&1920*preview<=height+.01f);
            }
          }
          p.currentStory.video=false;
          check(p.measure(390,972)[4]==374);
          p.currentStory.video=true;
          p.materialActions=false;p.ownActions=true;
          check(p.measure(390,972)[1]==844);
          p.materialActions=false;p.ownActions=false;
          check(p.measure(390,972)[1]==872);
          p.materialActions=true;
          check(materialCardTop(844)==72&&materialCardTop(1)==0);
          for(int height=1;height<1400;height++){
            int header=materialCardTop(height);
            check(header>=0&&header<height&&header<=72);
            int bottom=Math.max(header+1,materialStoryHeightForReply(400,64,4,height));
            check(bottom>header&&bottom<=height);
          }
          p.storyViewer.containerView.lp.topMargin=32;
          r=p.measure(390,972);
          check(r[0]==4&&r[1]==876);
          p.storyViewer.containerView.lp.topMargin=50; // cutout already reserved
          check(p.measure(390,972)[0]==4);
          p.storyViewer.containerView.lp.topMargin=18; // reserve only the difference
          check(p.measure(390,972)[0]==18);
          int[] replyTop={884,808,712,623,551};
          int lastHeight=876;
          for(int i=0;i<replyTop.length;i++){
            float progress=i/(float)(replyTop.length-1);
            float strip=64f*replyFade(progress,.15f,.75f);
            int h=materialStoryHeightForReply(replyTop[i],strip,4,876);
            check(h <= lastHeight);
            check(h+4+strip+12 <= replyTop[i]+.5f);
            if (progress>=.75f) check(strip==64f);
            float editor=replyFade(progress,.15f,.65f);
            check(Math.abs(editor+(1f-editor)-1f)<.001f);
            lastHeight=h;
          }
          check(materialStoryHeightForReply(10,52,4,876)==1);
          check(replyFade(0,.18f,.52f)==0f && replyFade(1,.36f,.84f)==1f);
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
