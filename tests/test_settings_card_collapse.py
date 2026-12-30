"""Profile card animation is reversible, sequential and follows the visible settings list."""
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
    assert "updateExpressiveCardCollapse();" in java_block(activity, "listView = new UniversalRecyclerView(")
    assert "searchItem.isSearchFieldVisible2()" in callback
    assert "expressive.setCollapseOffset(0f)" in callback
    assert "simpleActionBar.setTitle(getString(R.string.Settings))" in activity
    morph = java_block(card, "public void setCollapseOffset(")
    assert "setLayoutParams" not in morph and "requestLayout" not in morph
    assert "avatarView.setStateListAnimator(null)" in morph and "press(avatarView)" in morph
    assert "collapseText(nameView, identity)" in morph and "collapseText(subView, identity)" in morph
    assert "buttons.setScaleX" in morph and "cardSurface.setAlpha" in morph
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
        "public void setCollapseOffset(", "private static void collapseText(",
        "static float collapseStage(", "private int getTopSpaceDp()", "public int getTopSpaceHeight()"))
    probe = tmp_path / "SettingsScrollProbe.java"
    probe.write_text("""
class View {
    static final int VISIBLE=0, INVISIBLE=4;
    View parent; float y, alpha=1, sx=1, sy=1, translation; int height=288, top, visibility=VISIBLE;
    boolean attached=true, animator=true;
    View getParent(){return parent;} float getY(){return y;} int getTop(){return top;}
    int getHeight(){return height;} boolean isAttachedToWindow(){return attached;}
    void setStateListAnimator(Object a){animator=a!=null;} void setScaleX(float v){sx=v;}
    void setScaleY(float v){sy=v;} void setTranslationY(float v){translation=v;}
    void setAlpha(float v){alpha=v;} void setVisibility(int v){visibility=v;}
    void invalidate(){}
}
class RecyclerView extends View {
    int paddingTop=120; boolean scrollingByUser=true;
    int getPaddingTop(){return paddingTop;}
    View findContainingItemView(View v){while(v!=null && v.parent!=this)v=v.parent;return v;}
}
class BuiltInFeatures { static boolean on=true; static boolean settingsCardCollapse(){return on;} }
class AndroidUtilities { static float density=1f; static void hideKeyboard(View v){} }
class Search { boolean open; boolean isSearchFieldVisible2(){return open;} }
class Card {
    final View profileBlock=new View(), cardSurface=new View(), column=new View(), buttons=new View(),
        avatarView=new View(), nameView=new View(), subView=new View(), profilePattern=new View();
    float identityCollapse, actionsCollapse;
    int topSpacePx=64, titleHeightDp=64;
    static int dp(int d){return d;}
    static void press(View v){v.animator=true; v.sx=v.sy=1;}
    Card(){column.top=150; buttons.top=54; cardSurface.top=4;}
    // MORPHS
}
public class SettingsScrollProbe {
    Card expressive=new Card();
    RecyclerView listView=new RecyclerView();
    Search searchItem=new Search();
    View fragmentView=new View(), holder=new View();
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
        s.scrollTo(0); check(c.avatarView.sx==1 && c.buttons.sx==1,"expanded at rest");
        s.scrollTo(55); check(c.avatarView.sx<.95f && c.avatarView.alpha<.95f,"avatar must visibly shrink during real scroll");
        check(c.buttons.sx==1 && c.cardSurface.alpha==1,"actions unchanged during first stage");
        s.scrollTo(155); check(c.avatarView.visibility==View.INVISIBLE && c.nameView.visibility==View.INVISIBLE,"identity finished first");
        check(c.buttons.sx<1 && c.cardSurface.alpha<1,"second stage begins");
        s.scrollTo(288); check(c.cardSurface.visibility==View.INVISIBLE,"collapsed");
        s.scrollTo(155); check(c.cardSurface.visibility==View.VISIBLE && c.avatarView.visibility==View.INVISIBLE,"reverse actions first");
        s.scrollTo(55); check(c.avatarView.visibility==View.VISIBLE && c.buttons.sx==1,"reverse identity second");
        s.scrollTo(0); check(c.avatarView.sx==1 && c.avatarView.alpha==1 && c.avatarView.animator,"press and portrait reset");
        // Parent translation and inset changes must not affect collapse progress.
        s.listView.y=-250; s.listView.paddingTop=370; s.scrollTo(0);
        check(c.avatarView.alpha==1 && c.cardSurface.alpha==1,"no collapse at top after inset update");
        s.scrollTo(55); float scale=c.avatarView.sx;
        s.listView.y=15; s.listView.paddingTop=155; s.scrollTo(55);
        check(c.avatarView.sx==scale,"same scroll progress with different inset");
        BuiltInFeatures.on=false; s.scrollTo(180);
        check(c.avatarView.alpha==1 && c.cardSurface.alpha==1,"off restores normal scrolling");
        BuiltInFeatures.on=true; s.scrollTo(55); check(c.avatarView.alpha<1,"toggle on works immediately");
        s.searchItem.open=true; s.scrollTo(180); check(c.avatarView.alpha==1,"search resets");
        s.searchItem.open=false; s.scrollTo(180); check(c.avatarView.alpha==0,"rebound settings card");
        c.profileBlock.attached=false; s.scrollTo(180); check(c.avatarView.alpha==1,"detach resets");
    }
}
""".replace("// MORPHS", morphs).replace("// UPDATE", update).replace("// SCROLL", scroll).replace("// POSITION", pos))
    subprocess.run([javac, str(probe)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "SettingsScrollProbe"], check=True)
