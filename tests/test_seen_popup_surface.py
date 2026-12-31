"""Read-list foreground uses the context menu's one expressive surface and radius."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SWIPE = (ROOT / "org/telegram/ui/Components/PopupSwipeBackLayout.java").read_text()
POPUP = (ROOT / "org/telegram/ui/ActionBar/ActionBarPopupWindow.java").read_text()
SEEN = (ROOT / "org/telegram/ui/MessageSeenView.java").read_text()
CHAT = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()


def test_read_menu_entry_points_use_shared_rounded_surface_and_classic_fallback():
    page = java_block(SEEN, "public LinearLayout createMenuPage(")
    assert "new PopupSwipeBackLayout.ExpressiveListPage(context)" in page
    assert "if (!expressive)" in page and "ThemeBind.backgroundColor(page" in page
    assert "ActionBarPopupWindow.expressiveSurfaceColor(resourcesProvider)" in page
    assert "new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 1)" in page
    assert "new ActionBarPopupWindow.GapView" in page
    for name in ("ChatActivity", "PollItemMenu", "TodoItemMenu"):
        text = (ROOT / f"org/telegram/ui/{name}.java").read_text()
        assert "LinearLayout linearLayout = finalMessageSeenView.createMenuPage(backContainer);" in text
        assert "linearLayout.addView(listView2" in text
        assert "finalMessageSeenView.users.get(0)" in text
    assert "finalMessageSeenView.users.get(position)" in CHAT
    assert "ActionBarPopupWindow.MENU_CORNER_DP : 12))" in CHAT
    assert "swipeBackLayout != null && swipeBackLayout.hasSharedSurfaceForeground()" in POPUP
    assert "int surface = expressiveSurfaceColor(ActionBarPopupWindowLayout.this.resourcesProvider)" in POPUP
    assert "foregroundPaint.setColor(ActionBarPopupWindow.expressiveSurfaceColor(resourcesProvider))" in SWIPE
    draw = java_block(SWIPE, "protected boolean drawChild(")
    assert draw.index("foregroundOnGlass || segmented || hasSharedSurfaceForeground()") < draw.index("canvas.drawRect(child.getX()")
    assert "ActionBarPopupWindow.ActionBarPopupWindowLayout.hasExpressiveSurface(child)" in SWIPE


def test_forward_main_row_and_shortcut_use_canonical_pack_icon_without_changing_action():
    forward = CHAT[CHAT.index("items.add(LocaleController.getString(R.string.Forward));"):]
    assert "options.add(OPTION_FORWARD);\n                        icons.add(R.drawable.msg_forward);" in forward
    assert "NaConfig.INSTANCE.getShowNoQuoteForward().Bool()" in forward
    assert "icons.add(R.drawable.msg_forward_noquote);" in forward
    grouped = (ROOT / "tw/nekomimi/nekogram/ui/components/GroupedIconsView.java").read_text()
    assert "new OptionConfig(R.drawable.msg_forward, OPTION_FORWARD, OPTION_FORWARD_NOQUOTE, allowForward, allowForward)" in grouped
    assert "ContextCompat.getDrawable(context, config.iconResId)" in grouped
    packs = (ROOT / "app/exteraless/icons/BaseIconPacks.java").read_text()
    assert "map.put(R.drawable.msg_forward,               R.drawable.msg_share_remix)" in packs
    assert "map.put(R.drawable.msg_forward,               R.drawable.msg_share_solar)" in packs


def test_actual_viewport_geometry_and_background_at_every_swipe_frame(tmp_path):
    methods = "\n".join(java_block(SWIPE, signature) for signature in (
        "private static boolean isSharedSurfacePage(",
        "public boolean hasSharedSurfaceForeground(",
        "protected void dispatchDraw(Canvas canvas)"
    )).replace("app.exteraless.features.", "")
    probe = tmp_path / "ReadMenuSurfaceProbe.java"
    probe.write_text("""
