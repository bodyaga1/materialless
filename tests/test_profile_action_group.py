"""Connected hero action groups preserve real View identity on late rebind and use logical edge roles."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
BASE = JAVA / 'app/exteraless/settingslist'
PROFILE = (BASE / 'ExpressiveProfile.java').read_text()
SETTINGS = (BASE / 'ExpressiveSettings.java').read_text()
GROUP = (BASE / 'ProfileActionGroup.java').read_text()


def test_settings_and_overlay_use_one_group_without_changing_collapse():
    layout = java_block(SETTINGS, 'private void layoutAvatar(int position, boolean fromDrag)')
    assert layout.count('ProfileActionGroup.GAP_DP') == 2
    assert 'dp(largeCards ? 52 : 48)' in layout
    assert 'cameraParent = centered ? buttons : cardSurface' in layout
    colors = java_block(SETTINGS, 'private void applyProfileActionColors()')
    assert 'accountsFill = centered ? primary | 0xff000000 : buttonBg' in colors
    assert 'applyProfileActionSurface(accountsButton, accountsFill, accountsInk, !centered, false, outer)' in colors
    assert 'applyProfileActionSurface(editButton, buttonBg, onButton, false, true, outer)' in colors
    assert 'applyProfileActionSurface(cameraButton, buttonBg, onButton, true, !centered' in colors
    assert 'if (view.getBackground() != surface)' in java_block(SETTINGS, 'private static void applyProfileActionSurface(')
    menu = (BASE / 'AccountsMorphMenu.java').read_text()
    assert 'ProfileActionGroup.corners(!centered, false' in menu
    assert 'anchor.getLayoutDirection() == LAYOUT_DIRECTION_RTL' in menu
    assert 'AccountsMorphMenu.bind(accountsButton' in SETTINGS
    assert 'setLayoutParams' not in java_block(SETTINGS, 'public void setCollapseOffset(')
    assert 'TransitionManager.endTransitions(primary)' not in PROFILE
    assert 'primary.removeAllViews()' not in PROFILE
    touch = java_block(PROFILE, 'public boolean dispatchTouchEvent(android.view.MotionEvent event)')
    assert 'getClipBounds()' in touch and '!clip.contains' in touch


@pytest.mark.skipif(not shutil.which('javac'), reason='JDK required')
def test_live_action_reconcile_and_group_geometry(tmp_path):
    methods = '\n'.join(java_block(PROFILE, marker) for marker in (
        'private boolean has(int key)', 'public boolean bind(int mask, boolean notifications, boolean inCall, boolean animateActions)',
        'private static String actionTransitionName(int key)', 'private void beginActionReflow()',
        'private LinearLayout bindActionButton(', 'public void setLeadingShortcut(', 'private void syncPrimaryActions()'))
    group = GROUP[GROUP.index('public final class ProfileActionGroup'):].replace('public final class ProfileActionGroup', 'static final class ProfileActionGroup')
    keys = '\n'.join(re.findall(r'public static final int KEY_\w+ = \d+;', (JAVA / 'org/telegram/ui/Components/ProfileActionsView.java').read_text()))
    icons = sorted(set(re.findall(r'R.drawable.(\w+)', methods)))
    drawable_ids = 'static class R { static class drawable {\n' + '\n'.join(f'static final int {name}={i};' for i,name in enumerate(icons,1)) + '}}'
    probe = tmp_path / 'ProfileActionsProbe.java'
    probe.write_text('''
import java.util.ArrayList;
import java.util.Arrays;
class ProfileActionsProbe {
    static int dp(int d){return d;} static final int MATCH_PARENT=-1, KEY_LOCAL_NAME=30;
    ''' + keys + drawable_ids + '''
    static String tr(String ru,String en){return en;}
    static class Drawable {int fill; boolean grouped; float[] corners;Drawable(int f,boolean g,float[] c){fill=f;grouped=g;corners=c;}}
    static class View {
        static final int LAYOUT_DIRECTION_RTL=1;
        Object parent; Object lp; String name; CharSequence title; int icon,attachCount,detachCount;
        Drawable background; boolean rtl; boolean iconOnly; int backgroundWrites;
        interface OnClickListener{void click(View v);} interface OnLongClickListener{boolean click(View v);}
        OnClickListener click; OnLongClickListener hold;
        Object getParent(){return parent;} Object getLayoutParams(){return lp;} void setLayoutParams(Object p){lp=p;}
        String getTransitionName(){return name;} void setTransitionName(String n){name=n;}
        void setOnLongClickListener(OnLongClickListener l){hold=l;}
        int getLayoutDirection(){return rtl?1:0;}
        Drawable getBackground(){return background;} void setBackground(Drawable d){background=d;backgroundWrites++;}
        void performClick(){if(click!=null)click.click(this);}
    }
    static class LinearLayout extends View {
        static class LayoutParams {int width,height,start,end;float weight;LayoutParams(int w,int h,float a){width=w;height=h;weight=a;}
            int getMarginStart(){return start;}int getMarginEnd(){return end;}void setMarginStart(int v){start=v;}void setMarginEnd(int v){end=v;}}
        final ArrayList<View> children=new ArrayList<>();boolean laid=true,attached=true,shown=true;
        boolean isLaidOut(){return laid;}boolean isAttachedToWindow(){return attached;}boolean isShown(){return shown;}
        int getChildCount(){return children.size();}View getChildAt(int i){return children.get(i);}
        int indexOfChild(View v){return children.indexOf(v);}
        void removeViewAt(int i){View v=children.remove(i);v.parent=null;v.detachCount++;}
        void removeView(View v){removeViewAt(indexOfChild(v));}
        void addView(View v,int i,LayoutParams p){if(v.parent!=null)throw new AssertionError("duplicate view");children.add(i,v);v.parent=this;v.lp=p;v.rtl=rtl;v.attachCount++;}
    }
    static LinearLayout.LayoutParams row(int w,int h,float a,int t){return new LinearLayout.LayoutParams(w,h,a);}
    static class PressMorph {
        static class Surface {
            static Drawable flat(View v,int fill,int ink,float press,float... radii){return reuse(v,fill,false,radii);}
            static Drawable grouped(View v,int fill,int ink,float press,float... radii){return reuse(v,fill,true,radii);}
            static Drawable reuse(View v,int fill,boolean grouped,float[] radii){
                Drawable d=v.background;
                if(d!=null&&d.grouped==grouped&&Arrays.equals(radii,d.corners)){d.fill=fill;return d;}
                return new Drawable(fill,grouped,radii);
            }
        }
    }
    static class ExpressiveStyle {int primary=7,surface=8,text=9;static int ink(int color){return color^123;}}
    static class MaterialMotion {static boolean enabled=true;static final int ENTER=240;static boolean enabled(){return enabled;}static Object ROUTE_EASING;static int duration(int v){return v;}static Object easing(Object x){return x;}}
    static class ChangeBounds {}
    static class Fade {static final int IN=1;Fade(int i){}}
    static class TransitionSet {static final int ORDERING_TOGETHER=0, ORDERING_SEQUENTIAL=1;TransitionSet setOrdering(int n){return this;}TransitionSet addTransition(Object t){return this;}void setDuration(int n){}void setInterpolator(Object i){}void addTarget(String target){}}
    static class TransitionManager {static int begins;static void beginDelayedTransition(LinearLayout v,TransitionSet t){begins++;}}
    final LinearLayout primary=new LinearLayout();final ExpressiveStyle colors=new ExpressiveStyle();
    LinearLayout mainButton,leadingShortcut,trailingShortcut;
    int actions=-1; boolean sound,ongoing,group,channel,topic;
    ArrayList<Integer> tiles=new ArrayList<>(),clicked=new ArrayList<>();
    interface Action {void click(int key,View anchor);}Action action=(k,v)->clicked.add(k);
    LinearLayout pill(int icon,CharSequence title,boolean iconOnly,View.OnClickListener click){LinearLayout b=new LinearLayout();bindPill(b,icon,title,iconOnly,click);return b;}
    void bindPill(LinearLayout b,int icon,CharSequence title,boolean iconOnly,View.OnClickListener click){b.icon=icon;b.title=title;b.iconOnly=iconOnly;b.click=click;}
    ''' + group + methods + '''
    static void ck(boolean ok){if(!ok)throw new AssertionError();}
    static void shape(View v,float... expected){ck(Arrays.equals(v.background.corners,expected));}
    static void geom(View v,int width,float weight,int gap){LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)v.lp;ck(p.width==width&&p.height==-1&&p.weight==weight&&p.start==gap&&p.end==0);}
    void run(boolean rtl){
        primary.rtl=rtl;
        int message=1<<KEY_MESSAGE,call=1<<KEY_CALL;
        bind(message,false,false,true);View main=primary.getChildAt(0);
        geom(main,0,1,0);shape(main,26);ck(!main.background.grouped);
        bind(message|call,false,false,true);View end=primary.getChildAt(1);
        ck(primary.getChildAt(0)==main && main.detachCount==0 && TransitionManager.begins>0);
        geom(main,0,1,0);geom(end,52,0,4);
        shape(main,ProfileActionGroup.corners(true,false,rtl,26));shape(end,ProfileActionGroup.corners(false,true,rtl,26));
        ck(main.background.fill==7&&end.background.fill==8);
        setLeadingShortcut(55,"gift",v->clicked.add(99),v->{clicked.add(98);return true;},true);
        View start=primary.getChildAt(0);
        ck(primary.getChildAt(1)==main&&primary.getChildAt(2)==end&&main.detachCount==0&&end.detachCount==0);
        geom(start,52,0,0);geom(main,0,1,4);geom(end,52,0,4);shape(main,8,8,8,8);
        int begins=TransitionManager.begins, writes=main.backgroundWrites;Drawable body=main.background;
        colors.primary=10;actions=-1;bind(message|call,true,true,true);
        ck(primary.getChildAt(0)==start&&primary.getChildAt(1)==main&&primary.getChildAt(2)==end);
        ck(main.background==body&&body.fill==10&&main.backgroundWrites==writes&&TransitionManager.begins==begins);
        setLeadingShortcut(56,"new gift",v->clicked.add(101),v->{clicked.add(100);return true;},true);
        ck(primary.getChildAt(0)==start&&start.icon==56&&TransitionManager.begins==begins);
        start.performClick();start.hold.click(start);main.performClick();end.performClick();
        ck(clicked.equals(Arrays.asList(101,100,KEY_MESSAGE,KEY_CALL)));
        setLeadingShortcut(0,null,null,null,true);
        ck(primary.getChildAt(0)==main&&primary.getChildAt(1)==end&&start.detachCount==1&&main.detachCount==0&&end.detachCount==0);
        bind(message,false,false,true);ck(primary.getChildCount()==1&&primary.getChildAt(0)==main&&end.detachCount==1);
        geom(main,0,1,0);shape(main,26);
        // A notification as the only action updates its label and icon without replacing its View.
        bind(1<<KEY_NOTIFICATION,false,false,true);View notification=primary.getChildAt(0);int off=notification.icon;
        bind(1<<KEY_NOTIFICATION,true,false,true);ck(primary.getChildAt(0)==notification&&notification.icon!=off&&notification.detachCount==0);
        MaterialMotion.enabled=false;begins=TransitionManager.begins;
        bind(message|call,false,false,true);ck(TransitionManager.begins==begins&&primary.getChildCount()==2);
        MaterialMotion.enabled=true;
        for(View v:primary.children)ck(v.attachCount==1);
    }
    public static void main(String[] args){
        ck(Arrays.equals(ProfileActionGroup.corners(true,false,false,24),new float[]{24,8,8,24}));
        ck(Arrays.equals(ProfileActionGroup.corners(true,false,true,24),new float[]{8,24,24,8}));
        ck(Arrays.equals(ProfileActionGroup.corners(false,false,true,24),new float[]{8,8,8,8}));
        new ProfileActionsProbe().run(false);new ProfileActionsProbe().run(true);
    }
}
''')
    subprocess.run(['javac', str(probe)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'ProfileActionsProbe'],check=True)
