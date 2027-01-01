"""One portrait contour, independently revealed stories in the header."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
STORY = (ROOT / "Stories/ProfileStoriesView.java").read_text()
PROFILE = (ROOT / "ProfileActivity.java").read_text()


def test_material_story_preview_never_interpolates_from_large_portrait():
    draw = java_block(STORY, "protected void dispatchDraw(Canvas canvas)")
    assert "float cy = materialStoryRing ? this.cy" in draw
    assert "float cx = left + (materialStoryRing ? dp(9) : 0) + r + ix" in draw
    assert "rect3.set(rect2);" in draw
    assert "final float shrink = r * .12f * (1f - headerReveal);" in draw
    assert "} else {\n                    lerpCentered(rect1, rect2, expandProgress, rect3);" in draw
    assert "canvas.drawRoundRect(materialStoryPill, dp(23), dp(23), materialStoryPillPaint)" in draw
    assert "ChatHeaderUiHelper.getHeaderButtonFillColor(resourcesProvider)" in draw
    assert "Math.min(rright, textLeft + textWidth + dp(12))" in draw
    assert "canvas.saveLayerAlpha(materialStoryPill, Math.round(255f * headerReveal)" in draw
    assert "float titleAlpha = materialStoryRing ? headerReveal" in draw
    assert "canvas.restore();\n            canvas.save();" in draw
    assert "avatarImage.getStoryImageInset()" in draw
    assert "float inset = getStoryImageInset();" in PROFILE
    assert "ring.update(bounds, shape, ExpressiveProfile.photoFrameProgress(expandProgress))" in STORY
    assert "frameProgress == progress" in STORY
    assert "shape.write(path, bounds.left, bounds.top, bounds.width(), bounds.height(), progress, 0f)" in STORY


def test_visible_story_group_matches_tap_and_route():
    touch = java_block(STORY, "public boolean onTouchEvent(MotionEvent event)")
    assert "if (!hasStory) {" in touch and "hit = false;" in touch
    assert "materialHeaderReveal(expandProgress) >= .5f && !materialStoryPill.isEmpty()" in touch
    assert "hit = materialStoryPill.contains" in touch
    assert "materialFrameAlpha(expandProgress) >= .5f" in touch
    assert "performClick()" in touch and "onLongPressRunnable" in touch
    assert "onTap(provider)" in java_block(STORY, "public boolean performClick()")
    assert "simpleActionBar.setForceSkipTouches(true)" in java_block(PROFILE, "private void createHeaderBar(Context context)")
    header = (ROOT / "ActionBar/SimpleActionBar.java").read_text()
    assert "return !forceSkipTouches;" in java_block(header, "public boolean onTouchEvent(MotionEvent event)")
    assert "ViewConfiguration.getTapTimeout()" not in touch
    provider = java_block(STORY, "public boolean findView(long dialogId")
    assert "materialHeaderReveal(expandProgress) < .5f : expandProgress < .2f" in provider
    assert "holder.avatarImage = avatarImage.getImageReceiver()" in provider
    assert "holder.storyImage = imageReceiver" in provider


def test_production_motion_samples_forward_and_reverse(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    methods = "\n".join(java_block(STORY, sig) for sig in (
        "static float materialFrameAlpha(", "static float materialHeaderReveal(", "private static float smoothWindow("
    ))
    java = """
