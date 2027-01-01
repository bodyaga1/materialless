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
    assert prepare.index("captureNavigationStyle();") < prepare.index("useSpringAnimation()")
    assert "springRouteBackgroundDrawable =" in prepare and prepare.count(".getTransitionBackground(") == 1
    assert "setScaleX(m3s)" in touch and "setScaleX(m3s)" in settle
    assert "setTranslationY(" in touch and "setTranslationY(" in settle
    assert draw.index("if (horizontalBackGesture") < draw.index("if (transitionAnimationInProgress && springRouteBackgroundDrawable != null")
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
    # The moving chat already has its own glass/fade layers. Only the
    # revealed route and the other fragment types get an extra edge guard.
    assert "needsSwipeBackEdgeProtection(owner) && !(front && owner instanceof ChatActivity)" in draw
    bars = java_block(ROUTE, "private void drawSwipeBackSystemBars(")
    assert bars.index("if (front instanceof ChatActivity)") < bars.index("clipMovingChatFromSystemBars(canvas)") < bars.index("drawSwipeBackBand(canvas")
    assert bars.index("canvas.save()") < bars.index("clipMovingChatFromSystemBars(canvas)") < bars.index("canvas.restoreToCount(saved)")
    mask = java_block(ROUTE, "private void clipMovingChatFromSystemBars(")
    assert "getSwipeBackBounds(containerView, horizontalBackFrontBounds)" in mask
    assert "updateSwipeBackCornerRadii()" in draw and "updateSwipeBackCornerRadii()" in mask
    assert "clipPath.addRoundRect(horizontalBackFrontBounds, radii" in mask and "canvas.clipOutPath(clipPath)" in mask
    assert "canvas.clipOutRect(horizontalBackFrontBounds)" in mask and "Region.Op.DIFFERENCE" in mask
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

