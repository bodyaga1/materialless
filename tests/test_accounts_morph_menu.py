"""Actual layout and held-pointer routing for the Settings account chooser."""
from pathlib import Path
import subprocess
import shutil
import pytest
from java_source import java_block
from test_beta8_ui_motion import JAVA, run

BASE = JAVA / 'app/exteraless/settingslist'
MENU = (BASE / 'AccountsMorphMenu.java').read_text()


def test_window_geometry_keeps_button_header_and_fits_insets(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source = tmp_path / 'AccountsGeometryProbe.java'
    source.write_text(r'''
package app.exteraless.settingslist;
public class AccountsGeometryProbe {
    static void yes(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args) {
        for(int w:new int[]{280,320,390,720}) for(int ax:new int[]{8,w/2-70,w-148}) {
            var a=AccountsMenuGeometry.fit(ax,290,140,52,0,24,w,780,232,157,56);
            yes(a!=null && a.down && a.top==290 && a.headerOffset==0);
            yes(a.left<=ax && a.left+a.width>=ax+140 && a.left>=0 && a.left+a.width<=w);
            yes(a.rowsHeight==157 && a.top+a.height<=780);
            var b=AccountsMenuGeometry.fit(ax,650,140,52,0,24,w,720,232,493,56);
            yes(b!=null && !b.down && b.top+b.headerOffset==650 && b.top+b.height==702);
            var scroll=AccountsMenuGeometry.fit(ax,230,140,52,0,24,w,560,232,493,56);
            yes(scroll!=null && scroll.down && scroll.rowsHeight==278 && scroll.top+scroll.height==560);
        }
        yes(AccountsMenuGeometry.fit(10,4,150,52,0,24,280,600,232,157,56)==null);
        yes(AccountsMenuGeometry.fit(10,90,150,52,0,65,280,150,232,157,56)==null);
        yes(AccountsMenuGeometry.lerp(10,100,0)==10 && AccountsMenuGeometry.lerp(10,100,1)==100);
        // A 4dp-seam row sits 16dp inside the card. Reserve the full
        // 48/52dp buttons first; the menu adapts to the remaining width.
        for(int w:new int[]{280,320,390,720}) for(int side:new int[]{48,52}) {
            for(int inset:new int[]{12,16,24}) {
                int sourceL=inset+side+4, sourceR=w-inset-side-4;
                float leftCenter=sourceL-4-side/2f, rightCenter=sourceR+4+side/2f;
                var left=AccountsMenuGeometry.side(leftCenter,side,5,sourceL,7,true);
                var right=AccountsMenuGeometry.side(rightCenter,side,w-5,sourceR,7,false);
                var target=AccountsMenuGeometry.fit(sourceL,290,sourceR-sourceL,52,
                        left.menuLimit(),24,right.menuLimit(),780,232,157,56);
                yes(target!=null && left.center()<leftCenter && right.center()>rightCenter);
                for (int i=0;i<=100;i++) {
                    float t=i/100f;
                    float lc=AccountsMenuGeometry.lerp(leftCenter,left.center(),t);
                    float rc=AccountsMenuGeometry.lerp(rightCenter,right.center(),t);
                    float ml=AccountsMenuGeometry.lerp(sourceL,target.left,t);
                    float mr=AccountsMenuGeometry.lerp(sourceR,target.left+target.width,t);
                    yes(lc+side*.5f<=ml+.01f && rc-side*.5f>=mr-.01f);
                    yes(lc-side*.5f>=5 && rc+side*.5f<=w-5);
                }
            }
        }
        // Both directions use the same reveal, and the glyphs have faded out
        // before the clipping edge intersects them on the return trip.
        yes(AccountsMenuGeometry.rowReveal(49,50,100,8)==0f);
        yes(AccountsMenuGeometry.rowReveal(50,50,100,8)==0f);
        yes(AccountsMenuGeometry.rowReveal(54,50,100,8)==.5f);
        yes(AccountsMenuGeometry.rowReveal(58,50,100,8)==1f);
        yes(AccountsMenuGeometry.rowReveal(-54,-50,0,8)==0f);
        yes(AccountsMenuGeometry.rowReveal(-46,-50,0,8)==.5f);
        yes(AccountsMenuGeometry.rowReveal(-42,-50,0,8)==1f);
        yes(AccountsMenuGeometry.rowReveal(100,100,100,8)==1f);
        for(int i=1;i<=100;i++)yes(AccountsMenuGeometry.lerp(10,100,i/100f)>AccountsMenuGeometry.lerp(10,100,(i-1)/100f));
    }
}
''')
    subprocess.run([javac,'-d',str(tmp_path),str(BASE/'AccountsMenuGeometry.java'),str(source)], check=True)
    subprocess.run([java,'-cp',str(tmp_path),'app.exteraless.settingslist.AccountsGeometryProbe'], check=True)


def test_native_long_press_routes_one_pointer_until_release(tmp_path):
    bind = java_block(MENU, 'public static void bind(')
    code = r'''
import java.util.function.Supplier;
class AccountsPointerProbe {
 static class Parent { boolean disallow;void requestDisallowInterceptTouchEvent(boolean b){disallow=b;} }
 static class View {
  interface OnTouchListener {boolean onTouch(View v,MotionEvent e);}
  interface OnLongClickListener {boolean onLongClick(View v);}
  interface OnClickListener {void onClick(View v);}
  OnTouchListener touch; OnLongClickListener hold; OnClickListener click;
  Parent parent=new Parent(); boolean pressed;int cancelled;
  Parent getParent(){return parent;}void setPressed(boolean p){pressed=p;}
  void cancelLongPress(){cancelled++;}void setOnTouchListener(OnTouchListener l){touch=l;}
  void setOnLongClickListener(OnLongClickListener l){hold=l;}void setOnClickListener(OnClickListener l){click=l;}
 }
 static class MotionEvent {
  static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5;
  final int action,pointer; final float x,y;
  MotionEvent(int a,int p,float x,float y){action=a;pointer=p;this.x=x;this.y=y;}
  int getActionMasked(){return action;}int getPointerId(int i){return pointer;}
  int findPointerIndex(int id){return id==pointer?0:-1;}
  float getRawX(){return x;}float getRawY(){return y;}float getX(int index){return x;}float getY(int index){return y;}
  float getX(){return x;}float getY(){return y;}
 }
 static class AccountsMorphMenu {
  boolean shown=true;int began,moved,released,cancelled;float x,y;
  void beginDrag(){began++;} boolean isShown(){return shown;}
  void moveDrag(float x,float y){moved++;this.x=x;this.y=y;}
  void releaseDrag(float x,float y){released++;this.x=x;this.y=y;}
  void cancelDrag(){cancelled++;shown=false;}
 }
 BIND
 static void yes(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args) {
  View anchor=new View();int[] opens={0};AccountsMorphMenu[] latest={null};
  bind(anchor,()->{opens[0]++;return latest[0]=new AccountsMorphMenu();});
  yes(!anchor.touch.onTouch(anchor,new MotionEvent(0,7,10,20)));
  anchor.click.onClick(anchor);yes(opens[0]==1 && latest[0].began==0);
  anchor.touch.onTouch(anchor,new MotionEvent(0,7,10,20));
  yes(anchor.hold.onLongClick(anchor));yes(opens[0]==2 && latest[0].began==1 && anchor.parent.disallow);
  yes(anchor.touch.onTouch(anchor,new MotionEvent(2,7,81,210)));
  yes(latest[0].moved==1 && latest[0].x==81 && latest[0].y==210);
  yes(anchor.touch.onTouch(anchor,new MotionEvent(1,7,81,210)));
  yes(latest[0].released==1 && latest[0].cancelled==0 && !anchor.parent.disallow && !anchor.pressed);
  yes(!anchor.touch.onTouch(anchor,new MotionEvent(1,7,81,210)));yes(latest[0].released==1);
  anchor.touch.onTouch(anchor,new MotionEvent(0,9,10,20));anchor.hold.onLongClick(anchor);
  yes(anchor.touch.onTouch(anchor,new MotionEvent(3,9,81,210)));
  yes(latest[0].cancelled==1 && latest[0].released==0 && !anchor.parent.disallow);
  anchor.touch.onTouch(anchor,new MotionEvent(0,9,10,20));anchor.hold.onLongClick(anchor);
  yes(anchor.touch.onTouch(anchor,new MotionEvent(5,9,81,210)));
  yes(latest[0].cancelled==1 && latest[0].released==0);
  View fallback = new View();int[] fallbackOpens={0};
  bind(fallback, () -> {fallbackOpens[0]++;return null;});
  fallback.touch.onTouch(fallback,new MotionEvent(0,7,10,20));
  // The host showed a fallback instead of a morph. A consumed long press
  // suppresses View's normal release click, so only one sheet is opened.
  yes(fallback.hold.onLongClick(fallback) && fallbackOpens[0]==1);
  yes(!fallback.touch.onTouch(fallback,new MotionEvent(1,7,10,20)));
 }
}
'''.replace('BIND', bind)
    run(tmp_path, 'AccountsPointerProbe', code)


def test_real_settings_action_paths_and_lifetime_are_preserved():
    settings = (JAVA/'org/telegram/ui/SettingsActivity.java').read_text()
    expressive = (BASE/'ExpressiveSettings.java').read_text()
    binding = java_block(settings,'private app.exteraless.settingslist.AccountsMorphMenu showAccountsMenu(')
    assert 'AccountsMorphMenu.bind(accountsButton' in expressive
    assert 'accountsMenuFill = accountsFill' in expressive and 'accountsMenuInk = accountsInk' in expressive
    assert 'PasscodeHelper.isAccountHidden(account)' in binding
    assert 'UserConfig.getInstance(account).isClientActivated()' in binding
    assert 'switchToAccount(account, true)' in binding
    assert 'new LoginActivity(free)' in binding
    assert 'new LogoutActivity()' in binding and 'performLogout' not in binding
    assert 'anchor.getGlobalVisibleRect(visibleAnchor)' in java_block(MENU, 'public static AccountsMorphMenu show(')
    assert 'settingsAccountsMenu == null' in binding and 'fallback.prioritizeContentScrollingWhenOverflowing()' in binding
    assert 'fallback.addAction(row.text(), row.icon(), row.destructive(), row.action())' in binding and 'showDialog(fallback)' in binding
    assert 'TapFeedback.perform(row)' in MENU and 'selected == next' in MENU
    assert 'clip.addRoundRect(visible, corners' in MENU and 'canvas.clipPath(clip)' in MENU
    assert 'IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS' in MENU
    assert 'child.setImportantForAccessibility(accessibility.get(child))' in MENU
    assert 'pendingAction = null;' in java_block(MENU,'public void dismiss(')
    assert 'if (index >= 0)' in java_block(MENU,'private void releaseDrag(')
    assert 'MaterialMotion.enabled()' in MENU
    assert 'dismissAccountsMenu()' in java_block(settings,'public void onPause()')
    assert 'dismissAccountsMenu()' in java_block(settings,'private void disposeSettingsSearchView()')
    assert 'settingsAccountsMenu.dismiss(true)' in java_block(settings,'public boolean onBackPressed(boolean invoked)')


def test_side_buttons_share_overlay_animation_and_restore_every_exit():
    assert 'findSideButtons(anchor, centered' in MENU
    assert 'spread.left, top, spread.right' in MENU
    assert 'button.apply(progress)' in MENU
    assert 'setScaleX' not in MENU and 'setScaleY' not in MENU
    assert 'row.setAlpha(Math.min(alpha, horizontal))' in MENU
    assert 'row.getAlpha() < .5f' in MENU
    assert 'text.setMaxLines(2)' in MENU
    assert 'for (SideButton button : sideButtons) button.apply(' in java_block(MENU,'private void setProgress(')
    assert 'button.apply(0f)' in java_block(MENU,'private void remove(')
    assert 'anchor.setAlpha(0f)' in java_block(MENU,'private void attach(')
    assert 'anchor.setAlpha(anchorAlpha)' in java_block(MENU,'private void remove(')
    expressive = (BASE/'ExpressiveSettings.java').read_text()
    assert 'buttons.setClipChildren(false)' in expressive and 'column.setClipChildren(false)' in expressive