public class StoryHeaderMorphProbe {
    METHODS
    static void expect(boolean v) { if (!v) throw new AssertionError(); }
    public static void main(String[] args) {
        expect(materialFrameAlpha(0f)==1f && materialHeaderReveal(0f)==0f);
        expect(materialFrameAlpha(1f)==0f && materialHeaderReveal(1f)==1f);
        float[] outline = new float[1001], story = new float[1001];
        for (int i=0;i<=1000;i++) {
            float p=i/1000f;
            outline[i]=materialFrameAlpha(p); story[i]=materialHeaderReveal(p);
            expect(outline[i]>=0f && outline[i]<=1f && story[i]>=0f && story[i]<=1f);
            if(i>0) {
                expect(outline[i]<=outline[i-1] && story[i]>=story[i-1]);
                expect(outline[i-1]-outline[i]<.006f && story[i]-story[i-1]<.006f);
            }
            if (p<=.12f) expect(story[i]==0f);
            if (p>=.46f) expect(outline[i]==0f);
            expect(outline[i]+story[i]>.4f);
        }
        // Reversible and interruption-safe: depends only on current progress.
        for(int i=1000;i>=0;i--) {
            expect(materialFrameAlpha(i/1000f)==outline[i]);
            expect(materialHeaderReveal(i/1000f)==story[i]);
        }
    }
}
""".replace("METHODS",methods)
    (tmp_path / "StoryHeaderMorphProbe.java").write_text(java)
    subprocess.run(["javac", "StoryHeaderMorphProbe.java"], cwd=tmp_path, check=True)
    subprocess.run(["java", "StoryHeaderMorphProbe"], cwd=tmp_path, check=True)


def test_real_story_click_accepts_normal_taps_and_rejects_cancelled_gestures(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    methods = "\n".join(java_block(STORY, sig) for sig in (
        "private boolean hasStoryToOpen()", "private void cancelStoryTouch()",
        "public boolean performClick()", "public boolean onTouchEvent(MotionEvent event)",
        "static float materialFrameAlpha(", "static float materialHeaderReveal(", "private static float smoothWindow("
    ))
    fields = STORY[STORY.index("    private boolean touchTracking, tapCancelled;"):STORY.index("    private boolean hasStoryToOpen()")]
    java = '''class StoryTouchBase {
    public boolean performClick(){return false;}
    public boolean onTouchEvent(StoryClickProbe.MotionEvent event){return false;}
    boolean isShown(){return true;}
}
public class StoryClickProbe extends StoryTouchBase {
    static class MotionEvent {
        static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5;
        int action; float x,y;
        MotionEvent(int a,float x,float y){action=a;this.x=x;this.y=y;}
        int getActionMasked(){return action;}
        float getX(){return x;} float getY(){return y;}
    }
    static class Rect {
        float left=100,right=200,top=30,bottom=80;
        boolean isEmpty(){return false;}
        boolean contains(float x,float y){return x>=left&&x<=right&&y>=top&&y<=bottom;}
    }
    static class MathUtils {static double distance(float a,float b,float c,float d){return Math.hypot(a-c,b-d);}}
    static class AndroidUtilities {
        static Runnable pending;
        static int dp(int d){return d;}
        static void runOnUIThread(Runnable r,int delay){assert delay==500;pending=r;}
        static void cancelRunOnUIThread(Runnable r){if(pending==r)pending=null;}
        static void longPress(){Runnable r=pending;pending=null;if(r!=null)r.run();}
    }
    static class ViewConfiguration {static int getLongPressTimeout(){return 500;}}
    static class Controller {
        boolean failed;
        boolean hasStories(long id){return false;}
        boolean hasUploadingStories(long id){return false;}
        boolean isLastUploadingFailed(long id){return failed;}
    }
    int count=1, taps,longs; long dialogId=1; boolean materialStoryRing=true;
    float expandProgress=1, left=100,right=200,cy=55;
    Rect materialStoryPill=new Rect(),rect1=new Rect(),rect2=new Rect();
    Controller storiesController=new Controller(); Object provider=new Object();
    static int dp(int d){return d;}
    void onTap(Object p){taps++;}
    void onLongPress(){longs++;}
    FIELDS
    METHODS
    boolean send(int action,int x,int y){return onTouchEvent(new MotionEvent(action,x,y));}
    public static void main(String[] args) {
        StoryClickProbe v=new StoryClickProbe();
        assert !v.send(0,20,20);
        assert v.send(0,150,55) && AndroidUtilities.pending!=null;
        assert v.send(1,151,55) && v.taps==1 && AndroidUtilities.pending==null;
        // Tap on the story text, not just its thumbnail.
        assert v.send(0,190,55) && v.send(1,190,55) && v.taps==2;
        // A held gesture fires long press once rather than a click on release.
        assert v.send(0,150,55); AndroidUtilities.longPress();
        assert v.send(1,150,55)&&v.taps==2&&v.longs==1;
        // Drag out and back, second finger, and cancelled sequences cannot open a story.
        v.send(0,150,55);v.send(2,170,75);v.send(2,150,55);v.send(1,150,55);
        v.send(0,150,55);v.send(5,150,55);v.send(1,150,55);
        v.send(0,150,55);v.send(3,150,55);AndroidUtilities.longPress();
        assert v.taps==2&&v.longs==1&&AndroidUtilities.pending==null;
        v.count=0;assert !v.send(0,150,55);
        v.storiesController.failed=true;assert v.send(0,150,55)&&v.send(1,150,55)&&v.taps==3;
        // Collapsed avatar ring remains a story target when stories exist.
        v.count=1;v.expandProgress=0;assert v.send(0,150,55)&&v.send(1,150,55)&&v.taps==4;
    }
}'''.replace("FIELDS", fields).replace("METHODS", methods)
    (tmp_path / "StoryClickProbe.java").write_text(java)
    subprocess.run(["javac", "StoryClickProbe.java"], cwd=tmp_path, check=True)
    subprocess.run(["java", "-ea", "StoryClickProbe"], cwd=tmp_path, check=True)
