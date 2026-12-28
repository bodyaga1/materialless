"""The interactive chat-to-dialogs route must keep its transformed card and system insets coherent."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
UI = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"
ROUTE = (UI / "ActionBar/ActionBarLayout.java").read_text()


def test_interactive_route_and_release_keep_same_clip():
    touch = java_block(ROUTE, "public boolean onTouchEvent(MotionEvent ev)")
    prepare = java_block(ROUTE, "private void prepareForMoving(boolean horizontalGesture)")
    predictive = java_block(ROUTE, "public boolean onBackStarted(float touchX, float touchY)")
    settle = java_block(ROUTE, "private void animateBackEndAnimation(")
    draw = java_block(ROUTE, "protected boolean drawChild(Canvas canvas, View child, long drawingTime)", after="private final AnimatedFloat hasSheetsAnimator")

    assert touch.count("prepareForMoving(true)") == 2  # drag and velocity fallback
    assert "prepareForMoving(false)" in predictive
    assert "!predictiveBackInProgress" in touch
    assert "horizontalGesture && profileBackMotion == null && !isSheet && !isLayersLayout" in prepare
    assert "springRouteBackgroundDrawable = " in prepare and ".getTransitionBackground(" in prepare
    assert "setScaleX(m3s)" in touch and "setScaleX(m3s)" in settle
    assert "setTranslationY(" in touch and "setTranslationY(" in settle
    assert draw.index("if (horizontalBackGesture") < draw.index("if (springRouteBackgroundDrawable != null")
    # The new branch does not depend on animationInProgress, so lifting the finger
    # cannot switch the scaled card to the old untransformed clipping geometry.
    assert "animationInProgress" not in java_block(ROUTE, "private boolean drawHorizontalBackChild(")
    assert "clearHorizontalBackGesture();" in java_block(ROUTE, "private void onSlideAnimationEnd(")
    assert "clearHorizontalBackGesture();" in java_block(ROUTE, "private void onAnimationEndCheck(")
    assert "animateBackEndAnimation(true, 0f)" in touch and "|| horizontalBackGesture" in touch
    assert "onSlideAnimationEnd(backAnimation || canceled && horizontalBackGesture)" in settle
    clear = java_block(ROUTE, "private void clearHorizontalBackGesture()")
    assert "horizontalBackGesture = false" in clear and "springRouteBackgroundDrawable = null" in clear


def test_owner_and_mask_are_local_not_persistent():
    draw = java_block(ROUTE, "private boolean drawHorizontalBackChild(")
    assert "getSwipeBackBounds(child, horizontalBackBounds)" in draw
    assert "getSwipeBackBounds(containerView, horizontalBackFrontBounds)" in draw
    assert "canvas.clipRect(bounds)" in draw and "clipPath.addRoundRect(bounds, radii" in draw
    assert "if (!front && !useSpringAnimation)" in draw
    assert "if (front && useSpringAnimation)" in draw
    # Dim the backing route before drawing the closing card, never over it.
    assert draw.index("canvas.drawRect(0, 0, getWidth(), getHeight(), scrimPaint)") < draw.index("super.drawChild")
    assert "getDrawingFragment(child)" in draw
    owner = java_block(ROUTE, "private BaseFragment getDrawingFragment(")
    assert "container == containerViewBack" in owner and "return getBackgroundFragment()" in owner
    assert "getLastFragment()" in owner
    visible = java_block(ROUTE, "private static BaseFragment getSwipeBackColorOwner(")
    assert "getCurrentVisibleFragment()" in visible
    dispatch = java_block(ROUTE, "protected void dispatchDraw(@NonNull Canvas canvas)", after="public boolean dispatchKeyEventPreIme")
    assert dispatch.index("super.dispatchDraw(canvas)") < dispatch.index("drawSwipeBackSystemBars(canvas)")
    assert "if (horizontalBackGesture)" in dispatch
    protect = java_block(ROUTE, "private boolean swipeBackProtectBottom()")
    assert "systemAndDisplayAndImeInsets.bottom <= systemAndDisplayInsets.bottom" in protect
    assert "getBottomTabsHeight(false) == 0" in protect
    masks = java_block(ROUTE, "private void drawSwipeBackLayerEdges(")
    assert "systemAndDisplayInsets.top * child.getScaleY()" in masks
    assert "systemAndDisplayInsets.bottom * child.getScaleY()" in masks
    assert "topSwipeFade.draw" in masks and "bottomSwipeFade.draw" in masks
    assert "getSwipeBackStatusBarColor()" in masks and "getSwipeBackNavigationBarColor()" in masks
    dialogs = (UI / "DialogsActivity.java").read_text()
    chat = (UI / "ChatActivity.java").read_text()
    assert "getChatBackdropColor()" in java_block(dialogs, "public int getSwipeBackStatusBarColor()")
    assert "getChatBackdropColor()" in java_block(dialogs, "public int getSwipeBackNavigationBarColor()")
    assert "Theme.key_windowBackgroundGray" in java_block(chat, "public int getSwipeBackStatusBarColor()")
    assert "swipeBackWallpaperBottomColor" in java_block(chat, "public int getSwipeBackNavigationBarColor()")
    # Normal glass/edge-to-edge header policy remains intact.
    assert "chatActivityFadeView.setFadeTopAlpha(0)" in java_block(chat, "private void checkUi_headerPlate()")


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK required")
def test_transform_and_fade_progress_insertion(tmp_path):
    methods = "\n".join(java_block(ROUTE, method) for method in (
        "private static void getSwipeBackBounds(", "static float swipeBackEdgeOpacity(",
    ))
    java = tmp_path / "HorizontalSwipeBack.java"
    java.write_text("""
