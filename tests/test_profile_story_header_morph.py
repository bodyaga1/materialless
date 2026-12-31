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
    assert "onTap(provider)" in touch and "onLongPressRunnable" in touch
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
