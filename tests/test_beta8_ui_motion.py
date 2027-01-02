"""Execute the gallery positioning and real popup animator with controlled UI boundaries."""
from pathlib import Path
import subprocess
import shutil
import re
import xml.etree.ElementTree as ET
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'


def run(tmp_path,name,code):
    if not shutil.which('javac'):pytest.skip('JDK required')
    path=tmp_path/(name+'.java');path.write_text(code)
    subprocess.run(['javac','-d',str(tmp_path),str(path)],check=True)
    subprocess.run(['java','-ea','-cp',str(tmp_path),name],check=True)


def test_gallery_aligns_in_container_coordinates(tmp_path):
    source=(JAVA/'org/telegram/ui/ActionBar/SimpleActionBar.java').read_text()
    attach=(JAVA/'org/telegram/ui/Components/ChatAttachAlert.java').read_text()
    methods='\n'.join(java_block(source, name) for name in (
        'private int getRowTop()', 'private int getRowHeight()', 'public boolean getMenuItemGlassRect('))
    methods=methods.replace('app.exteraless.features.','')
    assert 'simpleActionBar.setTranslationY(m.headerRowTop - m.insetTop)' in java_block(attach,'private void applyHeaderPlacement(')
    assert 'simpleActionBar.setRowHeight(m.headerRowHeight)' in attach
    assert 'headerMoreItem = simpleActionBar.createMenu().addItem(' in attach
    assert 'containerView.addView(selectedMenuItem,' not in attach
    code='''
class GalleryPosition {
 static class AndroidUtilities{static int statusBarHeight=24;}
 static class ActionBar{static int getCurrentActionBarHeight(){return 56;}}
 static class BuiltInFeatures{static boolean groupHeaderButtons(){return false;}}
 static int dp(int value){return value;}
 static class View{float x;int width;View parent;float getX(){return x;}int getWidth(){return width;}View getParent(){return parent;}}
 static class ActionBarMenuItem extends View{}
 static class RectF{float left,top,right,bottom;void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}}
 int statusBarInset=-1,rowHeight=-1;boolean occupyStatusBar=true,solidButtons=true;
 static class HeaderButtonPills{boolean getBounds(float center,RectF r){return false;}}
 HeaderButtonPills headerButtonPills=new HeaderButtonPills(),selectionButtonPills=new HeaderButtonPills();
 View menu=new View(),actionMode;
 float getSearchFactor(){return 0;}float getActionModeFactor(){return 0;}
 float getTitlePillLeft(){return 72;}float getTitlePillRight(){return 300;}
 void computeMenuPill(RectF r){r.set(1,2,3,4);}
 METHOD
 static void near(float v,float expected){if(Math.abs(v-expected)>.001)throw new AssertionError(v+" != "+expected);}
 public static void main(String[] args){
  for(int status:new int[]{0,24,44})for(int row:new int[]{48,56,64})for(int pan:new int[]{0,-180,36})for(int width:new int[]{240,390,720}){
   GalleryPosition p=new GalleryPosition();p.statusBarInset=status;p.rowHeight=row;
   p.menu.x=width-10-48;ActionBarMenuItem item=new ActionBarMenuItem();item.parent=p.menu;item.width=48;
   RectF menu=new RectF(),title=new RectF();if(p.getMenuItemGlassRect(item,menu))throw new AssertionError("Solid button must have its own anchor");
   if(!p.getMenuItemGlassRect(null,title))throw new AssertionError("Title must own its menu");
   near((menu.top+menu.bottom)/2+pan,status+row/2f+pan);near((title.top+title.bottom)/2+pan,status+row/2f+pan);
   near((menu.left+menu.right)/2,width-10-24);near(menu.right-menu.left,46);near(title.bottom-title.top,46);
  }
  GalleryPosition p=new GalleryPosition();p.solidButtons=false;ActionBarMenuItem item=new ActionBarMenuItem();item.parent=p.menu;
  if(!p.getMenuItemGlassRect(item,new RectF()))throw new AssertionError("Classic grouped menu changed");
 }
}'''.replace('METHOD',methods)
    run(tmp_path,'GalleryPosition',code)


