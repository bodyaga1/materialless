"""Saved chat's native actions retain exactly the same right edge as search closes."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
BAR = (ROOT / "ActionBar/ActionBar.java").read_text()
ITEM = (ROOT / "ActionBar/ActionBarMenuItem.java").read_text()


def test_closing_search_uses_actual_action_bounds_before_field_disappears():
    layout = java_block(BAR, "protected void onLayout(boolean changed, int left, int top, int right, int bottom)")
    assert "alignChatMenuToEdge && separateGlassButtons && !isSearchFieldVisible" in layout
    assert "menu.searchFieldVisible() && !isMenuOffsetSuppressed" in layout
    assert "menu.translateXItems(edgeOffset - searchOffset)" in layout
    assert "menu.setTranslationX(edgeOffset)" in layout
    callback = java_block(BAR, "public void onSearchFieldVisibilityChanged(boolean visible)")
    assert "if (!alignChatMenuToEdge || visible)" in callback
    assert "setSearchFactor" in BAR
    toggle = java_block(ITEM, "public boolean toggleSearch(boolean openKeyboard)")
    # This is the real close path from the Search item, not a second fake UI.
    assert "searchContainer.setTag(null);" in toggle
    assert "listener.onSearchCollapse();" in toggle
    assert "searchContainer.setVisibility(View.GONE);" in toggle
    assert "parentMenu.requestLayout();" in toggle
    assert "searchContainerAnimator.start();" in toggle
    assert "setTransitionOffset" in ITEM


def test_exact_rendered_edge_through_close_measure_changes(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    right = java_block(BAR, "private int getUnshiftedMenuPillRight()")
    offset = java_block(BAR, "private int getMenuPillEdgeOffset(")
    radius = java_block(BAR, "private int menuPillRadius(")
    offset = offset.replace("app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin()", "edge")
    layout = java_block(BAR, "if (alignChatMenuToEdge && separateGlassButtons && !isSearchFieldVisible)", after="protected void onLayout(boolean changed, int left, int top, int right, int bottom)")
    layout = layout.replace("app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin()", "edge")
    source = tmp_path / "SavedSearchAnchorProbe.java"
    source.write_text("""
import java.util.*;
class SavedSearchAnchorProbe {
    static final int VISIBLE=0, GONE=8;
    static double density;
    static int dp(int d){return (int)Math.ceil(d*density);}
    static int edge, width;
    int getMeasuredWidth(){return width;}
    boolean alignChatMenuToEdge=true, separateGlassButtons=true, isSearchFieldVisible=false, isMenuOffsetSuppressed=false;
    static class View {}
    static class ActionBarMenuItem extends View {
        int l,w,v; float offset;
        ActionBarMenuItem(int l,int w,int v){this.l=l; this.w=w; this.v=v;}
        int getLeft(){return l;} int getWidth(){return w;} int getVisibility(){return v;}
        float getX(){return l+offset;}
    }
    static class Menu {
        boolean search;
        float tx;
        ArrayList<View> children=new ArrayList<>();
        int getChildCount(){return children.size();}
        View getChildAt(int i){return children.get(i);}
        boolean searchFieldVisible(){return search;}
        void setTranslationX(float x){tx=x;}
        void translateXItems(float x){for (View v:children) if(v instanceof ActionBarMenuItem i)i.offset=x;}
    }
    Menu menu=new Menu();
""" + right + offset + radius + """
    void align(int menuLeft) {""" + layout + """}
    static void check(boolean b){if(!b)throw new AssertionError();}
    int renderedRight(int menuLeft) {
        int r=Integer.MIN_VALUE;
        for(View v:menu.children) {
            if(v instanceof ActionBarMenuItem i && i.v==VISIBLE && i.w>0) {
                r=Math.max(r,Math.round(menuLeft+menu.tx+i.getX()+i.w/2f)+menuPillRadius(i.w));
            }
        }
        return r;
    }
    public static void main(String[] args) {
        for(double d : new double[]{.75,1,1.1,1.25,2,2.625,4}) {
            density=d;
            for(int e : new int[]{dp(21)/2,dp(16),dp(4)}) {
                edge=e;
                for(int w : new int[]{240,360,600,1080}) {
                    width=dp(w);
                    for(int n=1;n<=3;n++) for(boolean rtl:new boolean[]{false,true}) {
                        SavedSearchAnchorProbe p=new SavedSearchAnchorProbe();
                        final int slot=dp(48)+2*dp(2), rowWidth=n*slot;
                        p.menu.search=true;
                        p.menu.tx=dp(3)-edge;
                        for(int i=0;i<n;i++) {
                            int position=rtl?n-1-i:i;
                            p.menu.children.add(new ActionBarMenuItem(dp(2)+position*slot+(rtl?0:width-dp(66)), dp(48), VISIBLE));
                        }
                        // Zero-width collapsed more menu and previously measured GONE action.
                        p.menu.children.add(new ActionBarMenuItem(width+9,0,VISIBLE));
                        p.menu.children.add(new ActionBarMenuItem(width+30,dp(48),GONE));
                        p.menu.children.add(new View());
                        p.menu.translateXItems(-dp(48)*n);
                        int left=dp(66);
                        p.align(left);
                        check(p.renderedRight(left)==width-edge);
                        check(p.menu.tx==dp(3)-edge);
                        // Search container is removed and the real actions return to wrap-content.
                        p.menu.search=false;
                        p.menu.translateXItems(0);
                        for(int i=0;i<n;i++) {
                            ActionBarMenuItem item=(ActionBarMenuItem)p.menu.children.get(i);
                            item.l=dp(2)+(rtl?n-1-i:i)*slot;
                        }
                        left=width-rowWidth;
                        p.align(left);
                        check(p.renderedRight(left)==width-edge);
                        // A repeated layout or the end of the animation cannot drift.
                        float tx=p.menu.tx;
                        p.align(left);
                        check(p.menu.tx==tx && p.renderedRight(left)==width-edge);
                    }
                }
            }
        }
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(source)],check=True)
    subprocess.run([java,"-cp",str(tmp_path),"SavedSearchAnchorProbe"],check=True)
