"""One continuous profile photo header; status and cover pattern fade with the morph."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
UI = ROOT / "org/telegram/ui"

def test_real_gallery_route_draws_one_chrome_layer():
    profile = (UI / "ProfileActivity.java").read_text()
    viewer = (UI / "PhotoViewer.java").read_text()
    source = java_block(profile, "public View[] getPhotoViewerSharedHeaderViews()")
    assert "!isPulledDown" in source and "hasMainTabs" in source
    assert "simpleActionBar.getBackButton(), otherItem" in source
    opening = java_block(viewer, 'public boolean openPhoto(final MessageObject messageObject, final TLRPC.FileLocation fileLocation,')
    assert "beginSharedProfileHeader(true)" in opening
    assert "setSharedProfileHeaderProgress(1f - clippingImageProgress)" in opening
    assert "finishSharedProfileHeader(false)" in opening
    closing = java_block(viewer, "public void closePhoto(boolean animated, boolean fromEditMode)")
    assert "beginSharedProfileHeader(false)" in closing
    assert closing.count("setSharedProfileHeaderProgress(1f - clippingImageProgress)") == 2
    begin = java_block(viewer, "private boolean beginSharedProfileHeader(")
    assert "getLocationOnScreen" in java_block(viewer, "private boolean getSharedHeaderBounds(")
    assert "profile.setPhotoViewerHeaderBorrowed(source[0], true)" in begin
    assert "if (sharedHeaderMoving && child == actionBar) return false;" in viewer
    assert "if (borrowedPhotoViewerHeader != this) super.dispatchDraw(canvas);" in profile
    draw = java_block(viewer, "private void drawSharedProfileHeader(Canvas canvas)")
    assert draw.count("drawSharedProfileHeaderButton(") == 2
    assert "actionBarContainer.container.draw(canvas)" in draw
    assert "t * t * (3f - 2f * t)" in draw
    assert "drawSharedProfileHeader(canvas);" in java_block(viewer, "private class PhotoViewerWindowView")
    end = java_block(viewer, "private void finishSharedProfileHeader(")
    assert "sharedHeaderProfile.setPhotoViewerHeaderBorrowed(sharedProfileHeader[0], false)" in end
    for route in ("private void onHideView()", "private void onPhotoClosed(", "public void destroyPhotoViewer()"):
        assert "finishSharedProfileHeader(true)" in java_block(viewer, route)

def test_profile_emoji_reveal_uses_animation_not_boolean():
    profile = (UI / "ProfileActivity.java").read_text()
    title = java_block(profile, "private void positionPhotoTitles(")
    assert "photoNameEmojiAlpha(value)" in title and "nameTextView.invalidate()" in title
    assert "nameTextView.getRightDrawable() == emojiStatusDrawable" in title
    top = java_block(profile, "private class TopView")
    assert "photoPatternAlpha(currentExpandAnimatorValue)" in top
    assert "patternAlpha * loadedScale" in top

@pytest.mark.skipif(not shutil.which("java"), reason="requires JDK")
def test_production_fade_and_header_geometry(tmp_path):
    expressive = (ROOT / "app/exteraless/settingslist/ExpressiveProfile.java").read_text()
    viewer = (UI / "PhotoViewer.java").read_text()
    methods = "\n".join(java_block(expressive, x) for x in
        ("public static float photoTitleProgress(", "public static float photoPatternAlpha(", "public static float photoNameEmojiAlpha("))
    draw = java_block(viewer, "private void drawSharedProfileHeaderButton(")
    path = tmp_path / "PhotoChromeTest.java"
    path.write_text('''
    class PhotoChromeTest {
       static class AndroidUtilities { static float lerp(float a,float b,float t){return a+(b-a)*t;} }
       static class RectF {
          float x,y;
          RectF(float x,float y){this.x=x;this.y=y;}
          float centerX(){return x;} float centerY(){return y;}
       }
       static class View {
          int draws;
          int getWidth(){return 54;} int getHeight(){return 56;}
          void draw(Canvas c){draws++; equal(c.x,getWidth()/-2f);equal(c.y,getHeight()/-2f);}
       }
       static class Canvas {
          int saves,translations; float x,y,cx,cy,scale;
          void save(){saves++;}
          void restore(){saves--;}
          void translate(float x,float y){this.x=x;this.y=y;if(translations++==0){cx=x;cy=y;}}
          void scale(float x,float y){equal(x,y);scale=x;}
       }
       static void equal(float a,float b){if(Math.abs(a-b)>.001f)throw new AssertionError(a+" != "+b);}
       float sharedHeaderProgress;
    '''+methods+draw+'''
       public static void main(String[] args) {
          PhotoChromeTest p=new PhotoChromeTest();
          equal(photoPatternAlpha(0),1);equal(photoPatternAlpha(1),0);
          equal(photoNameEmojiAlpha(0),1);equal(photoNameEmojiAlpha(1),1);
          float prior=1;
          for(int i=0;i<=1000;i++){
              float t=i/1000f;
              float a=photoPatternAlpha(t), n=photoNameEmojiAlpha(t);
              if(a>prior+.0001f || n<.279f || n>1.001f) throw new AssertionError();
              prior=a;
              for(int density=1;density<=4;density++){
                 p.sharedHeaderProgress=t;
                 RectF from=new RectF(33*density,60*density),to=new RectF(29*density,56*density);
                 Canvas c=new Canvas();View v=new View();
                 p.drawSharedProfileHeaderButton(c,v,from,to);
                 equal(c.cx,(33-4*t)*density);equal(c.cy,(60-4*t)*density);
                 equal(c.scale,46f/48f+(1-46f/48f)*t);
                 if(c.saves!=0||v.draws!=1)throw new AssertionError();
              }
          }
       }
    }
    ''')
    subprocess.run(["java", str(path)], check=True)
