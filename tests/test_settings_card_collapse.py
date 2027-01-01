"""The settings card collapses at the fixed top edge like the real profile."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
CARD = JAVA / "app/exteraless/settingslist/ExpressiveSettings.java"
ACTIVITY = JAVA / "org/telegram/ui/SettingsActivity.java"


def test_stages_follow_scroll_without_relayout(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    method = java_block(CARD.read_text(), "static float collapseStage(")
    probe = tmp_path / "CollapseProbe.java"
    probe.write_text("public class CollapseProbe {\n" + method + """
        static void check(boolean b) { if (!b) throw new AssertionError(); }
        public static void main(String[] args) {
            for (float height : new float[]{100, 148, 240, 340, 480}) {
                for (float split : new float[]{1, height*.25f, height*.7f, height-1}) {
                    float lastI=0, lastA=0;
                    for (int n=-10; n<=height+10; n++) {
                        float i=collapseStage(n,0,split), a=collapseStage(n,split,height);
                        check(i>=lastI && a>=lastA && i>=0 && a>=0 && i<=1 && a<=1);
                        check(a==0 || i==1); // no action begins before identity is gone
                        lastI=i; lastA=a;
                    }
                    check(collapseStage(split,0,split)==1);
                    check(collapseStage(split,split,height)==0);
                    check(collapseStage(height,split,height)==1);
                    check(collapseStage(-10,0,split)==0); // reverse and overscroll restore
                    check(collapseStage(-10,split,height)==0);
                }
            }
        }
    }
""")
    subprocess.run([javac, str(probe)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "CollapseProbe"], check=True)


def test_settings_entrypoint_and_toggle_restore_normal_layout():
    activity = ACTIVITY.read_text()
    card = CARD.read_text()
    callback = java_block(activity, "private void updateExpressiveCardCollapse()")
    assert "updateExpressiveCardCollapse();" in activity
    assert "listView.getPaddingTop() + expressive.getTopSpaceHeight() - getListItemTop(card)" in callback
    assert "findContainingItemView(card)" in callback
    assert "settingsCardCollapse()" in callback and "MaterialMotion.enabled()" not in callback
    assert "updateExpressiveCardCollapse();" in java_block(activity, "public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy)")
    list_draw = java_block(activity, "protected void dispatchDraw(Canvas canvas)", "listView = new UniversalRecyclerView(")
    assert "updateExpressiveCardCollapse();" in list_draw and "super.dispatchDraw(canvas);" in list_draw
    assert "searchItem.isSearchFieldVisible2()" in callback
    assert "expressive.setCollapseOffset(0f)" in callback
    assert "simpleActionBar.setTitle(getString(R.string.Settings))" in activity
    morph = java_block(card, "public void setCollapseOffset(")
    assert "setLayoutParams" not in morph and "requestLayout" not in morph
    assert "avatarView.setStateListAnimator(null)" in morph and "press(avatarView)" in morph
    assert "collapseTop = hidden" in morph and "cardSurface.invalidateOutline()" in morph
    assert "outline.setRoundRect(0, collapseTop, view.getWidth(), bottom," in card
    assert "Math.min(dp(32), Math.min(view.getWidth(), bottom - collapseTop) * .5f)" in card
    assert "event.getY() < collapseTop" in card
    assert "buttons.setScaleX" not in morph and "cardSurface.setAlpha" not in morph
    assert "nameView.setAlpha" not in morph and "subView.setAlpha" not in morph
    assert "buttons.setScaleY" in morph and "buttons.setAlpha(visible)" in morph
    assert "View.INVISIBLE" in morph
    config = (JAVA / "app/exteraless/features/BuiltInFeatures.java").read_text()
    settings = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    backup = (JAVA / "tw/nekomimi/nekogram/helpers/SettingsBackupPolicy.java").read_text()
    assert 'SETTINGS_CARD_COLLAPSE = "settings_card_collapse"' in config
    assert 'toggle("settingsCardCollapse"' in settings
    assert backup.count('"settings_card_collapse"') == 2

def test_real_scroll_callback_updates_card_without_parent_draw(tmp_path):
    """Run production scroll callback and view transforms against a minimal view hierarchy.

    Beta 28 only called the morph from the outer dispatchDraw, which can be cached.
    The probe invokes onScrolled directly, as RecyclerView does, without drawing that parent.
    """
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    activity = ACTIVITY.read_text()
    card = CARD.read_text()
    update = java_block(activity, "private void updateExpressiveCardCollapse()").replace(
        "app.exteraless.features.BuiltInFeatures.", "BuiltInFeatures.")
    scroll = java_block(activity, "public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy)").replace("@NonNull ", "")
    pos = java_block(activity, "private float getListItemTop(View view)")
    morphs = "\n".join(java_block(card, signature) for signature in (
        "public void setCollapseOffset(",
        "static float collapseStage(", "private int getTopSpaceDp()", "public int getTopSpaceHeight()",
        "public int getCollapseHeight()", "public int getCollapsedActionsHeight()", "public float getIdentityCollapse()"))
    probe = tmp_path / "SettingsScrollProbe.java"
    collapse_helper = (JAVA / "app/exteraless/settingslist/ProfileHeaderCollapse.java").read_text().replace("package app.exteraless.settingslist;", "").replace("public final class ProfileHeaderCollapse", "final class ProfileHeaderCollapse")
    probe.write_text(collapse_helper + """
