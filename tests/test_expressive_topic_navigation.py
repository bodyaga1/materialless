"""Exercise the actual panel bounds & state-dependent chip geometry in all three positions."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
TABS = (ROOT / "Components/TopicsTabsView.java").read_text()
TOPICS = (ROOT / "TopicsFragment.java").read_text()
RAIL = (ROOT / "RightSlidingDialogContainer.java").read_text()


def test_topic_panel_geometry(tmp_path):
    methods = "\n".join(java_block(TABS, signature) for signature in (
        "private void getPanelBounds(",
        "private static void drawTabSurface(",
        "private static int counterFill(",
    ))
    java = """
class TopicPanelTest {
    static int dp(float x){return Math.round(x);}
    static float lerp(float a,float b,float t){return a+(b-a)*t;}
    static class Theme {
        static class ResourcesProvider {}
        static final int key_chats_unreadCounterMuted=1;
        static int getColor(int key,ResourcesProvider p){return 0x112233;}
    }
    static class PlayerColors {
        int surfaceHigh=1,primaryContainer=2,primary=3;
        static PlayerColors fromTheme(Theme.ResourcesProvider p){return new PlayerColors();}
    }
    static class ColorUtils {
        static int blendARGB(int a,int b,float t){return t==1?b:a;}
    }
    static class Paint { int color; void setColor(int c){color=c;} }
    static class RectF {
        float l,t,r,b;
        void set(float l,float t,float r,float b){this.l=l; this.t=t; this.r=r; this.b=b;}
    }
    static class View {
        float x,y; int w,h;
        float getX(){return x;} float getY(){return y;} int getWidth(){return w;} int getHeight(){return h;}
    }
    static class Canvas {
        float l,t,r,b,radius; int color;
        void drawRoundRect(float l,float t,float r,float b,float rx,float ry,Paint p){
            this.l=l;this.t=t;this.r=r;this.b=b;this.radius=rx;this.color=p.color;
        }
    }
    float sideMenuBackgroundMarginBottom = 100;
    View sideTabsContainer = new View();
    int getHeight(){return 800;}
    METHODS
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args) {
        TopicPanelTest panel = new TopicPanelTest();
        View row = new View(); row.w=320; row.h=36; row.x=7;
        RectF b = new RectF();
        for(float y : new float[]{-30,95,728}) {
            row.y=y; panel.getPanelBounds(row,b);
            check(b.l==7 && b.r==327 && b.t==y && b.b==y+36);
        }
        View side=panel.sideTabsContainer; side.w=64;side.h=786;side.y=95;
        for(float x : new float[]{-64,-30,7}) {
            side.x=x; panel.getPanelBounds(side,b);
            check(b.l==x&&b.r==x+64&&b.t==95&&b.b==693);
        }
        for(boolean vertical : new boolean[]{true,false}) {
            for(int step=0;step<=20;step++) {
                float t=step/20f; Canvas c=new Canvas();
                int w=vertical?64:140,h=vertical?64:36;
                drawTabSurface(c,new Paint(),w,h,t,vertical,null);
                check(c.l>0&&c.r<w&&c.t>0&&c.b<h);
                check(c.radius>0&&c.radius<=(c.b-c.t)/2);
                if(step==20)check(c.color==2);
            }
        }
        check(counterFill(null,Theme.key_chats_unreadCounterMuted,1)==0xff112233);
        check(counterFill(null,2,1)==3);
    }
}
""".replace("METHODS",methods)
    file=tmp_path/"TopicPanelTest.java"
    file.write_text(java)
    subprocess.run(["java",str(file)],check=True)


def test_redesign_routes_and_reversal():
    assert "drawPanel(canvas, sideTabsContainer)" in TABS
    assert "drawPanel(canvas, topTabsContainer)" in TABS
    assert "getTabsVisibility(topicBottom ? Position.BOTTOM : Position.TOP)" in TABS
    assert "pendingSidemenu = side == sidemenuEnabled ? null : side" in TABS
    assert TABS.count("if (animation != selectAnimator) return;") == 2
    assert "ChatCardStyle.pinnedBadgeInk(fill, resourcesProvider)" in TABS
    assert "ChatCardStyle.applyMargins(dialogCell)" in TOPICS
    assert "if (drawDivider && !isCardStyle())" in TOPICS
    assert RAIL.count("configureOpenAnimator(openAnimator)") == 3
    assert "cancelOpeningForGesture();" in RAIL
    assert "currentActionBarView.setAlpha(expressiveTopics() ? forumHeaderAlpha(openedProgress) : 1f)" in RAIL

def test_standalone_forum_bottom_panel_uses_join_state_and_safe_insets():
    layout = java_block(TOPICS, "public View createView(Context context)")
    style = java_block(TOPICS, "private void updateBottomActionStyle()")
    padding = java_block(TOPICS, "public void checkUi_listViewPadding()")
    assert "ChatCardStyle.enabled() && !openedForSelect" in TOPICS
    assert "actionBar.setDrawBlurBackdrop(false)" in layout
    assert "bottomPanelHeight() + bottomInset" in layout
    assert "navigationBarHeight + (usesExpressiveTopics() ? additionNavigationBarHeight : 0)" in layout
    assert "LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 52, Gravity.TOP, 0, 8, 0, 0)" in layout
    assert "bottomOverlayAction.setClipToOutline(true)" in layout
    assert "bottomOverlayAction.addView(bottomOverlayProgress" in layout
    assert "if (bottomButtonType == BOTTOM_BUTTON_TYPE_REPORT)" in layout
    assert "joinToGroup();" in layout
    assert "getMessagesController().isJoiningChannel(chatId)" in style
    assert "Theme.key_featuredStickers_addButton" in style
    assert "Theme.key_featuredStickers_buttonText" in style
    assert "report ? dp(52 + 6) : 0" in style
    assert "bottomPannelVisible ? bottomPanelHeight() : 0" in padding
    assert "bottomOverlayContainer.setVisibility(View.VISIBLE)" in TOPICS
    assert "bottomOverlayChatText.setEnabled(false)" in TOPICS
