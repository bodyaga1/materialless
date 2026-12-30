"""Profile avatar edge taps must use native paging, without changing swipes."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui/Components/ProfileGalleryView.java"


def test_profile_avatar_tap_animates_after_native_touch_up(tmp_path):
    java = shutil.which("java")
    if not java:
        pytest.skip("JDK required")
    source = SOURCE.read_text()
    tap = java_block(source, "private void animateEdgeTap(int step)")
    touch = java_block(source, "public boolean onTouchEvent(MotionEvent ev)").replace(
        "app.exteraless.appearance.MaterialMotion.enabled()", "MaterialMotion.enabled()"
    )
    probe = tmp_path / "GalleryTap.java"
    harness = """
class GalleryTapBase {
    static class MotionEvent {
        static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3;
        int action;
        float x, y;
        MotionEvent(int action, float x, float y) { this.action = action; this.x = x; this.y = y; }
        static MotionEvent obtain(MotionEvent e) { return new MotionEvent(e.action,e.x,e.y); }
        static MotionEvent obtain(int a,int b,int action,int x,int y,int c) { return new MotionEvent(action,x,y); }
        void setAction(int action) { this.action = action; }
        int getAction() { return action; }
        float getX() { return x; }
        float getY() { return y; }
        void recycle() {}
    }
    int current = 2, customPages, swipeMoves;
    boolean nativeUp, smooth;
    int getCurrentItem() { return current; }
    int getWidth() { return 300; }
    void setCurrentItem(int position,boolean animated) {
        if (animated && !nativeUp) throw new AssertionError("Native UP could interrupt the smooth scroll");
        current = position;
        smooth = animated;
        customPages++;
    }
    public boolean onTouchEvent(MotionEvent e) {
        if (e.action == MotionEvent.ACTION_DOWN) nativeUp = false;
        if (e.action == MotionEvent.ACTION_UP) nativeUp = true;
        if (e.action == MotionEvent.ACTION_MOVE) swipeMoves++;
        return true;
    }
}
public class GalleryTap extends GalleryTapBase {
    static class RecyclerView {
        static final int SCROLL_STATE_IDLE = 0;
        int getScrollState() {return SCROLL_STATE_IDLE;}
        boolean onTouchEvent(MotionEvent e) { return true; }
    }
    static class FakeAdapter {
        int count = 5, extra = 2;
        int getCount() {return count + extra * 2;}
        int getExtraCount() {return extra;}
        int getRealPosition(int i) {return Math.floorMod(i - extra, count);}
    }
    static class PointF {
        float x,y;
        void set(float x,float y) {this.x=x;this.y=y;}
    }
    static class SharedConfig { static boolean nextMediaTap = true; }
    static class MaterialMotion {
        static boolean on = true;
        static boolean enabled() { return on; }
    }
    static class Callback {
        int releases;
        void onDown(boolean left) {}
        void onRelease() {releases++;}
    }
    static class Zoom {
        boolean isInOverlayMode() {return false;}
        boolean checkPinchToZoom(MotionEvent ev,Object owner,Object a,Object b,Object c,Object d) {return false;}
    }
    static class Image {
        Object getImageReceiver() {return null;}
    }
    static class FileLog {static void e(Exception e){throw new RuntimeException(e);}}
    FakeAdapter adapter = new FakeAdapter();
    RecyclerView parentListView = new RecyclerView();
    PointF downPoint = new PointF();
    Callback callback = new Callback();
    Zoom pinchToZoomHelper;
    Image getCurrentItemView() {return null;}
    boolean isDownReleased, isScrollingListView, isSwipingViewPager, scrolledByUser;
    boolean isProfileFragment = true;
    int touchSlop = 10, photos = 5;
    int getRealCount() {return photos;}
    boolean canScrollHorizontally(int dir) {return true;}

    // METHODS