class View {
    static final int VISIBLE=0, INVISIBLE=4;
    View parent; float y, alpha=1, sx=1, sy=1, translation, tx; int height=288, width=320, top, left, visibility=VISIBLE;
    boolean attached=true, animator=true;
    View getParent(){return parent;} float getY(){return y;} int getTop(){return top;}
    int getHeight(){return height;} int getWidth(){return width;} int getLeft(){return left;} int getBottom(){return top+height;} boolean isAttachedToWindow(){return attached;}
    void setStateListAnimator(Object a){animator=a!=null;} void setScaleX(float v){sx=v;}
    void setScaleY(float v){sy=v;} void setTranslationY(float v){translation=v;} void setTranslationX(float v){tx=v;}
    void setProfileCollapseProgress(float p){}
    void setAlpha(float v){alpha=v;} void setVisibility(int v){visibility=v;}
    void invalidate(){} void invalidateOutline(){} void setPivotY(float y){}
}
class RecyclerView extends View {
    int paddingTop=120; boolean scrollingByUser=true;
    int getPaddingTop(){return paddingTop;}
    int firstPosition=0;
    int getChildCount(){return 1;} View getChildAt(int i){return this;} int getChildAdapterPosition(View v){return firstPosition;}
    View findContainingItemView(View v){while(v!=null && v.parent!=this)v=v.parent;return v;}
}
class MaterialMotion { static boolean on=true; static boolean enabled(){return on;} }
class BuiltInFeatures { static boolean on=true; static boolean settingsCardCollapse(){return on;} }
class AndroidUtilities { static float density=1f; static void hideKeyboard(View v){} }
class Search { boolean open; boolean isSearchFieldVisible2(){return open;} }
class Card {
    final View profileBlock=new View(), cardSurface=new View(), column=new View(), buttons=new View(),
        avatarView=new View(), nameView=new View(), subView=new View(), profilePattern=new View(), cameraButton=new View();
    float identityCollapse; int collapseTop;
    int topSpacePx=64, titleHeightDp=64;
    static int dp(int d){return d;}
    static void press(View v){v.animator=true; v.sx=v.sy=1;}
    boolean isAvatarDragging(){return false;}
    Card(){column.top=150; buttons.top=54; buttons.height=48; cardSurface.top=4; avatarView.top=18; avatarView.height=120; avatarView.width=120; avatarView.left=100; nameView.height=28; subView.top=30; subView.height=20; cameraButton.parent=buttons;}
    // MORPHS
}
public class SettingsScrollProbe {
    Card expressive=new Card();
    RecyclerView listView=new RecyclerView();
    Search searchItem=new Search();
    View fragmentView=new View(), holder=new View();
    float headerProgress;
    void updateSettingsIdentityHeader(float value){headerProgress=value;}
    void updateActionBarVisible(){} void updateAvatarHide(){}
    // UPDATE
    // SCROLL
    // POSITION
    static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    void scrollTo(int offset){
        holder.y=listView.paddingTop+expressive.getTopSpaceHeight()-offset;
        onScrolled(listView,0,offset);
    }
    public static void main(String[] args) {
        SettingsScrollProbe s=new SettingsScrollProbe();
        Card c=s.expressive;
        c.profileBlock.parent=s.holder; s.holder.parent=s.listView;
        s.scrollTo(0); check(c.avatarView.sx==1 && c.buttons.sx==1 && c.collapseTop==0,"expanded at rest");
        // Card's rounded top stays pinned; its bottom follows the exact scroll delta.
        for(int offset=0;offset<=288;offset++) {
            s.scrollTo(offset);
            check(c.collapseTop==offset,"visible rounded top follows scroll");
            check(s.holder.y+c.cardSurface.top+c.collapseTop==listTop(s),"screen top fixed");
            check(c.cardSurface.alpha==1 && c.buttons.sx==1,"no whole-card fade or horizontal squeeze");
            check(c.nameView.alpha==1 && c.subView.alpha==1,"identity stays legible until clipped");
            if(offset<=204) check(c.buttons.alpha==1 && c.buttons.sy==1,"actions unchanged until clipped");
            if(offset>=252) check(c.buttons.visibility==View.INVISIBLE,"actions hidden at their bottom");
        }
        check(c.cardSurface.visibility==View.INVISIBLE,"collapsed");
        for(int offset=288;offset>=0;offset--){
            s.scrollTo(offset);
            check(c.collapseTop==offset,"reverse follows the same geometry");
            check(c.cardSurface.visibility==(offset==288?View.INVISIBLE:View.VISIBLE),"no sudden background fade");
        }
        check(c.avatarView.sx==1 && c.avatarView.alpha==1 && c.avatarView.animator,"press and portrait reset");
        s.scrollTo(55); check(c.avatarView.sx<1 && c.avatarView.alpha==1 && c.avatarView.visibility==View.VISIBLE,"portrait shrinks without premature fade");
        s.scrollTo(150); check(c.avatarView.sx<.5f && c.nameView.visibility==View.VISIBLE,"avatar follows the profile collapse factor");
        s.scrollTo(196); check(c.avatarView.visibility==View.INVISIBLE,"portrait gone at action-only endpoint");
        s.scrollTo(225); check(c.buttons.alpha>0 && c.buttons.alpha<1 && c.buttons.sy<1,"actions fade only at clipping boundary");
        // Parent translation and inset changes must not affect collapse progress.
        s.listView.y=-250; s.listView.paddingTop=370; s.scrollTo(0);
        check(c.collapseTop==0,"no collapse at top after inset update");
        s.scrollTo(55); float scale=c.avatarView.sx;
        s.listView.y=15; s.listView.paddingTop=155; s.scrollTo(55);
        check(c.avatarView.sx==scale && c.collapseTop==55,"same scroll progress with different inset");
        BuiltInFeatures.on=false; s.scrollTo(180);
        check(c.avatarView.sx==1 && c.collapseTop==0,"off restores normal scrolling");
        BuiltInFeatures.on=true; s.scrollTo(55); check(c.collapseTop==55,"toggle on works immediately");
        s.searchItem.open=true; s.scrollTo(180); check(c.collapseTop==0,"search resets");
        s.searchItem.open=false; s.scrollTo(180); check(c.collapseTop==180,"rebound settings card");
        c.profileBlock.attached=false; s.scrollTo(180); check(c.collapseTop==0,"detach resets");
        s.listView.firstPosition=2; s.scrollTo(280); check(s.headerProgress==1,"recycled card retains collapsed header");
        s.searchItem.open=true; s.scrollTo(280); check(s.headerProgress==0,"search restores Settings title");
        s.searchItem.open=false; s.listView.firstPosition=0; s.scrollTo(0); check(s.headerProgress==0,"scrolling above card restores title");
        c.profileBlock.attached=true; c.cameraButton.parent=c.cardSurface; c.cameraButton.top=210; c.cameraButton.height=44;
        s.scrollTo(232); check(c.cameraButton.alpha>0 && c.cameraButton.alpha<1,"side camera follows its own clipped bounds");
        s.scrollTo(254); check(c.cameraButton.visibility==View.INVISIBLE,"side camera gone");
        c.cameraButton.parent=c.buttons; s.scrollTo(0); check(c.cameraButton.visibility==View.VISIBLE && c.cameraButton.alpha==1,"center camera restored");
        MaterialMotion.on=false; s.scrollTo(225); check(c.buttons.sy==1 && c.collapseTop==225,"reduced motion keeps geometry");
    }
    static int listTop(SettingsScrollProbe s){return s.listView.paddingTop+s.expressive.getTopSpaceHeight()+s.expressive.cardSurface.top;}
}
""".replace("// MORPHS", morphs).replace("// UPDATE", update).replace("// SCROLL", scroll).replace("// POSITION", pos))
    subprocess.run([javac, str(probe)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "SettingsScrollProbe"], check=True)

def test_profile_and_settings_share_exact_settling_thresholds(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    helper = JAVA / "app/exteraless/settingslist/ProfileHeaderCollapse.java"
    harness = tmp_path / "CollapseSettleProbe.java"
    harness.write_text("""