class HorizontalSwipeBack {
    static class RectF {
        float left, top, right, bottom;
        void set(float l,float t,float r,float b) {left=l;top=t;right=r;bottom=b;}
        void offset(float x,float y) {left+=x;right+=x;top+=y;bottom+=y;}
    }
    static class Matrix {
        final View v;
        Matrix(View v) {this.v=v;}
        void mapRect(RectF r) {
            float x=v.tx+v.px*(1-v.sx), y=v.ty+v.py*(1-v.sy);
            r.set(x+r.left*v.sx,y+r.top*v.sy,x+r.right*v.sx,y+r.bottom*v.sy);
        }
    }
    static class View {
        int left,top,w,h;
        float px,py,tx,ty,sx=1f,sy=1f;
        int getLeft(){return left;} int getTop(){return top;}
        int getWidth(){return w;} int getHeight(){return h;}
        Matrix getMatrix(){return new Matrix(this);}
    }
    static void near(float v,float expected) {
        if(Math.abs(v-expected)>.01f) throw new AssertionError(v+" != "+expected);
    }
""" + methods + """
    public static void main(String[] args) {
        View card=new View(); card.left=23;card.top=17;card.w=1000;card.h=2200;
        card.px=500;card.py=1100;
        RectF bounds=new RectF();
        for(float p:new float[]{0,.03f,.12f,.4f,.7f,.95f,1,.95f,.7f,.4f,.12f,.03f,0}) {
            for(float ratio:new float[]{-1f,0f,1f}) {
                card.tx=1000*p;
                card.sx=card.sy=1-.15f*p;
                card.ty=ratio*Math.max(0,1100*(1-card.sy)-8);
                getSwipeBackBounds(card,bounds);
                near(bounds.left,23+card.tx+500*(1-card.sx));
                near(bounds.top,17+card.ty+1100*(1-card.sy));
                near(bounds.right-bounds.left,1000*card.sx);
                near(bounds.bottom-bounds.top,2200*card.sy);
                // The old innerTranslationX+padding seam was too far left.
                if (p>0 && bounds.left<=card.tx+card.left) throw new AssertionError("unscaled seam");
                float a=swipeBackEdgeOpacity(p);
                near(a,swipeBackEdgeOpacity(1f-p));
                if(p==0||p==1) near(a,0);
                if(p>=.12f&&p<=.88f) near(a,1);
            }
        }
        // Unscaled classic slide, but with asymmetric display insets.
        card.tx=270;card.ty=0;card.sx=card.sy=1;
        getSwipeBackBounds(card,bounds);
        near(bounds.left,293);near(bounds.top,17);near(bounds.right,1293);near(bounds.bottom,2217);
        near(swipeBackEdgeOpacity(-.1f),0);near(swipeBackEdgeOpacity(1.1f),0);
        near(swipeBackEdgeOpacity(.03f),.25f);near(swipeBackEdgeOpacity(.97f),.25f);
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "HorizontalSwipeBack"], check=True)
