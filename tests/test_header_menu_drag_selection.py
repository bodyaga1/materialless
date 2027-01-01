"""Exercise the two real opener gesture paths against fake Android geometry and listeners."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
BAR = (JAVA / 'org/telegram/ui/ActionBar/ActionBarMenuItem.java').read_text()
OPTIONS = (JAVA / 'org/telegram/ui/Components/ItemOptions.java').read_text()
SELECTOR = (JAVA / 'org/telegram/ui/ActionBar/MenuDragSelection.java').read_text()


def test_real_header_entries_and_native_listener_routes():
    profile = (JAVA / 'org/telegram/ui/ProfileActivity.java').read_text()
    dialogs = (JAVA / 'org/telegram/ui/DialogsActivity.java').read_text()
    for tag in ('give_badge', 'pin_profile_gift_shortcut', 'profile_studio'):
        assert f'otherItem.addSubItem({tag},' in profile
    assert 'otherItem.addSubItem(select_all,' in dialogs
    assert 'optionsItem.setOnLongClickListener' in dialogs and 'showItemOptions();' in dialogs
    release = java_block(BAR, 'public boolean onTouchEvent(MotionEvent event)')
    assert 'selected.performClick()' in release and 'delegate.onItemClick' not in release
    assert 'parentMenu.onItemClick' not in release
    assert 'processedPopupClick' in release
    assert 'tag >=' not in BAR and '>= 3000' not in java_block(BAR, 'private void selectMenuViewUnder(')
    assert 'installHoverReleaseListener();' in java_block(OPTIONS, 'public ItemOptions show()')
    listener = java_block(OPTIONS, 'private void installHoverReleaseListener()')
    assert listener.index('self.clearHoverListener();', listener.index('if (action == MotionEvent.ACTION_UP')) < listener.index('selected.performClick()')


def test_real_actionbar_and_item_options_drag_sequence(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    selector = java_block(SELECTOR, 'public final class MenuDragSelection').replace('public final class MenuDragSelection', 'static final class MenuDragSelection', 1)
    # The containing class closes at column zero, unlike methods belonging to it.
    methods = '\n'.join(java_block(BAR, signature) for signature in (
        'public boolean onTouchEvent(MotionEvent event)', 'private void cancelButtonTouch(',
        'private boolean movedPastTouchSlop(', 'private void cancelShowMenuByLongPress()',
        'private boolean isInside(', 'private void selectMenuViewUnder(', 'public void toggleSubMenuFromLongPress(View topView)'))
    opts = '\n'.join(java_block(OPTIONS, signature) for signature in (
        'private void installHoverReleaseListener()', 'private void clearHoverListener()'))
    probe = tmp_path / 'MenuProbe.java'
    probe.write_text('''
import java.util.*;
import java.lang.ref.WeakReference;
public class MenuProbe {
    static class Rect {int left,top,right,bottom;}
    static class MotionEvent {
        static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5;
        int action,pointers=1; float x,y;
        MotionEvent(int a,float x,float y){action=a;this.x=x;this.y=y;}
        public static MotionEvent obtain(MotionEvent e){return new MotionEvent(e.action,e.x,e.y);}
        int getActionMasked(){return action;} int getPointerCount(){return pointers;}
        float getX(){return x;} float getY(){return y;} float getRawX(){return x;} float getRawY(){return y;}
        void setAction(int a){action=a;} void recycle(){}
    }
    static class ViewConfiguration {
        static ViewConfiguration get(Object context){return new ViewConfiguration();}
        static int getLongPressTimeout(){return 500;}
        int getScaledTouchSlop(){return 4;}
    }
    static class HapticFeedbackConstants {static final int LONG_PRESS=0;}
    static class AndroidUtilities {
        static Runnable pending;
        static void runOnUIThread(Runnable r,int ms){pending=r;}
        static void cancelRunOnUIThread(Runnable r){if(pending==r)pending=null;}
        static void fire(){Runnable r=pending;pending=null;if(r!=null)r.run();}
    }
    static class View {
        interface OnTouchListener {boolean onTouch(View v,MotionEvent event);}
        interface OnClickListener {void onClick(View v);}
        ViewGroup parent;
        OnTouchListener touch;
        OnClickListener click;
        int left,top,width,height,clicks,cancels,clippedTop; Object tag;
        float alpha=1; boolean visible=true,enabled=true,pressed,selected;
        View(int l,int t,int w,int h){left=l;top=t;width=w;height=h;}
        ViewGroup getParent(){return parent;}
        Object getContext(){return null;}
        void requestDisallowInterceptTouchEvent(boolean b){}
        boolean isShown(){return visible && (parent==null||parent.isShown());}
        boolean isEnabled(){return enabled;} float getAlpha(){return alpha;}
        boolean getLocalVisibleRect(Rect r){r.left=0;r.top=clippedTop;r.right=width;r.bottom=height;return height>clippedTop;}
        void getLocationOnScreen(int[] loc){loc[0]=left+(pressed?3:0);loc[1]=top+(pressed?2:0);if(parent!=null){int[] p=new int[2];parent.getLocationOnScreen(p);loc[0]+=p[0];loc[1]+=p[1];}}
        float getX(){return left;}float getY(){return top;}int getScrollX(){return 0;}int getScrollY(){return 0;}
        int getHeight(){return height;} int getWidth(){return width;}
        void drawableHotspotChanged(float x,float y){} void setPressed(boolean p){pressed=p;} boolean isPressed(){return pressed;}
        boolean isClickable(){return click!=null;} boolean hasOnClickListeners(){return click!=null;}
        void setOnTouchListener(OnTouchListener l){touch=l;}
        void cancelLongPress(){cancels++;}
        boolean performClick(){if(click==null)return false;clicks++;click.onClick(this);return true;}
        boolean onTouchEvent(MotionEvent e){if(e.action==MotionEvent.ACTION_UP)performClick();if(e.action==MotionEvent.ACTION_CANCEL)cancels++;return true;}
        boolean performHapticFeedback(int f){return true;}
    }
    static class ViewGroup extends View {
        final ArrayList<View> children=new ArrayList<>();
        ViewGroup(int l,int t,int w,int h){super(l,t,w,h);}
        void add(View v){v.parent=this;children.add(v);}
        int getChildCount(){return children.size();}View getChildAt(int i){return children.get(i);}
    }
    static class PopupSwipeBackLayout extends ViewGroup {
        float transitionProgress;
        PopupSwipeBackLayout(){super(0,0,500,500);}
    }
    static class ActionBarPopupWindow {
        boolean showing;
        boolean isShowing(){return showing;}
        void dismiss(){showing=false;}
        static class ActionBarPopupWindowLayout extends ViewGroup {
            boolean revealed=true;
            ActionBarPopupWindowLayout(){super(100,50,300,450);}
            boolean acceptsGestureAt(float x,float y){return revealed;}
            static boolean isMenuSpacer(View v){return v instanceof Gap;}
        }
        static class Gap extends View {Gap(int t){super(0,t,300,8);}}
    }
    static class SimpleActionBarMenuOverlay {
        boolean opened,revealed=true;
        boolean isOpened(){return opened;}
        boolean acceptsGestureAt(float x,float y){return revealed;}
    }
    static class ParentMenu {boolean searchFieldVisible(){return false;}}
''' + selector + '''
    static class Bar extends View {
        ParentMenu parentMenu;
        boolean showSubmenuByMove=true,longClickEnabled=true,overlayMode,processedPopupClick;
        boolean subMenuOpenedByGesture,subMenuDragged,subMenuGestureCancelled;
        float menuDownX,menuDownY;
        Runnable showMenuRunnable;
        MenuDragSelection menuDragSelection=new MenuDragSelection();
        SimpleActionBarMenuOverlay overlay=new SimpleActionBarMenuOverlay();
        ActionBarPopupWindow popupWindow=new ActionBarPopupWindow();
        ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout=new ActionBarPopupWindow.ActionBarPopupWindowLayout();
        Bar(){super(0,0,48,48);click=v->toggleSubMenu();}
        boolean isSearchField(){return false;} boolean hasSubMenu(){return true;}
        Object getSubMenuOverlayHost(){return overlayMode?overlay:null;}
        SimpleActionBarMenuOverlay getShownSubMenuOverlay(){return overlayMode?overlay:null;}
        void toggleSubMenu(){if(overlayMode)overlay.opened=!overlay.opened;else popupWindow.showing=!popupWindow.showing;processedPopupClick=false;}
        void toggleSubMenu(View top,View from){toggleSubMenu();}
        boolean isSubMenuShowing(){return overlayMode?overlay.opened:popupWindow.showing;}
''' + methods + '''
        void event(int a,int x,int y){onTouchEvent(new MotionEvent(a,x,y));}
        void hold(){event(0,24,24);AndroidUtilities.fire();}
    }
    static class ItemOptions {
        View scrimView=new View(0,0,48,48); ViewGroup layout;
        ActionBarPopupWindow actionBarPopupWindow=new ActionBarPopupWindow();
        View.OnTouchListener hoverReleaseListener;
        MenuDragSelection hoverSelection=new MenuDragSelection();
        boolean hoverMoved,hoverCancelled;
''' + opts + '''
        void event(int a,int x,int y){if(scrimView.touch!=null)scrimView.touch.onTouch(scrimView,new MotionEvent(a,x,y));}
    }
    static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    static View row(int top){View v=new View(0,top,300,48);v.click=ignored->{};return v;}
    public static void main(String[] args) {
        for(boolean overlayMode : new boolean[]{true,false}) {
            Bar bar=new Bar();bar.overlayMode=overlayMode;
            View first=row(0), badge=row(48), gifts=row(96), studio=row(144), nested=row(192), disabled=row(240), clipped=row(288);
            first.tag=12;badge.tag=9501;gifts.tag=9502;studio.tag=9505;
            disabled.enabled=false; clipped.clippedTop=25;
            var gap=new ActionBarPopupWindow.Gap(336);gap.click=v->{};
            for(View v:new View[]{first,badge,gifts,studio,nested,disabled,clipped,gap})bar.popupLayout.add(v);
            // High-ID extension rows have the same direct listener route as the low-ID native row.
            for(View v:new View[]{badge,gifts,studio}) {
                bar.hold();bar.event(2,120,50+v.top+18);check(v.pressed,"action highlighted");
                // A custom callback may keep the menu open (e.g. nested page/checkbox).
                bar.event(1,120,50+v.top+18);check(v.clicks==1&&!v.pressed&&bar.clicks==0,"once, no opener click");
                check(overlayMode?bar.overlay.opened:bar.popupWindow.showing,"listener controls closure");bar.toggleSubMenu();
            }
            bar.hold();bar.event(2,120,63);bar.event(1,120,50+96+18);
            check(first.clicks==0&&gifts.clicks==2,"release position respected");bar.toggleSubMenu();
            bar.hold();bar.event(2,120,50+192+18);bar.event(3,120,50+192+18);
            check(nested.clicks==0&&!nested.pressed,"cancel clears");bar.toggleSubMenu();
            // A nested submenu row uses its own listener and must keep the menu open.
            boolean[] nestedOpened={false};nested.click=v->nestedOpened[0]=true;
            bar.hold();bar.event(2,120,50+192+18);bar.event(1,120,50+192+18);
            check(nestedOpened[0]&&nested.clicks==1&&(overlayMode?bar.overlay.opened:bar.popupWindow.showing),"nested navigation remains open");bar.toggleSubMenu();
            bar.hold();bar.processedPopupClick=true;bar.event(2,120,50+48+18);bar.event(1,120,50+48+18);
            check(badge.clicks==1&&!badge.pressed,"a menu already consumed cannot click twice");
            if(overlayMode?bar.overlay.opened:bar.popupWindow.showing)bar.toggleSubMenu();
            bar.hold();bar.event(2,120,50+48+18);bar.event(2,120,50+240+18);
            check(!badge.pressed&&!disabled.pressed,"disabled clears previous selection");bar.event(1,120,50+240+18);check(disabled.clicks==0,"disabled never activates");
            if(overlayMode?bar.overlay.opened:bar.popupWindow.showing)bar.toggleSubMenu();
            bar.hold();bar.event(2,120,50+288+4);check(!clipped.pressed,"scrolled clipped part");bar.event(1,120,50+336+3);check(gap.clicks==0,"spacer");
            if(overlayMode?bar.overlay.opened:bar.popupWindow.showing)bar.toggleSubMenu();
            bar.hold();bar.event(2,120,50+48+18);var secondFinger=new MotionEvent(MotionEvent.ACTION_POINTER_DOWN,120,110);secondFinger.pointers=2;
            bar.onTouchEvent(secondFinger);bar.event(1,120,110);check(badge.clicks==1&&!badge.pressed,"second finger cancels");
            if(overlayMode?bar.overlay.opened:bar.popupWindow.showing)bar.toggleSubMenu();
            bar.hold();bar.event(1,24,24);check(first.clicks==0&&bar.clicks==0,"hold without drag must not choose");
            if(overlayMode?bar.overlay.opened:bar.popupWindow.showing)bar.toggleSubMenu();
            bar.hold();bar.popupLayout.revealed=false;bar.overlay.revealed=false;bar.event(2,120,65);bar.event(1,120,65);check(first.clicks==0,"morph-hidden row not selectable");
        }
        // The voice popup includes a native slider and opens through View's custom long-click listener,
        // not showMenuRunnable. Keep the same touch alive and pulse when the target row changes.
        Bar voice=new Bar();voice.longClickEnabled=false;voice.showSubmenuByMove=false;
        View slow=row(0), fast=row(48);
        slow.click=v->voice.popupWindow.dismiss();fast.click=v->voice.popupWindow.dismiss();
        voice.popupLayout.add(slow);voice.popupLayout.add(fast);
        int[] haptic={0};voice.menuDragSelection.setOnTargetChanged(()->haptic[0]++);
        voice.event(0,24,24);voice.setPressed(true);
        voice.toggleSubMenuFromLongPress(new View(0,0,180,48));
        check(voice.isSubMenuShowing(),"custom anchored speed menu shown");
        voice.event(2,120,64);voice.event(2,130,67);
        check(slow.pressed&&haptic[0]==1,"one pulse until different row");
        voice.event(2,120,114);
        check(!slow.pressed&&fast.pressed&&haptic[0]==2,"second pulse only for target change");
        voice.event(1,120,114);
        check(fast.clicks==1&&slow.clicks==0&&voice.clicks==0&&!voice.isSubMenuShowing(),"release chooses only target and dismisses");
        check(haptic[0]==2,"no duplicate pulse on release");

        // Holding then releasing without a drag keeps the menu for an ordinary tap.
        voice.event(0,24,24);voice.setPressed(true);
        voice.toggleSubMenuFromLongPress(new View(0,0,180,48));voice.event(1,24,24);
        check(voice.isSubMenuShowing()&&voice.clicks==0,"hold-release leaves menu for tap");
        slow.performClick();check(slow.clicks==1&&!voice.isSubMenuShowing(),"direct tap still works");

        voice.event(0,24,24);voice.setPressed(true);
        voice.toggleSubMenuFromLongPress(new View(0,0,180,48));voice.event(2,120,64);voice.event(3,120,64);
        check(slow.clicks==1&&!slow.pressed,"cancel clears dragged speed without committing");
        voice.popupWindow.dismiss();
        voice.event(0,24,24);voice.setPressed(true);
        voice.toggleSubMenuFromLongPress(new View(0,0,180,48));voice.event(2,120,114);
        MotionEvent extra=new MotionEvent(MotionEvent.ACTION_POINTER_DOWN,120,114);
        extra.pointers=2;voice.onTouchEvent(extra);voice.event(1,120,114);
        check(fast.clicks==1&&!fast.pressed,"additional pointer cancels drag");
        voice.popupWindow.dismiss();
        // Accessibility long-click has no screen pointer. It opens the same popup but does not arm a drag.
        voice.setPressed(false);voice.toggleSubMenuFromLongPress(new View(0,0,180,48));
        check(voice.isSubMenuShowing()&&!voice.subMenuOpenedByGesture&&!voice.subMenuDragged,"accessibility opens without drag state");
        fast.performClick();check(fast.clicks==2&&!voice.isSubMenuShowing(),"accessibility/tap selection can commit directly");
        var io=new ItemOptions();io.actionBarPopupWindow.showing=true;
        var popup=new ActionBarPopupWindow.ActionBarPopupWindowLayout();io.layout=popup;
        var direct=row(0);var group=new ViewGroup(0,48,300,48);var icon=new View(200,0,40,48);icon.click=v->{};group.add(icon);popup.add(direct);popup.add(group);
        // ItemOptions uses the same selector; the actual nested button callback opens a new menu on release.
        View.OnTouchListener next=(v,e)->true;
        icon.click=v->{check(io.scrimView.touch==null,"old hover listener detached before callback");io.scrimView.setOnTouchListener(next);};
        io.installHoverReleaseListener();io.event(2,120,55);io.event(2,310,110);check(!direct.pressed&&icon.pressed,"nested button hover");
        io.event(1,310,110);check(icon.clicks==1&&io.scrimView.touch==next&&!icon.pressed,"nested callback once; new listener retained");
        io.installHoverReleaseListener();io.event(2,120,55);io.event(3,120,55);check(direct.clicks==0&&!direct.pressed,"ItemOptions cancel");
        io.installHoverReleaseListener();io.event(1,120,55);check(direct.clicks==0,"no drag no click");
        io.installHoverReleaseListener();io.event(2,120,55);io.event(MotionEvent.ACTION_POINTER_DOWN,120,55);io.event(1,120,55);check(direct.clicks==0&&!direct.pressed,"ItemOptions multi-finger cancel");
        popup.revealed=false;io.installHoverReleaseListener();io.event(2,120,55);io.event(1,120,55);check(direct.clicks==0,"ItemOptions ignores hidden morph rows");popup.revealed=true;
        io.installHoverReleaseListener();io.event(0,24,24);check(io.scrimView.touch==null,"tap opener left alone");
    }
}
''')
    subprocess.run(['javac', str(probe)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'MenuProbe'], check=True, timeout=30)