import app.exteraless.settingslist.ProfileHeaderCollapse;
public class CollapseSettleProbe {
    static void check(boolean yes) { if (!yes) throw new AssertionError(); }
    public static void main(String[] args) {
        for(int full:new int[]{240,300,480}) {
            float actions=full*.3f;
            check(ProfileHeaderCollapse.target(full*.7f,full,actions,0)==full);
            check(ProfileHeaderCollapse.target(full*.7f,full,actions,-1001)==actions);
            check(ProfileHeaderCollapse.target(full*.59f,full,actions,0)==actions);
            check(ProfileHeaderCollapse.target(actions*.6f,full,actions,0)==0);
            check(ProfileHeaderCollapse.target(actions*.61f,full,actions,0)==actions);
            check(ProfileHeaderCollapse.target(full*.4f,full,0,0)==full);
            check(ProfileHeaderCollapse.target(full*.4f,full,0,-1001)==0);
            check(ProfileHeaderCollapse.identity(full,full,actions)==1);
            check(ProfileHeaderCollapse.identity(actions,full,actions)==0);
        }
    }
}""")
    subprocess.run(["javac", "-d", str(tmp_path), str(helper), str(harness)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "CollapseSettleProbe"], check=True)
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    activity = ACTIVITY.read_text()
    assert "ProfileHeaderCollapse.target(" in java_block(profile, "private void settleHeader(")
    settle = java_block(activity, "private void settleExpressiveCard(")
    assert "ProfileHeaderCollapse.target(" in settle and "CubicBezierInterpolator.EASE_OUT_QUINT" in settle
    assert "settingsCardUserScroll = fling;" in settle
    assert "expressive.isAvatarDragging()" in settle and "searchItem.isSearchFieldVisible2()" in settle
    assert "settingsAccountsMenu.isShown()" in settle and "otherItem.isSubMenuShowing()" in settle
    scroll = java_block(activity, "public void onScrollStateChanged(")
    assert "SCROLL_STATE_DRAGGING && settingsCardTouchActive" in scroll
    assert "!settingsCardTouchActive && settingsCardUserScroll" in scroll
    assert "if (settingsCardUserScroll) settleExpressiveCard(velocity)" in activity


def test_release_and_fling_settle_without_programmatic_snaps(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    helper = JAVA / "app/exteraless/settingslist/ProfileHeaderCollapse.java"
    settle = java_block(ACTIVITY.read_text(), "private void settleExpressiveCard(").replace(
        "app.exteraless.features.BuiltInFeatures.", "BuiltInFeatures.").replace(
        "app.exteraless.settingslist.ProfileHeaderCollapse.", "ProfileHeaderCollapse.")
    harness = tmp_path / "CollapseFlingProbe.java"
    harness.write_text("""
