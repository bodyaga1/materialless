"""Protect scroll/model/button gestures in the detail sheet, while blank swipes close it."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SHEET = (ROOT / "TMessagesProj/src/main/java/app/exteraless/badges/SupporterSheet.java").read_text()


def test_only_empty_root_owns_dismiss_gesture():
    detail = java_block(SHEET, "private SupporterSheet(")
    assert "setCanDismissWithSwipe(false)" in detail
    assert "setAllowNestedScroll(false)" in detail
    assert "root.setOnTouchListener((v, event) -> handleBlankSwipe(event, scroll, action))" in detail
    assert "root.addView(gripArea, LayoutHelper.createLinear(-1, 24))" in detail
    assert "SupporterSealView(context, badge, kind" in detail


@pytest.mark.skipif(not shutil.which("javac"), reason="host JDK required")
def test_real_blank_swipe_touch_streams(tmp_path):
    methods = "\n".join(java_block(SHEET, signature) for signature in (
        "private static boolean containsTouch(", "private boolean handleBlankSwipe(",
        "private void finishBlankSwipe("))
    src = tmp_path / "SealGestureProbe.java"
    src.write_text("""
import java.util.function.Consumer;
class MotionEvent {
    static final int ACTION_DOWN=0, ACTION_UP=1, ACTION_MOVE=2, ACTION_CANCEL=3, ACTION_POINTER_DOWN=5;
    final int type, count, id; final float x,y;
    MotionEvent(int type,float x,float y,int count,int id){this.type=type;this.x=x;this.y=y;this.count=count;this.id=id;}
    int getActionMasked(){return type;} int getPointerCount(){return count;} int getPointerId(int n){return id;}
    float getX(){return x;} float getY(){return y;} float getRawX(){return x;} float getRawY(){return y;}
}
class ViewConfiguration {
    static ViewConfiguration get(Object c){return new ViewConfiguration();}
    int getScaledTouchSlop(){return 8;}
}
class CubicBezierInterpolator {static final Object EASE_OUT_QUINT=new Object();}
class View {
    final int l,t,r,b; float translation;
    View(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}
    int getLeft(){return l;} int getTop(){return t;} int getRight(){return r;} int getBottom(){return b;}
    int getHeight(){return b-t;} float getTranslationY(){return translation;} void setTranslationY(float y){translation=y;}
    void invalidate(){} Animator animate(){return new Animator(this);}
}
class Animator {
    final View v; float target; Animator(View v){this.v=v;}
    void cancel(){} Animator translationY(float x){target=x;return this;}
    Animator setDuration(int d){return this;} Animator setInterpolator(Object i){return this;}
    Animator setUpdateListener(Consumer<Object> c){return this;} void start(){v.translation=target;}
}
public class SealGestureProbe {
    int blankSwipePointer=-1; float blankDownX,blankDownY; boolean blankDragging,blankSwipeOwned,closed;
    final View containerView=new View(0,0,400,700), scroll=new View(16,36,384,600), action=new View(16,612,384,680);
    boolean isDismissed(){return closed;} void dismiss(){closed=true;}
    void onContainerViewTranslation(){} View getContainer(){return containerView;} Object getContext(){return this;}
    static int dp(int d){return d;}
    // METHODS
    static void expect(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    boolean event(int t,float x,float y){return handleBlankSwipe(new MotionEvent(t,x,y,1,7),scroll,action);}
    public static void main(String[] args) {
        SealGestureProbe s=new SealGestureProbe();
        // Full scrolling rectangle includes the 3D model and any empty space inside the scrolling content.
        for(int y:new int[]{36,90,280,599,620,679}) {
            expect(!s.event(0,200,y),"content/footer must not be captured");
            expect(!s.event(2,200,y+150),"crossing into a blank area cannot steal stream");
            expect(!s.event(1,200,y+150)&&!s.closed,"not dismissed");
        }
        expect(s.event(0,200,10),"grip receives down");
        expect(s.event(2,201,60)&&s.containerView.translation>0,"sheet follows downward drag");
        expect(s.event(1,201,60)&&!s.closed&&s.containerView.translation==0,"short drag snaps back");
        s.event(0,200,10);s.event(2,260,20);expect(s.event(2,260,190)&&s.event(1,260,190),"rejected stream is never handed off");
        expect(!s.closed&&s.containerView.translation==0,"horizontal stream cannot become dismiss");
        s.event(0,200,20);s.event(2,200,0);s.event(1,200,0);
        expect(!s.closed,"upwards movement cannot close");
        s.event(0,5,220);s.event(2,6,320);s.event(3,6,320);
        expect(!s.closed&&s.containerView.translation==0,"cancel restores");
        s.event(0,5,220);s.event(2,5,310);
        s.handleBlankSwipe(new MotionEvent(5,5,310,2,7),s.scroll,s.action);
        expect(!s.closed&&s.containerView.translation==0,"multi-touch cancels");
        s.event(0,5,220);s.handleBlankSwipe(new MotionEvent(2,5,320,1,8),s.scroll,s.action);
        expect(!s.closed,"pointer replacement cancels");
        s.event(0,4,220); s.event(2,6,320); s.event(1,6,320);
        expect(s.closed,"downward swipe on side gutter closes");
        s=new SealGestureProbe(); s.event(0,200,10); s.event(2,200,100); s.event(1,200,110);
        expect(s.closed,"downward grip swipe closes");
    }
}
""".replace("// METHODS", methods))
    subprocess.run(["javac", str(src)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "SealGestureProbe"], check=True)
