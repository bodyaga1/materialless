"""Exercise the production drag state machine with fake view geometry."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/appearance/FloatingDockView.java'


def test_drag_pressed_rows_use_stable_layout_bounds(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source = SOURCE.read_text()
    gesture = java_block(source, 'private final class DockMenuGesture')
    # Account height is special, but all actionable rows get the same animator.
    assert 'if (MaterialMotion.enabled()) ScaleStateListAnimator.apply(row, .035f, 1.15f);' in source
    assert 'row.setMinimumHeight(dp(54));\n            }' in source
    probe = tmp_path / 'DockDragProbe.java'
    probe.write_text('public class DockDragProbe {\n' + gesture + '''
        static class Rect {
            int l,t,r,b;
            void set(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}
            boolean contains(int x,int y){return x>=l && x<r && y>=t && y<b;}
        }
        static class ViewParent { void requestDisallowInterceptTouchEvent(boolean b){} }
        static class View {
            int x,y,top, bottom, clicks; boolean pressed, clickable=true;
            View(int x,int y,int top,int bottom){this.x=x;this.y=y;this.top=top;this.bottom=bottom;}
            void getLocationOnScreen(int[] a){a[0]=x+(pressed?4:0);a[1]=y+(pressed?2:0);}
            int getWidth(){return 100;} int getHeight(){return bottom-top;}
            int getLeft(){return 0;} int getRight(){return 100;}
            int getTop(){return top;} int getBottom(){return bottom;}
            boolean isClickable(){return clickable;} void setPressed(boolean b){pressed=b;}
            void cancelLongPress(){} ViewParent getParent(){return null;}
            void performClick(){clicks++;}
        }
        static class LinearLayout extends View {
            View[] children;
            LinearLayout(View... children){super(10,20,0,120);this.children=children;}
            int getChildCount(){return children.length;} View getChildAt(int i){return children[i];}
        }
        static class ScrollView extends View {
            ScrollView(){super(10,20,0,120);}
            ScrollView animate(){return this;} void cancel(){} void setAlpha(float f){}
            void setScaleY(float f){} void setTranslationY(float f){}
        }
        static class SpringAnimation {void cancel(){}}
        static class PopupWindow {boolean focused;void setFocusable(boolean b){focused=b;}void update(){}}
        static class MotionEvent {
            static final int ACTION_CANCEL=3,ACTION_UP=1,ACTION_MOVE=2;
            int action,count;float x,y;
            MotionEvent(int a,float x,float y,int count){action=a;this.x=x;this.y=y;this.count=count;}
            int getActionMasked(){return action;}int getPointerCount(){return count;}
            float getRawX(){return x;}float getRawY(){return y;}
        }
        DockMenuGesture current; int haptics, dismisses;
        void haptic(View v){haptics++;}
        void dismissPopup(){dismisses++;current.finish();}
        void check(boolean b){if(!b)throw new AssertionError();}
        void run(){
            View anchor=new View(10,160,0,40), heading=new View(10,20,0,20);
            View first=new View(10,40,20,60), divider=new View(10,80,60,64), second=new View(10,84,64,104);
            divider.clickable=false;
            LinearLayout rows=new LinearLayout(heading,first,divider,second);
            current=new DockMenuGesture(new PopupWindow(),anchor,new ScrollView(),rows);
            current.handle(new MotionEvent(2,11,41,1)); check(first.pressed && haptics==1);
            // Same finger near the edge stays on the pressed row as it visually shrinks.
            current.handle(new MotionEvent(2,11,41,1)); check(first.pressed && haptics==1);
            current.handle(new MotionEvent(2,11,81,1)); check(!first.pressed && !second.pressed);
            current.handle(new MotionEvent(2,11,85,1)); check(second.pressed && haptics==2);
            current.handle(new MotionEvent(1,11,85,1)); check(!second.pressed && second.clicks==1 && first.clicks==0);
            current=new DockMenuGesture(new PopupWindow(),anchor,new ScrollView(),rows);
            current.handle(new MotionEvent(2,11,41,1)); current.handle(new MotionEvent(3,11,41,1));
            check(!first.pressed && first.clicks==0 && dismisses==1);
            current=new DockMenuGesture(new PopupWindow(),anchor,new ScrollView(),rows);
            current.handle(new MotionEvent(2,11,41,1)); current.handle(new MotionEvent(2,11,41,2));
            check(!first.pressed && first.clicks==0 && dismisses==2);
            current=new DockMenuGesture(new PopupWindow(),anchor,new ScrollView(),rows);
            current.handle(new MotionEvent(1,30,170,1)); check(current.window.focused && dismisses==2);
        }
        public static void main(String[] args){new DockDragProbe().run();}
    }''')
    subprocess.run([javac, '-d', str(tmp_path), str(probe)], check=True, timeout=30)
    subprocess.run([java, '-cp', str(tmp_path), 'DockDragProbe'], check=True, timeout=30)