import app.exteraless.settingslist.ProfileHeaderCollapse;
public class CollapseFlingProbe {
    static class View {boolean attached=true; boolean isAttachedToWindow(){return attached;}}
    static class Card {
        View profileBlock=new View(); boolean drag;
        boolean isAvatarDragging(){return drag;}
        int getCollapseHeight(){return 300;} int getCollapsedActionsHeight(){return 90;} int getTopSpaceHeight(){return 64;}
    }
    static class RecyclerView {
        static final int SCROLL_STATE_SETTLING=2;
        int state=2, scrolled, calls, top=164; boolean containing=true;
        int getScrollState(){return state;} int getPaddingTop(){return 100;}
        View findContainingItemView(View v){return containing?v:null;}
        void smoothScrollBy(int x,int y,Object e){scrolled=y;calls++;}
    }
    static class Search {boolean open;boolean isSearchFieldVisible2(){return open;}}
    static class Menu {boolean showing;boolean isShown(){return showing;}boolean isSubMenuShowing(){return showing;}boolean isShowing(){return showing;}}
    static class BuiltInFeatures {static boolean enabled=true;static boolean settingsCardCollapse(){return enabled;}}
    static class CubicBezierInterpolator {static Object EASE_OUT_QUINT=new Object();}
    Card expressive=new Card(); RecyclerView listView=new RecyclerView(); Search searchItem=new Search();
    Menu otherItem=new Menu(),visibleDialog=new Menu(),settingsAccountsMenu=new Menu(); boolean settingsCardUserScroll;
    float getListItemTop(View v){return listView.top;}
    """ + settle + """
    void idle(){listView.state=0;if(settingsCardUserScroll) settleExpressiveCard(0);}
    static void check(boolean yes) {if(!yes) throw new AssertionError();}
    public static void main(String[] args) {
        CollapseFlingProbe p=new CollapseFlingProbe();
        // User flings back from deep in the list and the card is detached at release.
        p.settingsCardUserScroll=true;p.listView.containing=false;p.settleExpressiveCard(900);
        check(p.settingsCardUserScroll&&p.listView.calls==0);
        p.listView.containing=true;p.listView.top=164-60;p.idle();
        check(!p.settingsCardUserScroll&&p.listView.scrolled==-60&&p.listView.calls==1);
        // No user flag: a programmatic scroll into the middle never snaps.
        p.listView.top=164-150;p.idle();check(p.listView.calls==1);
        // At actions-only endpoint, keep natural fling pending until it actually ends.
        p.listView.state=2;p.settingsCardUserScroll=true;p.listView.top=164-210;p.settleExpressiveCard(0);
        check(p.settingsCardUserScroll&&p.listView.calls==1);
        p.listView.top=164-260;p.idle();check(!p.settingsCardUserScroll&&p.listView.scrolled==40);
        // Menu, search, opt-out and active portrait drag suppress settling.
        p.listView.top=164-100;p.settingsAccountsMenu.showing=true;p.settingsCardUserScroll=true;
        p.settleExpressiveCard(-1300);check(!p.settingsCardUserScroll&&p.listView.calls==2);
        p.settingsAccountsMenu.showing=false;p.searchItem.open=true;p.settingsCardUserScroll=true;
        p.settleExpressiveCard(-1300);check(!p.settingsCardUserScroll&&p.listView.calls==2);
        p.searchItem.open=false;p.expressive.drag=true;p.settingsCardUserScroll=true;
        p.settleExpressiveCard(-1300);check(!p.settingsCardUserScroll&&p.listView.calls==2);
        p.expressive.drag=false;BuiltInFeatures.enabled=false;p.settingsCardUserScroll=true;
        p.settleExpressiveCard(-1300);check(!p.settingsCardUserScroll&&p.listView.calls==2);
    }
}""")
    subprocess.run(["javac", "-d", str(tmp_path), str(helper), str(harness)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "CollapseFlingProbe"], check=True)

def test_identity_morph_tracks_scroll_and_restores_native_header(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    helper = JAVA / "app/exteraless/settingslist/ProfileHeaderCollapse.java"
    harness = tmp_path / "IdentityHandoffProbe.java"
    harness.write_text("""