    void tap(float x) {
        onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,x,50));
        onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP,x,50));
    }
    void expect(int position, int calls, boolean smoothExpected) {
        if (current != position || customPages != calls || smooth != smoothExpected)
            throw new AssertionError("wrong target/animation: "+current+"/"+customPages+"/"+smooth);
    }
    public static void main(String[] args) {
        GalleryTap gallery = new GalleryTap();
        gallery.tap(270);
        gallery.expect(3,1,true);
        gallery.tap(20);
        gallery.expect(2,2,true);
        gallery.tap(20); // first -> last via adjacent circular copy
        gallery.expect(1,3,true);
        gallery.current = 6; // canonical last after CircularViewPager normalizes
        gallery.tap(270);
        gallery.expect(7,4,true);
        gallery.tap(270); // rapid taps on the duplicate page still advance once
        gallery.expect(8,5,true);

        // Only a not-yet-loaded wrap with no matching adjacent copy snaps.
        gallery.adapter.count = 8;
        gallery.photos = 5;
        gallery.current = 6;
        gallery.tap(270);
        gallery.expect(2,6,false);

        MaterialMotion.on = false;
        gallery.tap(20); // reduced motion: preserve the old immediate jump
        gallery.expect(6,7,false);
        MaterialMotion.on = true;
        gallery.isProfileFragment = false;
        gallery.tap(270); // non-profile gallery: no change
        gallery.expect(2,8,false);
        gallery.isProfileFragment = true;
        SharedConfig.nextMediaTap = false;
        gallery.tap(270);
        gallery.expect(2,8,false);
        SharedConfig.nextMediaTap = true;

        // A genuine swipe remains entirely in the existing native pager.
        gallery.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,270,50));
        gallery.onTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE,130,50));
        gallery.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP,30,50));
        gallery.expect(2,8,false);
        if (gallery.swipeMoves != 1) throw new AssertionError("Swipe intercepted");
        gallery.photos = 1;
        gallery.tap(270);
        gallery.expect(2,8,false);
    }
}
"""
    probe.write_text(harness.replace("// METHODS", tap + "\n" + touch))
    subprocess.run([str(Path(java).with_name("javac")), str(probe)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "GalleryTap"], check=True, timeout=30)


def test_fullscreen_avatar_edge_taps_use_swipe_settle(tmp_path):
    java = shutil.which("java")
    if not java:
        pytest.skip("JDK required")
    source = (SOURCE.parents[1] / "PhotoViewer.java").read_text()
    helper = java_block(source, "private void switchByEdgeTap(int add)").replace(
        "app.exteraless.appearance.MaterialMotion.enabled()", "MaterialMotion.enabled()"
    )
    # Extract the actual edge routing from the touch entry point; later
    # sponsored/video/player taps are unrelated to the avatar transition.
    tap = java_block(source, "public boolean onSingleTapConfirmed(MotionEvent e)")
    tap = tap[:tap.index("        if (currentMessageObject != null && currentMessageObject.isSponsored())")] + "return false;\n}"
    probe = tmp_path / "FullscreenAvatarTap.java"
    harness = """
