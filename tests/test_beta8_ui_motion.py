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
    source=(JAVA/'org/telegram/ui/Components/ChatAttachAlert.java').read_text()
    method=java_block(source,'private boolean alignGalleryMenuToHeader()').replace('app.exteraless.features.','').replace('app.exteraless.appearance.','')
    code='''
class GalleryPosition {
 static class BuiltInFeatures{static boolean material=true;static boolean expressiveSettings(){return material;}}
 static class ChatHeaderUiHelper{static int getEdgeMargin(){return 10;}}
 static class AndroidUtilities{static float lerp(float a,float b,float t){return a+(b-a)*t;}}
 static int dp(int value){return value;}
 static class View{
   int top,left,height,width;float translationY,translationX,alpha=1f;
   int getTop(){return top;}int getLeft(){return left;}int getMeasuredHeight(){return height;}int getMeasuredWidth(){return width;}
   float getY(){return top+translationY;}float getX(){return left+translationX;}float getAlpha(){return alpha;}
   float getTranslationY(){return translationY;}void setTranslationY(float y){translationY=y;}void setTranslationX(float x){translationX=x;}
 }
 static class Bar extends View{View back=new View();View getBackButton(){return back;}}
 Bar actionBar=new Bar();View selectedMenuItem=new View(),motionItem=new View(),motionHint=new View();
 boolean menuShowed,storyMediaPicker;int avatarPicker,selectionAlignments;float galleryMenuSheetTranslationY;
 // Selection title has a separate geometry contract in test_gallery_header_menu_fade.
 // Record its invocation while exercising the actual menu position math.
 void alignGallerySelectionHeader(){selectionAlignments++;}
 METHOD
 static void near(float v,float target,String label){if(Math.abs(target-v)>.001)throw new AssertionError(label+": "+v+" != "+target);}
 public static void main(String[] args){
  for(int status:new int[]{0,24,44})for(int row:new int[]{48,56,64})for(int pan:new int[]{0,-180,36})for(int padding:new int[]{0,8,24}){
   GalleryPosition p=new GalleryPosition();p.actionBar.back.top=status;p.actionBar.back.height=row;p.actionBar.translationY=pan;
   p.actionBar.left=padding;p.actionBar.width=390-2*padding;
   p.selectedMenuItem.top=status;p.selectedMenuItem.height=p.selectedMenuItem.width=48;
   p.selectedMenuItem.left=390-48-2*padding-10;
   if(!p.alignGalleryMenuToHeader())throw new AssertionError("No alignment");
   if(p.selectionAlignments!=1)throw new AssertionError("Selection title wasn't aligned with the menu");
   float y=p.actionBar.getY()+status+row/2f, x=p.actionBar.getX()+p.actionBar.width-10-23;
   near(p.selectedMenuItem.getY()+24,y,"Double status inset or pan drift");
   near(p.selectedMenuItem.getX()+24,x,"Right edge must mirror the actionbar, not the sheet double padding");
   near(p.motionItem.getTranslationY(),p.selectedMenuItem.getTranslationY(),"Motion item drift");
   p.menuShowed=true;p.galleryMenuSheetTranslationY=180+pan;
   for(float fade:new float[]{0f,.2f,.5f,.8f,1f,.8f,.2f,0f}){
    p.actionBar.alpha=fade;
    int previousAlignments=p.selectionAlignments;
    if(!p.alignGalleryMenuToHeader())throw new AssertionError("No selected-menu alignment");
    if(p.selectionAlignments!=previousAlignments+1)throw new AssertionError("Selection header not kept in sync");
    near(p.selectedMenuItem.getY(),AndroidUtilities.lerp(status+p.galleryMenuSheetTranslationY,y-24,fade),"Selected-menu drag interpolation");
   }
  }
  GalleryPosition p=new GalleryPosition();p.selectedMenuItem.translationY=13;p.selectedMenuItem.translationX=7;BuiltInFeatures.material=false;
  if(p.alignGalleryMenuToHeader()||p.selectedMenuItem.translationY!=13||p.selectedMenuItem.translationX!=7||p.selectionAlignments!=0)throw new AssertionError("Legacy gallery changed");
 }
}'''.replace('METHOD',method)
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