def test_reaction_menu_reveals_from_zero_and_releases_locker_on_cancel(tmp_path):
    source=(JAVA/'org/telegram/ui/Components/ReactionsContainerLayout.java').read_text()
    method=java_block(source,'public void startEnterAnimation(boolean animatePopup)') + '\n' + java_block(source,'public void startCloseAnimation()').replace('ReactionsContainerLayout.TRANSITION_PROGRESS_VALUE', 'TRANSITION_PROGRESS_VALUE')
    code='''
import java.util.ArrayList;
class ReactionMotion {
 static class Animator{}
 static class AnimatorListenerAdapter{public void onAnimationEnd(Animator a){}}
 static class ObjectAnimator extends Animator{
  static ObjectAnimator last;float from,to;long duration;boolean running;ReactionMotion owner;AnimatorListenerAdapter listener;
  static ObjectAnimator ofFloat(ReactionMotion o,Object property,float a,float b){last=new ObjectAnimator();last.owner=o;last.from=a;last.to=b;return last;}
  ObjectAnimator setDuration(int n){duration=n;return this;}void setInterpolator(Object value){}void addListener(AnimatorListenerAdapter l){listener=l;}
  void start(){running=true;}void tick(float p){if(running)owner.setTransitionProgress(from+(to-from)*p);}
  void cancel(){if(running){running=false;listener.onAnimationEnd(this);}}
  void end(){if(running){tick(1);running=false;listener.onAnimationEnd(this);}}
 }
 static class Locker{int locks;void lock(){locks++;}void unlock(){if(--locks<0)throw new AssertionError("Double unlock");}}
 static class MaterialMotion{static boolean enabled=true;static boolean enabled(){return enabled;}}
 static class SharedConfig{static boolean enabled=true;static boolean animationsEnabled(){return enabled;}}
 static class CubicBezierInterpolator{static Object EASE_OUT_QUINT=new Object();}
 static class OvershootInterpolator{OvershootInterpolator(float f){}}
 static Object TRANSITION_PROGRESS_VALUE=new Object();Object reactionColors=new Object();boolean compactMessageMenu=true,animatePopup;float transitionProgress=1,alpha;
 ObjectAnimator enterAnimator;Locker notificationsLocker=new Locker();ArrayList<Float> parentProgress=new ArrayList<>();
 static boolean allowSmoothEnterTransition(){return true;}
 void setAlpha(float a){alpha=a;}void setTransitionProgress(float p){transitionProgress=p;parentProgress.add(p);}
 METHOD
 public static void main(String[] args){
  ReactionMotion view=new ReactionMotion();view.startEnterAnimation(true);ObjectAnimator first=ObjectAnimator.last;
  if(first.from!=0||first.to!=1||view.transitionProgress!=0||!view.animatePopup||view.notificationsLocker.locks!=1)throw new AssertionError("Menu must begin at zero, not .87");
  if(first.duration!=280)throw new AssertionError("Compact reveal duration changed");
  first.tick(.4f);if(view.transitionProgress<=0||view.transitionProgress>=1)throw new AssertionError("Missing intermediate frame");
  view.startEnterAnimation(true);if(first.running||view.notificationsLocker.locks!=1)throw new AssertionError("Interrupted animation leaked lock");
  ObjectAnimator.last.end();if(view.transitionProgress!=1||view.notificationsLocker.locks!=0||view.enterAnimator!=null)throw new AssertionError("Animation did not finish cleanly");
  view.startEnterAnimation(true);ObjectAnimator.last.tick(.5f);view.startCloseAnimation();
  if(view.transitionProgress!=.5f||view.notificationsLocker.locks!=1||ObjectAnimator.last.duration!=220)throw new AssertionError("Close snapped, timing changed or retained enter lock");
  ObjectAnimator.last.end();if(view.transitionProgress!=0||view.notificationsLocker.locks!=0)throw new AssertionError("Close did not finish");
  MaterialMotion.enabled=false;view.startEnterAnimation(true);if(view.transitionProgress!=1||view.notificationsLocker.locks!=0)throw new AssertionError("Reduced motion must snap without locking");
  view.startCloseAnimation();if(view.transitionProgress!=0||view.notificationsLocker.locks!=0)throw new AssertionError("Reduced close locked");
  MaterialMotion.enabled=true;SharedConfig.enabled=false;view.startEnterAnimation(true);if(view.notificationsLocker.locks!=0)throw new AssertionError("Disabled system animations locked notifications");
  SharedConfig.enabled=true;view.compactMessageMenu=false;view.startEnterAnimation(true);if(ObjectAnimator.last.duration!=250)throw new AssertionError("Legacy reveal timing changed");ObjectAnimator.last.end();
  view.compactMessageMenu=true;view.reactionColors=null;view.startEnterAnimation(true);if(ObjectAnimator.last.duration!=280)throw new AssertionError("Compact timing must not depend on reaction colors");ObjectAnimator.last.end();
 }
}'''.replace('METHOD',method)
    run(tmp_path,'ReactionMotion',code)


def test_svg_catalog_matches_the_supplied_geometry():
    root=ET.parse(ROOT/'docs/design/material3_shapes.svg').getroot();ns={'s':'http://www.w3.org/2000/svg'}
    groups=root.findall('s:g',ns)
    imported=[2,3,4,6,8,10,11,12,13,14,15,16,17,18,19]
    existing=[0,1,5,7,9]
    assert sorted(imported+existing)==list(range(len(groups)))
    source=(JAVA/'app/exteraless/settingslist/MaterialSvgShapes.java').read_text()
    blocks=re.split(r'case \d+: \{',source)[1:]
    assert len(blocks)==15
    for index,block in zip(imported,blocks):
        g=groups[index];assert g.find('s:text',ns).text in block
        for primitive in g.find('s:g',ns):
            if primitive.tag.endswith('path'):assert primitive.attrib['d'] in block
            if primitive.attrib.get('transform'):assert 'rotation.setRotate(-40)' in block
            stroke=float(primitive.attrib.get('stroke-width','0'))
            if stroke:assert f'expandStroke(path, {stroke}f)' in block
    assert 'paint.getFillPath(path, silhouette)' in source
    shapes=(JAVA/'app/exteraless/settingslist/ExpressiveSettings.java').read_text()
    assert 'SECTION_ICON_SHAPE_COUNT = 30' in shapes
    assert 'MaterialSvgShapes.append(path, cx, cy, radius, shape)' in shapes
    assert 'soft asymmetric pebble' not in shapes