public class FullscreenAvatarTap {
    static class MotionEvent {
        float x,y;
        MotionEvent(float x,float y) {this.x=x;this.y=y;}
        float getX(){return x;}
        float getY(){return y;}
    }
    static class View {static final int VISIBLE=0,GONE=8;}
    static class CheckView {int visibility=View.GONE;int getVisibility(){return visibility;}}
    static class ContainerView {int getMeasuredWidth(){return 400;}}
    static class SharedConfig {static boolean nextMediaTap=true;}
    static class MaterialMotion {static boolean on=true;static boolean enabled(){return on;}}
    static class ActionBar {static int getCurrentActionBarHeight(){return 56;}}
    static class AndroidUtilities {static int statusBarHeight=24;}
    static class Image {boolean ready=true;boolean hasImageSet(){return ready;}}
    CheckView checkImageView=new CheckView();
    ContainerView containerView=new ContainerView();
    Image leftImage=new Image(),rightImage=new Image();
    static final int EDIT_MODE_NONE=0, SELECT_TYPE_AVATAR=1, SELECT_TYPE_STICKER=2;
    int dp(int value){return value;}
    long avatarsDialogId=17, animationStartTime=0;
    int currentEditMode=EDIT_MODE_NONE, sendPhotoType=0, animationInProgress=0,switchImageAfterAnimation=0;
    boolean discardTap=false, editing=false, visible=true;
    Object imageMoveAnimation;
    float scale=1;
    boolean isVisible(){return visible;}
    int swipeDirection,snapDirection,swipes,snaps,updates;
    void updateMinMax(float s){updates++;}
    void goToPrev(){swipeDirection=-1;swipes++;}
    void goToNext(){swipeDirection=1;swipes++;}
    void switchToNextIndex(int add,boolean init){snapDirection=add;snaps++;}
    // METHODS
    public static void main(String[] args) {
        FullscreenAvatarTap viewer=new FullscreenAvatarTap();
        var left=new MotionEvent(10,300);var right=new MotionEvent(390,300);
        if (!viewer.onSingleTapConfirmed(left)||viewer.swipes!=1||viewer.swipeDirection!=-1||viewer.updates!=1) throw new AssertionError("left profile tap did not swipe");
        if (!viewer.onSingleTapConfirmed(right)||viewer.swipes!=2||viewer.swipeDirection!=1||viewer.updates!=2) throw new AssertionError("right profile tap did not swipe");
        viewer.leftImage.ready=false;
        if (viewer.onSingleTapConfirmed(left)||viewer.swipes!=2) throw new AssertionError("passed first avatar boundary");
        viewer.rightImage.ready=false;
        if (viewer.onSingleTapConfirmed(right)||viewer.swipes!=2) throw new AssertionError("passed last avatar boundary");
        viewer.leftImage.ready=viewer.rightImage.ready=true;
        if (viewer.onSingleTapConfirmed(new MotionEvent(200,300))||viewer.onSingleTapConfirmed(new MotionEvent(390,30))) throw new AssertionError("center/header tap misrouted");
        viewer.animationStartTime=1;
        viewer.onSingleTapConfirmed(right);
        viewer.animationStartTime=0;viewer.switchImageAfterAnimation=1;
        viewer.onSingleTapConfirmed(right);
        viewer.switchImageAfterAnimation=0;viewer.visible=false;
        viewer.onSingleTapConfirmed(right);
        viewer.visible=true;
        if (viewer.swipes!=2||viewer.snaps!=0) throw new AssertionError("overlapping or hidden animation");
        MaterialMotion.on=false;
        viewer.onSingleTapConfirmed(left);
        if (viewer.snaps!=1||viewer.snapDirection!=-1) throw new AssertionError("reduced motion ignored");
        MaterialMotion.on=true;
        viewer.avatarsDialogId=0;
        viewer.onSingleTapConfirmed(right);
        if (viewer.snaps!=2||viewer.snapDirection!=1) throw new AssertionError("ordinary media changed");
        viewer.avatarsDialogId=17;viewer.editing=true;
        viewer.onSingleTapConfirmed(left);
        viewer.editing=false;viewer.currentEditMode=1;
        viewer.onSingleTapConfirmed(right);
        viewer.currentEditMode=0;viewer.sendPhotoType=SELECT_TYPE_AVATAR;
        viewer.onSingleTapConfirmed(left);
        if (viewer.snaps!=5||viewer.swipes!=2) throw new AssertionError("editor/picker path changed");
        viewer.sendPhotoType=0;SharedConfig.nextMediaTap=false;
        if (viewer.onSingleTapConfirmed(right)||viewer.snaps!=5||viewer.swipes!=2) throw new AssertionError("tap preference ignored");
    }
}
"""
    probe.write_text(harness.replace("// METHODS", helper + "\n" + tap))
    subprocess.run([java, str(probe)], check=True, timeout=30)