import java.util.*;
class Base {
 static class View {
    float x,y,w,h; View(){} View(float y,float w,float h){this.y=y;this.w=w;this.h=h;}
    float getTop(){return y;} float getMeasuredWidth(){return w;} float getMeasuredHeight(){return h;}
 }
 static class ViewGroup extends View {
    List<View> children=new ArrayList<>();int getChildCount(){return children.size();}View getChildAt(int i){return children.get(i);}
 }
 List<View> children=new ArrayList<>();int getChildCount(){return children.size();}View getChildAt(int i){return children.get(i);}
 float getWidth(){return 400;}
 void dispatchDraw(Canvas c){c.children++;}
 static class Canvas {
    int draws,clips,children;Path drawn,clipped;int save(){return 1;}void restoreToCount(int s){}
    void drawPath(Path p,Paint paint){draws++;drawn=p;check(paint.color==0xff333355);}
    void clipPath(Path p){clips++;clipped=p;}
 }
 static class RectF {
    float l,t,r,b;void set(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}
    float height(){return b-t;}
 }
 static class Paint {int color;void setColor(int c){color=c;}}
 static class Path {
    enum Direction {CW}
    float rx,ry;RectF rect;void rewind(){}void addRoundRect(RectF r,float x,float y,Direction d){rect=r;rx=x;ry=y;}
 }
 static void check(boolean b){if(!b)throw new AssertionError();}
}
class ReadMenuSurfaceProbe extends Base {
 static class LinearLayout extends ViewGroup {}
 static class ScrollView extends ViewGroup {}
 static class ExpressiveListPage extends LinearLayout {}
 static class BuiltInFeatures {static boolean enabled=true;static boolean expressiveSettings(){return enabled;}}
 static class AndroidUtilities {static float density;static float dp(int i){return i*density;} static float lerp(float a,float b,float p){return a+(b-a)*p;}}
 static class ActionBarPopupWindow {static int MENU_CORNER_DP=23;static int expressiveSurfaceColor(Object provider){return 0xff333355;}}
 int currentForegroundIndex=1,lastHeightReported=-1;float transitionProgress,overrideForegroundHeight;boolean stickToRight;Object resourcesProvider;
 Path mPath=new Path();RectF mRect=new RectF();Paint foregroundPaint=new Paint();
 interface IntCallback {void run(int h);} IntCallback onHeightUpdateListener;
 METHODS
 public static void main(String[] args) {
    for(float density:new float[]{.75f,1f,1.5f,2f,2.625f,3.5f})
      for(boolean right:new boolean[]{false,true}) for(boolean enabled:new boolean[]{false,true})
       for(int wrapper=0;wrapper<3;wrapper++) for(int step=0;step<=20;step++){
         AndroidUtilities.density=density;BuiltInFeatures.enabled=enabled;
         ReadMenuSurfaceProbe test=new ReadMenuSurfaceProbe();test.stickToRight=right;test.transitionProgress=step/20f;
         View main=new View(1,240,160);test.children.add(main);
         ExpressiveListPage list=new ExpressiveListPage();list.w=190;list.h=300;list.y=4;
         View target=list;
         if(wrapper>0){LinearLayout l=new LinearLayout();l.w=list.w;l.h=list.h;l.y=list.y;l.children.add(list);target=l;}
         if(wrapper>1){ScrollView l=new ScrollView();l.w=list.w;l.h=list.h;l.y=list.y;l.children.add(target);target=l;}
         test.children.add(target);
         Canvas c=new Canvas();test.dispatchDraw(c);
         boolean expected=enabled&&step>0;
         check(test.hasSharedSurfaceForeground()==expected);
         check(c.draws==(expected?1:0)&&c.clips==1&&c.children==1);
         if(expected)check(c.drawn==c.clipped);
         float w=240+(190-240)*test.transitionProgress,h=160+(300-160)*test.transitionProgress;
         float radius=Math.min(Math.min(w,h)/2f,(enabled?23:12)*density);
         check(c.clipped.rx==radius&&c.clipped.ry==radius);
         check(Math.abs(c.clipped.rect.l-(right?400-w:0))<.001);
         check(Math.abs(c.clipped.rect.r-(right?400:w))<.001);
         check(Math.abs(c.clipped.rect.height()-h)<.001);
       }
    BuiltInFeatures.enabled=true;
    ReadMenuSurfaceProbe test=new ReadMenuSurfaceProbe();test.transitionProgress=1;test.children.add(new View(0,200,100));test.children.add(new View(0,200,110));
    Canvas c=new Canvas();test.dispatchDraw(c);check(!test.hasSharedSurfaceForeground()&&c.draws==0);
    test.currentForegroundIndex=-1;check(!test.hasSharedSurfaceForeground());
 }
}
""".replace("METHODS",methods))
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "ReadMenuSurfaceProbe"], check=True)
