"""Collapsed search button owns its own Material header circle."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
BAR = (ROOT / 'org/telegram/ui/ActionBar/ActionBar.java').read_text()
DIALOGS = (ROOT / 'org/telegram/ui/DialogsActivity.java').read_text()
MENU = (ROOT / 'org/telegram/ui/ActionBar/ActionBarMenu.java').read_text()


def test_search_uses_normal_menu_circle_and_still_opens_fragment():
    assert 'titleSearchRight' not in BAR
    assert 'skipSearch' not in java_block(BAR, 'private int measuredMenuPillLeft(')
    assert 'measuredMenuPillLeft(width)' in java_block(BAR, 'private int dialogsTitleRight(')
    assert 'separateCx[separateCount] = cx;' in BAR
    assert 'drawSolidShape(canvas, cx - radius' in BAR
    assert 'searchPlateRight(right, getWidth() - edgeMargin + p)' in BAR
    assert 'searchItem = menu.addItem(0, R.drawable.outline_header_search).setIsSearchField(true, false);' in DIALOGS
    assert 'fragmentSearchFieldWatcher.toggleSearch(true)' in DIALOGS
    visibility = java_block(DIALOGS, 'private void checkUi_itemSearchVisibility(')
    assert 'FragmentFloatingButton.setAnimatedVisibility(searchItem, menuSearchFactor)' in visibility
    assert 'cornerButton.setEnabled(opacity > .5f)' in visibility
    assert 'setCollapsingTitleItem(searchItem, menuSearchFactor)' in visibility
    assert 'searchItem.setEnabled(left || menuSearchFactor > .5f)' in visibility
    assert 'searchItem.getIconView().setScaleType(ImageView.ScaleType.CENTER_INSIDE)' in DIALOGS
    assert 'if (isCollapsingTitleItem(view)) continue;' in MENU


def test_measured_title_geometry_and_search_transition(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = ''.join(java_block(BAR, method) for method in (
        'private int measuredMenuPillLeft(',
        'private int dialogsTitleRight(',
        'private int menuPillRadius(',
        'private int searchPlateRight(',
    )).replace('app.exteraless.appearance.ChatHeaderUiHelper', 'ChatHeaderUiHelper')
    collapse_source = ''.join(java_block(MENU, method) for method in (
        'public void setCollapsingTitleItem(',
        'boolean isCollapsingTitleItem(',
    ))
    fixture = '''
class DialogHeaderProbe {
    static final int VISIBLE=0, GONE=8, INVISIBLE=4, LAYOUT_DIRECTION_RTL=1;
    static double density=1;
    static int dp(int d){return (int)Math.ceil(d*density);}
    static class ChatHeaderUiHelper{
        static int getEdgeMargin(){return dp(21)/2;}
        static int getRightGap(){return dp(25)/2;}
    }
    static class MarginLayoutParams{int leftMargin=dp(2), rightMargin=dp(2), width=dp(48);}
    static class View{
        int visibility=VISIBLE, w=dp(48); float alpha=1, tx=0;
        MarginLayoutParams lp=new MarginLayoutParams();
        int getVisibility(){return visibility;} int getMeasuredWidth(){return lp.width;}
        void requestLayout() { w=lp.width; }
        float getTranslationX(){return tx;} float getAlpha(){return alpha;}
        MarginLayoutParams getLayoutParams(){return lp;}
    }
    static class ActionBarMenuItem extends View {
        boolean search, anchor;
        ActionBarMenuItem(boolean search){this.search=search;}
        boolean isSearchField(){return search;}
    }
    static class ActionBarPopupWindow {
        static boolean isReplacedAnchor(ActionBarMenuItem item){return item.anchor;}
    }
    static class Menu extends View{
        View[] views; int rtl; Menu(View...v){views=v;tx=dp(3)-ChatHeaderUiHelper.getEdgeMargin();}
        ActionBarMenuItem collapsingTitleItem; boolean separateButtons=true;
''' + collapse_source + '''

        int getChildCount(){return views.length;} View getChildAt(int i){return views[i];}
        int getLayoutDirection(){return rtl;} int getPaddingLeft(){return 0;}
        @Override int getMeasuredWidth(){int n=0;for(View v:views)if(v.visibility!=GONE)n+=v.getMeasuredWidth()+v.lp.leftMargin+v.lp.rightMargin;return n;}
    }
    Menu menu;
    float searchFactor; int titleEndInset=-1; boolean isSearchActive(){return searchFactor!=0f;}
    static void check(boolean b){if(!b)throw new AssertionError();}
''' + source + '''
    public static void main(String[] args) {
        for(double d:new double[]{1,1.25,1.5,2,2.625,3.5}){
            density=d;
            DialogHeaderProbe header=new DialogHeaderProbe();
            int width=dp(400), edge=ChatHeaderUiHelper.getEdgeMargin(), gap=ChatHeaderUiHelper.getRightGap();
            ActionBarMenuItem search=new ActionBarMenuItem(true);
            ActionBarMenuItem overflow=new ActionBarMenuItem(false);
            header.menu=new Menu(search);
            int titleRight=header.dialogsTitleRight(width);
            int circleLeft=width+Math.round(header.menu.tx)-header.menu.getMeasuredWidth()+search.lp.leftMargin+search.w/2-header.menuPillRadius(search.w);
            check(circleLeft-titleRight==gap);
            check(Math.abs((circleLeft+header.menuPillRadius(search.w)*2)-(width-edge))<=dp(1));
            search.visibility=GONE;
            check(header.dialogsTitleRight(width)==width-edge);
            search.visibility=VISIBLE; header.menu=new Menu(search,overflow);
            check(header.dialogsTitleRight(width)==titleRight-overflow.w-overflow.lp.leftMargin-overflow.lp.rightMargin);
            header.menu.rtl=LAYOUT_DIRECTION_RTL;
            check(header.dialogsTitleRight(width)==titleRight-overflow.w-overflow.lp.leftMargin-overflow.lp.rightMargin);
            header.menu=new Menu(search); search.alpha=0; search.anchor=true;
            check(header.dialogsTitleRight(width)==titleRight);
            search.anchor=false;
            check(header.dialogsTitleRight(width)==width-edge);
            search.alpha=1;
            check(header.searchPlateRight(titleRight,width-edge)==titleRight);
            search.visibility=GONE; header.searchFactor=.5f;
            int expanded=header.searchPlateRight(width-edge,width-edge);
            check(expanded>titleRight && expanded<width-edge);
            header.searchFactor=1f;
            check(header.searchPlateRight(width-edge,width-edge)==width-edge);
            search.visibility=VISIBLE; header.searchFactor=0f;
            check(header.searchPlateRight(header.dialogsTitleRight(width),width-edge)==titleRight);
            // Scroll the separate search row in and out. Its own slot and the title
            // pill must converge monotonically, also at the last animation frame.
            int previous=titleRight;
            for (int i=20; i>=0; i--) {
                float f=i/20f; search.alpha=f; search.visibility=f>0?VISIBLE:GONE;
                header.menu.setCollapsingTitleItem(search,f);
                int next=header.dialogsTitleRight(width);
                check(next>=previous-dp(1) && next-previous<=dp(6) && next<=width-edge);
                previous=next;
            }
            check(previous==width-edge);
            for (int i=0; i<=20; i++) {
                float f=i/20f; search.alpha=f; search.visibility=f>0?VISIBLE:GONE;
                header.menu.setCollapsingTitleItem(search,f);
                int next=header.dialogsTitleRight(width);
                check(next<=previous+dp(1) && previous-next<=dp(6) && next>=titleRight);
                previous=next;
            }
            check(previous==titleRight);
            header.menu=new Menu(search,overflow);
            previous=header.dialogsTitleRight(width);
            for (int i=20; i>=0; i--) {
                float f=i/20f; search.alpha=f; search.visibility=f>0?VISIBLE:GONE;
                header.menu.setCollapsingTitleItem(search,f);
                int next=header.dialogsTitleRight(width);
                check(next>=previous-dp(1) && next-previous<=dp(6));
                previous=next;
            }
            check(previous==titleRight);
        }
    }
}
'''
    path = tmp_path / 'DialogHeaderProbe.java'
    path.write_text(fixture)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'DialogHeaderProbe'], check=True)


def test_corner_circle_tracks_toolbar_on_rotation(tmp_path):
    if not shutil.which('java'):
        pytest.skip('JDK required')
    action_bar = java_block(DIALOGS, 'public ActionBar createActionBar(')
    measure = java_block(action_bar, 'protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)')
    # Exercise the actual measure override, including a reused button after rotation.
    source = '''
class CornerCircleProbe {
    static class FrameLayout {
        static class LayoutParams { int height, bottomMargin; }
    }
    static class Corner {
        Object parent;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams();
        Object getParent(){return parent;}
        FrameLayout.LayoutParams getLayoutParams(){return lp;}
    }
    static class BaseBar {
        int height, extra, calls;
        int getCurrentActionBarHeight(){return height;}
        int getExtraHeight(){return extra;}
        protected void onMeasure(int width, int height){calls++;}
    }
    static class DialogBar extends BaseBar {
        Corner cornerButton;
''' + measure + '''
    }
    static void check(boolean b){if(!b)throw new AssertionError();}
    static int dp(float d, float density){return (int)Math.ceil(d*density);}
    public static void main(String[] args) {
        for (float density:new float[]{1,1.25f,1.5f,2,2.625f,3.5f}) {
            DialogBar bar=new DialogBar();
            bar.cornerButton=new Corner();
            bar.cornerButton.parent=bar;
            bar.cornerButton.lp.height=dp(46,density);
            for(int status:new int[]{0,dp(24,density),dp(48,density)}) {
                for(int orientation:new int[]{56,48,58,48,56}) {
                    bar.height=dp(orientation,density);
                    for(int extra:new int[]{0,dp(12,density)}) {
                        bar.extra=extra;
                        bar.onMeasure(1000,1000);
                        int size=bar.cornerButton.lp.height;
                        int barBottom=status+bar.height+extra;
                        int top=barBottom-size-bar.cornerButton.lp.bottomMargin;
                        int menuTop=barBottom-extra-(bar.height+size)/2;
                        check(top==menuTop && top>=status && top+size<=barBottom-extra);
                    }
                }
            }
            check(bar.calls==30);
            bar.cornerButton.parent=new Object();
            bar.cornerButton.lp.bottomMargin=123;
            bar.onMeasure(1000,1000);
            check(bar.cornerButton.lp.bottomMargin==123 && bar.calls==31);
            bar.cornerButton=null;
            bar.onMeasure(1000,1000);
            check(bar.calls==32);
        }
    }
}
'''
    probe = tmp_path / 'CornerCircleProbe.java'
    probe.write_text(source)
    subprocess.run(['java', str(probe)], check=True, timeout=30)