@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK required")
def test_system_guard_does_not_overpaint_transformed_chat(tmp_path):
    """Run the exact stationary-band route and transformed clip against a pixel surface."""
    methods = "\n".join(java_block(ROUTE, method) for method in (
        "private static boolean needsSwipeBackEdgeProtection(", "private static void getSwipeBackBounds(",
        "static float swipeBackEdgeOpacity(", "private boolean updateSwipeBackCornerRadii(",
        "private void drawSwipeBackSystemBars(", "private void clipMovingChatFromSystemBars(",
    ))
    java = tmp_path / "SwipeBackGuard.java"
    java.write_text("""
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
class SwipeBackGuard {
    static final int WIDTH=240, HEIGHT=480, CHAT=0xffd0a070, BACK=0xff9aa9bd, GUARD=0xff202020;
    static class RectF {
        float left,top,right,bottom;
        void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
        void offset(float x,float y){left+=x;right+=x;top+=y;bottom+=y;}
        Rectangle2D shape(){return new Rectangle2D.Float(left,top,right-left,bottom-top);}
    }
    static class Matrix {
        final View v; Matrix(View v){this.v=v;}
        void mapRect(RectF r){float x=v.tx+v.px*(1-v.sx),y=v.ty+v.py*(1-v.sy);r.set(x+r.left*v.sx,y+r.top*v.sy,x+r.right*v.sx,y+r.bottom*v.sy);}
    }
    static class View {
        float tx,ty,sx=1,sy=1,px=WIDTH/2f,py=HEIGHT/2f;
        int getWidth(){return WIDTH;} int getHeight(){return HEIGHT;} int getLeft(){return 0;} int getTop(){return 0;}
        Matrix getMatrix(){return new Matrix(this);}
    }
    static class Build {static class VERSION {static int SDK_INT=37;} static class VERSION_CODES {static final int S=31,O=26;}}
    static class WindowInsets {RoundedCorner getRoundedCorner(int i){return new RoundedCorner();}}
    static class RoundedCorner {int getRadius(){return 10;}}
    static class Region {enum Op {DIFFERENCE}}
    static class Path {
        enum Direction {CW}
        Shape shape;
        void rewind(){shape=null;}
        void addRoundRect(RectF r, float[] radii, Direction direction){
            shape=new RoundRectangle2D.Float(r.left,r.top,r.right-r.left,r.bottom-r.top,radii[0]*2,radii[1]*2);
        }
    }
    static class Canvas {
        final BufferedImage bitmap = new BufferedImage(WIDTH,HEIGHT,BufferedImage.TYPE_INT_ARGB);
        Area clip = new Area(new Rectangle(0,0,WIDTH,HEIGHT));
        ArrayDeque<Area> stack=new ArrayDeque<>();
        int clipMode;
        int save(){stack.push(new Area(clip));return stack.size();}
        void restoreToCount(int count){while(stack.size()>=count)clip=stack.pop();}
        void clipOutRect(RectF r){clipMode=2;clip.subtract(new Area(r.shape()));}
        void clipRect(RectF r, Region.Op op){clipMode=1;clip.subtract(new Area(r.shape()));}
        void clipOutPath(Path path){clipMode=3;clip.subtract(new Area(path.shape));}
        void fill(Shape shape,int color){Graphics2D g=bitmap.createGraphics();g.setClip(clip);g.setColor(new Color(color,true));g.fill(shape);g.dispose();}
        int pixel(int x,int y){return bitmap.getRGB(x,y);}
    }
    static class BaseFragment {
        boolean isSupportEdgeToEdge(){return true;}
        boolean drawEdgeNavigationBar(){return false;}
        boolean isLightStatusBar(){return true;}
        int getSwipeBackStatusBarColor(){return GUARD;}
        int getSwipeBackNavigationBarColor(){return GUARD;}
    }
    static class ChatActivity extends BaseFragment {}
    static class ColorUtils {static int blendARGB(int a,int b,float t){return a;}}
    static class Insets {int top=44,bottom=32;}
    View containerView=new View();
    RectF horizontalBackFrontBounds=new RectF();
    Path clipPath=new Path(); float[] radii=new float[8]; float innerTranslationX;
    boolean isRightLayout, protectBottom=true;
    final Insets systemAndDisplayInsets=new Insets();
    BaseFragment front=new ChatActivity(),back=new BaseFragment();
    float progress;
    static float clamp01(float f){return Math.max(0,Math.min(1,f));}
    static float dpf2(int n){return n;}
    WindowInsets getRootWindowInsets(){return new WindowInsets();}
    int getWidth(){return WIDTH;} int getHeight(){return HEIGHT;}
    BaseFragment getLastFragment(){return front;} BaseFragment getBackgroundFragment(){return back;}
    BaseFragment getSwipeBackColorOwner(BaseFragment f){return f;}
    boolean swipeBackProtectBottom(){return protectBottom;}
    float swipeBackProgress(){return progress;}
    void drawSwipeBackBand(Canvas c,float l,float t,float r,float b,int color,float alpha){
        c.fill(new Rectangle2D.Float(l,t,r-l,b-t),(Math.round(alpha*255)<<24)|(color&0xffffff));
    }
""" + methods + """
    Canvas frame(int sdk,boolean spring,float p,boolean isChat,boolean bottomOwnedByIme){
        Build.VERSION.SDK_INT=sdk;
        front=isChat?new ChatActivity():new BaseFragment();
        progress=p;innerTranslationX=p*WIDTH;
        containerView.tx=innerTranslationX;
        containerView.sx=containerView.sy=spring?1-.15f*p:1f;
        containerView.ty=0;
        protectBottom=!bottomOwnedByIme;
        RectF actual=new RectF();getSwipeBackBounds(containerView,actual);
        Canvas c=new Canvas();
        c.fill(new Rectangle(0,0,WIDTH,HEIGHT),BACK);
        c.fill(actual.shape(),CHAT);
        drawSwipeBackSystemBars(c);
        check(c.stack.isEmpty(),"guard clip must not escape the frame");
        return c;
    }
    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    public static void main(String[] args) {
        SwipeBackGuard route=new SwipeBackGuard();
        for(int sdk:new int[]{23,26,37})for(boolean spring:new boolean[]{false,true}){
            for(float p:new float[]{.12f,.4f,.7f,.4f,.12f}){
                Canvas card=route.frame(sdk,spring,p,true,false);
                RectF moving=route.horizontalBackFrontBounds;
                int x=(int)Math.min(WIDTH-1,Math.ceil(moving.left)+15);
                int yTop=(int)Math.ceil(moving.top)+10,yBottom=(int)Math.floor(moving.bottom)-10;
                if(x<WIDTH&&yTop<44)check(card.pixel(x,yTop)==CHAT,"moving chat top darkened");
                if(x<WIDTH&&yBottom>=HEIGHT-32)check(card.pixel(x,yBottom)==CHAT,"moving chat bottom darkened");
                check(card.pixel(0,3)==GUARD && card.pixel(0,HEIGHT-3)==GUARD,"revealed route lost physical guards");
                check(card.clipMode==(sdk>=31?3:sdk>=26?2:1),"wrong clipping API");
                Canvas other=route.frame(sdk,spring,p,false,false);
                if(yTop<44)check(other.pixel(x,yTop)==GUARD,"other card's guard changed");
                Canvas ime=route.frame(sdk,spring,p,true,true);
                check(ime.pixel(0,HEIGHT-3)==BACK,"IME-owned bottom covered");
            }
            Canvas cancelled=route.frame(sdk,spring,0f,true,false);
            check(cancelled.pixel(WIDTH/2,2)==CHAT&&cancelled.pixel(WIDTH/2,HEIGHT-2)==CHAT,"cancel leaves scrim");
            Canvas committed=route.frame(sdk,spring,1f,true,false);
            check(committed.pixel(WIDTH/2,2)==BACK&&committed.pixel(WIDTH/2,HEIGHT-2)==BACK,"finish leaves scrim");
        }
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-ea", "-Djava.awt.headless=true", "-cp", str(tmp_path), "SwipeBackGuard"], check=True)