import app.exteraless.settingslist.ProfileHeaderCollapse;
public class IdentityHandoffProbe {
    static void check(boolean yes) {if(!yes)throw new AssertionError();}
    public static void main(String[] args) {
        check(ProfileHeaderCollapse.settingsTitleAlpha(0f)==1f);
        check(ProfileHeaderCollapse.settingsTitleAlpha(.5f)==0f);
        check(ProfileHeaderCollapse.settingsTitleAlpha(1f)==1f);
        for(int i=820;i<=1000;i++) {
            float t=i/1000f;
            float a=ProfileHeaderCollapse.settingsTitleAlpha(t);
            float b=ProfileHeaderCollapse.movingTitleAlpha(t);
            check(Math.abs(a+b-1f)<.00001f);
        }
        check(ProfileHeaderCollapse.movingTitleAlpha(0f)==1f);
        check(ProfileHeaderCollapse.movingTitleAlpha(1f)==0f);
    }
}""")
    subprocess.run(["javac", "-d", str(tmp_path), str(helper), str(harness)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "IdentityHandoffProbe"], check=True)
    card=CARD.read_text()
    activity=ACTIVITY.read_text()
    draw=java_block(card, "public void drawCollapsingIdentity(")
    assert "hiddenX, t * t * t" in draw and "hiddenY, t" in draw
    assert "cardLocation[1] - overlayLocation[1] + collapseTop" in draw
    assert "centerY - dp(9)" in draw and "centerY + dp(11)" in draw
    assert "ProfileHeaderCollapse.movingTitleAlpha(t)" in draw
    assert "view.draw(canvas)" in java_block(card, "private static void drawMovingView(")
    assert "headerRedesignsEnabled()" in java_block(activity, "private void updateSettingsIdentityHeader(")
    assert "settingsIdentityNotch.bounds.centerY()" in java_block(activity, "private void drawSettingsIdentity(")
    assert "simpleActionBar.setTitle(expressive.getProfileName())" in activity
    assert "simpleActionBar.setSubtitle(expressive.getProfileSubtitle())" in activity
    assert "settingsIdentityStatus.detach()" in activity
    assert "settingsIdentitySeal.detach()" in activity


def test_actual_identity_overlay_to_notch_and_pinned_title(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    helper = JAVA / "app/exteraless/settingslist/ProfileHeaderCollapse.java"
    implementation = CARD.read_text()
    methods = "\n".join(java_block(implementation, signature) for signature in (
        "public void drawCollapsingIdentity(", "private float identityTextCenter(", "static float collapseStage("))
    harness = tmp_path / "IdentityGeometryProbe.java"
    harness.write_text("""
