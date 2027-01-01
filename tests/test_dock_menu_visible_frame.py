"""Exercise production dock menu placement with IME and multi-window geometry."""
from pathlib import Path
import shutil
import subprocess
import re

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/appearance/FloatingDockView.java'


def test_menu_measurement_stays_inside_visible_window_and_uses_window_coordinates(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    method = java_block(SOURCE.read_text(), 'private boolean showTabMenu(')
    geometry = method[method.index('int[] position = new int[2]'):method.index('window.setContentView(scroll);')]
    show = re.search(r'window\.showAtLocation\([^;]+;', method).group(0)
    probe = '''class DockMenuViewport {
    static int dp(int d){return d;}
    static class FloatingDockConfig{static int num(String k){return 320;}}
    static class Gravity{static final int TOP=48,LEFT=3;}
    static class Rect{int left,top,right,bottom;int width(){return right-left;}int height(){return bottom-top;}}
    static class View {
        final int screenX,screenY,originX,originY,width,height;
        final Rect visible;
        View(Rect visible,int x,int y,int ox,int oy,int w,int h){this.visible=visible;screenX=x;screenY=y;originX=ox;originY=oy;width=w;height=h;}
        void getLocationOnScreen(int[] xy){xy[0]=screenX;xy[1]=screenY;}
        void getLocationInWindow(int[] xy){xy[0]=screenX-originX;xy[1]=screenY-originY;}
        void getWindowVisibleDisplayFrame(Rect r){r.left=visible.left;r.top=visible.top;r.right=visible.right;r.bottom=visible.bottom;}
        int getWidth(){return width;}int getHeight(){return height;}
        static class MeasureSpec{static final int EXACTLY=1,AT_MOST=2;
            static int makeMeasureSpec(int size,int mode){if(size<=0)throw new AssertionError("invalid measured size="+size);return size;}}
    }
    static class Scroll{int naturalHeight,measuredHeight,measuredWidth;Scroll(int h){naturalHeight=h;}
        void measure(int w,int h){measuredWidth=w;measuredHeight=Math.min(naturalHeight,h);}int getMeasuredHeight(){return measuredHeight;}}
    static class PopupWindow {int x,y;boolean shown;void showAtLocation(View anchor,int gravity,int x,int y){
        this.x=x+anchor.originX;this.y=y+anchor.originY;shown=true;}}
    PopupWindow window;int menuWidth,menuHeight;
    boolean place(View anchor,int desiredHeight){
        window=new PopupWindow();Scroll scroll=new Scroll(desiredHeight);
        GEOMETRY
        menuWidth=width;menuHeight=height;
        SHOW
        return true;
    }
    static Rect region(int l,int t,int r,int b){Rect x=new Rect();x.left=l;x.top=t;x.right=r;x.bottom=b;return x;}
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    void visible(View anchor,int desired){
        check(place(anchor,desired),"usable window refused menu");Rect b=anchor.visible;
        check(window.x>=b.left+12 && window.x+menuWidth<=b.right-12,"menu crosses horizontal visible bounds");
        check(window.y>=b.top+8 && window.y+menuHeight<=b.bottom-8,"menu crosses keyboard/vertical visible bounds");
        check(menuWidth>=48 && menuHeight>0 && menuHeight<=desired,"invalid scroll dimensions");
    }
    public static void main(String[] args){
        DockMenuViewport p=new DockMenuViewport();
        // A regular long-press must retain the existing placement.
        View normal=new View(region(0,32,400,800),160,720,0,0,80,50);
        p.visible(normal,200);check(p.menuWidth==320&&p.window.x==40&&p.window.y==512&&p.menuHeight==200,"ordinary layout changed");
        // Rotation/IME displaces the visible bottom above the anchor's old location.
        View ime=new View(region(0,24,650,260),280,465,0,0,80,50);
        p.visible(ime,1200);check(p.menuHeight==220&&p.window.y==32,"IME did not constrain ScrollView measurement");
        // Split-screen visible frame is in screen coordinates; PopupWindow offsets are in the app window.
        View split=new View(region(610,60,910,420),730,330,600,40,70,50);
        p.visible(split,200);check(p.window.x==622,"split window origin applied twice");
        // Neither side of the anchor fits a full row; overlay inside the frame rather than draw under system bars.
        p.visible(new View(region(10,12,310,88),130,24,10,12,48,48),200);
        check(!p.place(new View(region(0,24,350,68),160,40,0,0,50,48),200),"height smaller than one visible row accepted");
        check(!p.place(new View(region(0,24,20,350),0,100,0,0,15,48),200),"negative or unusably narrow measurement accepted");
        check(!p.place(new View(region(20,20,20,20),0,0,0,0,0,0),200),"empty transition viewport accepted");
    }
}'''.replace('GEOMETRY',geometry).replace('SHOW',show)
    path=tmp_path/'DockMenuViewport.java';path.write_text(probe)
    subprocess.run(['javac','-d',str(tmp_path),str(path)],check=True,timeout=30)
    subprocess.run(['java','-cp',str(tmp_path),'DockMenuViewport'],check=True,timeout=30)