import app.exteraless.settingslist.ProfileHeaderCollapse;
import java.util.ArrayList;
public class IdentityGeometryProbe {
    static class Canvas {ArrayList<float[]> draws=new ArrayList<>();}
    static class BuiltInFeatures {static final int AVATAR_CENTER=1;}
    static class LocaleController {static boolean isRTL=false;}
    static class AndroidUtilities {static float lerp(float a,float b,float t){return a+(b-a)*t;}}
    static class Paint {float measureText(String text){return 84f;}}
    static class View {
        int x,y,left,top,w,h;
        boolean attached=true;
        View(int x,int y,int left,int top,int w,int h){this.x=x;this.y=y;this.left=left;this.top=top;this.w=w;this.h=h;}
        void getLocationInWindow(int[] dest){dest[0]=x;dest[1]=y;}
        int getWidth(){return w;} int getHeight(){return h;} int getLeft(){return left;} int getTop(){return top;}
        boolean isAttachedToWindow(){return attached;} float getExactWidth(){return 90f;}
        String getText(){return "identity";} Paint getPaint(){return new Paint();}
    }
    int avatarPosition=BuiltInFeatures.AVATAR_CENTER, collapseTop;
    float identityCollapse; boolean identityOverlay=true;
    final int[] overlayLocation=new int[2], cardLocation=new int[2], toolbarLocation=new int[2];
    View host=new View(0,0,0,0,360,760), cardSurface=new View(12,104,0,0,336,300),
        toolbar=new View(12,44,0,0,46,46),
        avatarView=new View(0,0,108,18,120,120), column=new View(0,0,12,150,312,110),
        nameView=new View(0,0,0,0,312,28), subView=new View(0,0,0,30,312,20),
        realName=new View(130,46,0,0,100,24), realSub=new View(140,72,0,0,80,20);
    static int dp(int d){return d;}
    static void drawMovingView(Canvas canvas, View view,float x,float y,float local,float scale,float alpha){
        canvas.draws.add(new float[]{x,y,scale,alpha});
    }
""" + methods + """
    Canvas at(float t,int hidden) {
        identityCollapse=t;collapseTop=hidden;cardSurface.y=104-hidden;
        Canvas c=new Canvas();
        drawCollapsingIdentity(c,host,toolbar,realName,realSub,180,13,16);
        return c;
    }
    static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    static boolean near(float a,float b){return Math.abs(a-b)<.8;}
    public static void main(String[] args) {
        IdentityGeometryProbe p=new IdentityGeometryProbe();
        check(p.at(0,0).draws.isEmpty(),"expanded original views only");
        Canvas early=p.at(.001f,1);
        check(early.draws.size()==3,"all three identity views move");
        check(near(early.draws.get(0)[0],180)&&near(early.draws.get(0)[1],182),"avatar starts at actual card center");
        check(near(early.draws.get(1)[1],268),"name starts at original card row");
        Canvas middle=p.at(.5f,90), again=p.at(.5f,175);
        for(int i=0;i<3;i++) for(int j=0;j<4;j++)check(near(middle.draws.get(i)[j],again.draws.get(i)[j]),"pinned card coordinates stable");
        Canvas end=p.at(.999f,220);
        check(near(end.draws.get(0)[1],13)&&near(end.draws.get(0)[0],180),"avatar goes to center camera");
        check(near(end.draws.get(1)[0],180)&&near(end.draws.get(1)[1],58),"name converges on measured toolbar title");
        check(near(end.draws.get(2)[1],82),"subtitle converges on toolbar subtitle");
        check(p.at(1,270).draws.isEmpty(),"real collapsed header only");
        p.avatarPosition=0;p.avatarView.left=16;
        Canvas side=p.at(.001f,0);check(near(side.draws.get(0)[0],88),"side portrait moves from actual left");
        check(near(p.at(.999f,220).draws.get(0)[0],180),"side portrait ends at camera too");
    }
}""")
    subprocess.run(["javac", "-d", str(tmp_path), str(helper), str(harness)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "IdentityGeometryProbe"], check=True)
