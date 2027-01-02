"""Exercise the actual pre-draw dock paths using counting view and drawable stubs."""
from pathlib import Path
import shutil
import subprocess
import re

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
DOCK = (JAVA / 'app/exteraless/appearance/FloatingDockView.java').read_text()
TABS = (JAVA / 'org/telegram/ui/MainTabsActivity.java').read_text()


def run(tmp_path, name, source):
    if not shutil.which('java') or not shutil.which('javac'):
        pytest.skip('JDK required')
    path = tmp_path / (name + '.java')
    path.write_text(source)
    subprocess.run(['javac', '-d', str(tmp_path), str(path)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), name], check=True, timeout=30)


def test_indicator_stable_frames_do_not_write_alpha_or_allocate_geometry(tmp_path):
    method = "\n".join(java_block(DOCK, sig) for sig in ('private void syncIndicator(', 'private void syncIndicatorShape(', 'static float indicatorCorner('))
    run(tmp_path, 'IndicatorFrames', '''import java.util.*;
class IndicatorFrames {
 static final int LAYOUT_DIRECTION_RTL=1;
 static class View {
  int x,y,w,h,invalidates;
  View(int x,int y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;}
  int getLeft(){return x;}int getTop(){return y;}int getWidth(){return w;}int getHeight(){return h;}
  void invalidate(){invalidates++;}
 }
 static class Slot {View slot,col;Slot(View slot,View col){this.slot=slot;this.col=col;}}
 static class Shape {int alpha,alphaWrites,boundsWrites,cornerWrites;int[] box;float corner;
  void setCornerRadius(float r){cornerWrites++;corner=r;}
  void setAlpha(int a){alphaWrites++;alpha=a;}int getAlpha(){return alpha;}
  void setBounds(int l,int t,int r,int b){boundsWrites++;box=new int[]{l,t,r,b};}}
 static class Layer {int writes;int[] insets;void setLayerInset(int n,int l,int t,int r,int b){writes++;insets=new int[]{l,t,r,b};}}
 int[] indicatorBounds,indicatorSize;
 boolean indicatorGeometryReady;
 int indicatorLeft,indicatorTop,indicatorRight,indicatorBottom,indicatorWidth,indicatorHeight;
 View barHost=new View(0,0,320,66),bar=new View(5,1,306,64);
 List<Slot> slots=new ArrayList<>(List.of(new Slot(new View(0,0,64,64),new View(2,8,60,48)),
   new Slot(new View(70,0,80,64),new View(2,4,76,56)),new Slot(new View(156,0,110,64),new View(2,6,106,52))));
 Shape indicator=new Shape();Layer indicatorLayer=new Layer();float[] prog={1,0,0};
 static class MaterialSpring {float value;float value(){return value;}}
 MaterialSpring indicatorPress;
 int dp(int d){return d;}
 float appliedIndicatorCorner=Float.NaN;
 int indicatorRadius;
 int indicatorStyle=0,indicatorOpacity=84,indicatorLength=22,indicatorWeight=3,layoutDirection;
 int getLayoutDirection(){return layoutDirection;}
 ACTUAL
 static float clamp(float p){return Math.max(0f,Math.min(1f,p));}
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 // The previous renderer's four independently weighted coordinates are a visual golden reference.
 int[] expected(){
  int width=barHost.w,height=barHost.h;float total=0;for(float p:prog)total+=clamp(p);
  if(total<.000001f||width<=0||height<=0)return null;
  float[] bounds=new float[4];for(int i=0;i<prog.length;i++){
   float p=clamp(prog[i]);if(p<=0)continue;Slot s=slots.get(i);
   int l=bar.x+s.slot.x+s.col.x,t=bar.y+s.slot.y+s.col.y;
   int[] b={l,t,l+s.col.w,t+s.col.h};for(int axis=0;axis<4;axis++)bounds[axis]+=b[axis]*p/total;
  }
  int l=Math.max(0,Math.min(width-1,Math.round(bounds[0]))),t=Math.max(0,Math.min(height-1,Math.round(bounds[1])));
  int r=Math.max(l+1,Math.min(width,Math.round(bounds[2]))),b=Math.max(t+1,Math.min(height,Math.round(bounds[3])));
  int mx=(l+r)/2,my=(t+b)/2;
  switch(indicatorStyle){
   case 2,3,4 -> {int extent=Math.min(r-l,indicatorStyle==3?indicatorWeight*2:indicatorLength);
    l=mx-extent/2;r=l+extent;if(indicatorStyle==4)b=t+indicatorWeight;else t=b-(indicatorStyle==3?extent:indicatorWeight);}
   case 5 -> {int length=Math.min(b-t,indicatorLength);t=my-length/2;b=t+length;
    if(layoutDirection==LAYOUT_DIRECTION_RTL)l=r-indicatorWeight;else r=l+indicatorWeight;}
  }
  return new int[]{l,t,r,b};
 }
 public static void main(String[] args){
  IndicatorFrames x=new IndicatorFrames();x.syncIndicator();
  int initialInvalidations=x.barHost.invalidates;
  for(int i=0;i<10000;i++)x.syncIndicator();
  check(x.indicator.alphaWrites==1,"steady pre-draw repeatedly wrote alpha: "+x.indicator.alphaWrites);
  check(x.indicatorLayer.writes==1&&x.indicator.boundsWrites==1&&x.barHost.invalidates==initialInvalidations&&x.indicator.cornerWrites==1,"steady pre-draw changed geometry");
  check(x.indicator.corner==24,"resting default indicator no longer full rounded");
  x.indicatorPress=new MaterialSpring();x.indicatorPress.value=.5f;x.syncIndicator();
  check(x.indicator.corner==19,"half-pressed indicator should interpolate");
  x.indicatorPress.value=1f;x.syncIndicator();check(x.indicator.corner==14,"press did not morph corner");
  x.indicatorPress.value=0f;x.prog=new float[]{.5f,.5f,0f};x.syncIndicator();
  check(x.indicator.corner==14,"in-flight selection should morph continuously");
  x.prog=new float[]{0f,1f,0f};x.syncIndicator();check(x.indicator.corner==28,"new selection did not restore full rounding");
  int writes=x.indicator.cornerWrites;x.indicatorRadius=7;x.indicatorPress.value=1f;x.syncIndicator();
  check(x.indicator.cornerWrites==writes,"custom radius was overwritten");
  x.indicatorRadius=0;x.indicatorPress.value=0f;
  Random rng=new Random(271);
  for(int style=0;style<6;style++)for(int dir=0;dir<2;dir++)for(int frame=0;frame<1000;frame++){
   x.indicatorStyle=style;x.layoutDirection=dir;x.indicatorOpacity=20+rng.nextInt(81);
   x.prog=new float[]{rng.nextFloat()*1.6f-.3f,rng.nextFloat()*1.6f-.3f,rng.nextFloat()*1.6f-.3f};
   x.barHost.w=220+rng.nextInt(130);x.barHost.h=40+rng.nextInt(40);
   x.slots.get(1).col.w=30+rng.nextInt(88);x.slots.get(1).slot.x=rng.nextInt(100);
   x.syncIndicator();float total=0;for(float p:x.prog)total+=clamp(p);
   check(x.indicator.alpha==Math.round(255*Math.min(1f,total)*x.indicatorOpacity/100f),"alpha changed during motion");
   int[] expected=x.expected();if(expected!=null){
    check(Arrays.equals(x.indicator.box,expected),"indicator geometry changed: "+Arrays.toString(x.indicator.box)+" != "+Arrays.toString(expected));
    check(Arrays.equals(x.indicatorLayer.insets,new int[]{expected[0],expected[1],x.barHost.w-expected[2],x.barHost.h-expected[3]}),"layer bounds diverged");
   }
  }
  x.prog=new float[]{0,0,0};x.syncIndicator();check(x.indicator.alpha==0,"cleared selection left indicator visible");
  System.out.println("12,000 geometry cases + 10,000 steady frames");
 }
}'''.replace('ACTUAL',method))
    assert not re.search(r'new\s+(?:float|int)\s*\[|\b(?:float|int)\s*\[\]\s+\w+\s*=\s*\{', method), 'pre-draw still allocates coordinate arrays'


def test_selected_stock_page_uses_one_consistent_dock_snapshot(tmp_path):
    actual = java_block(TABS, 'public String getSelectedStockKey()')
    run(tmp_path, 'StockSelectionFrames', '''import java.util.*;
class StockSelectionFrames {
 static class MainTabsUiHelper{static boolean floating=true;static boolean isFloatingDock(){return floating;}}
 static class Pager{int position=1;int getCurrentPosition(){return position;}}
 static class Tab{boolean selected;boolean isTabSelected(){return selected;}}
 final String[] DOCK_KEYS={"chats","contacts","profile"};
 Tab[] tabs={new Tab(),new Tab(),new Tab()};Pager viewPager=new Pager();
 int reads;List<String> keys=List.of("chats","settings","profile");
 List<String> dockPagerKeys(){reads++;return keys;}
 boolean usesDockPager(){return MainTabsUiHelper.isFloatingDock()&&dockPagerKeys().contains("chats");}
 boolean isDockTabVisible(int i){return true;}
 ACTUAL
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){StockSelectionFrames x=new StockSelectionFrames();
  for(int i=0;i<10000;i++)check("settings".equals(x.getSelectedStockKey()),"pager selection changed");
  check(x.reads==10000,"dock page snapshots per 10,000 queries: "+x.reads);
  x.keys=List.of("contacts","chats","profile");check("chats".equals(x.getSelectedStockKey()),"settings reorder not observed");
  x.keys=List.of("contacts","profile");x.tabs[2].selected=true;check("profile".equals(x.getSelectedStockKey()),"fallback without chats changed");
  x.keys=List.of("chats");x.viewPager.position=4;check("profile".equals(x.getSelectedStockKey()),"fallback on invalid pager position changed");
  x.tabs[1].selected=true;check(x.getSelectedStockKey()==null,"ambiguous stock selection became concrete");
  MainTabsUiHelper.floating=false;int before=x.reads;x.getSelectedStockKey();check(before==x.reads,"disabled dock still reads preferences");
 }
}'''.replace('ACTUAL',actual))


def test_selection_search_sync_uses_one_live_navigation_sample_per_frame(tmp_path):
    methods = '\n'.join(java_block(DOCK, re.search(r'private [A-Za-z]+ ' + name + r'\(', DOCK).group(0)) for name in (
        'navigationSelection', 'stockSelTarget', 'searchVisibilityTarget', 'stockSearchTarget', 'checkSelectionAsync'))
    run(tmp_path, 'DockNavigationFrames', '''import java.util.*;
class DockNavigationFrames {
 static final int NONE=Integer.MIN_VALUE;static final String TAG="dock";
 static class Log {static void w(String t,String m,Throwable e){throw new AssertionError(e);}}
 static class AndroidUtilities {static List<Runnable> queue=new ArrayList<>();static void runOnUIThread(Runnable r,long delay){queue.add(r);}}
 static class FloatingDockConfig {static boolean onlyChats=true;static boolean bool(String k){return onlyChats;}}
 static class Host {String selected="chats";int reads;String getSelectedStockKey(){reads++;return selected;}}
 static class PreviewHost extends Host {boolean hideSearch;}
 Host host=new Host();String requestKey,requestOrigin;long requestDeadline;boolean attached=true,selPending;
 int gen,sel,selectionWrites,searchWrites;float searchTarget=1f;Object search=new Object();
 List<String> keys=List.of("chats","settings","saved");Set<String> stockKeys=new HashSet<>(keys);
 List<Integer> slots=List.of(0,1,2);
 boolean noLabel(String key){return "saved".equals(key);}
 void refreshSelection(boolean force,int i,boolean repaint){sel=i;selectionWrites++;}
 void setSearchVisible(boolean show,boolean force){searchTarget=show?1f:0f;searchWrites++;}
 ACTUAL
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 void drain(){while(!AndroidUtilities.queue.isEmpty())AndroidUtilities.queue.remove(0).run();}
 public static void main(String[] args){DockNavigationFrames x=new DockNavigationFrames();
  for(int i=0;i<10000;i++)x.checkSelectionAsync();
  check(x.host.reads==10000,"navigation samples per 10,000 steady pre-draw frames: "+x.host.reads);
  check(AndroidUtilities.queue.isEmpty(),"no-op frame queued selection callback");
  // Delayed callback must re-read the current selection, not replay a stale target.
  x.host.selected="settings";x.checkSelectionAsync();check(AndroidUtilities.queue.size()==1,"no queued navigation change");
  x.host.selected="chats";x.drain();check(x.sel==0&&x.searchTarget==1&&x.selectionWrites==0,"stale transition changed dock");
  x.host.selected="settings";x.checkSelectionAsync();x.drain();check(x.sel==1&&x.searchTarget==0,"search/selection diverged");
  x.host.selected="chats";x.requestKey="settings";x.requestOrigin="chats";x.requestDeadline=System.currentTimeMillis()+100000;
  x.checkSelectionAsync();x.drain();check(x.sel==1&&x.searchTarget==0&&x.requestKey!=null,"pending navigation was overwritten");
  x.host.selected="settings";x.checkSelectionAsync();check(x.requestKey==null,"confirmed navigation not released");
  x.host.selected="chats";x.checkSelectionAsync();x.gen++;x.drain();check(x.sel==1&&x.searchTarget==0,"stale generation touched rebuilt dock");
  x.checkSelectionAsync();x.drain();check(x.sel==0&&x.searchTarget==1,"rebuilt dock did not resume selection");
  x.host.selected=null;x.checkSelectionAsync();x.drain();check(x.sel==0&&x.searchTarget==1,"transient null changed visibility");
  x.host.selected="saved";x.checkSelectionAsync();x.drain();check(x.sel==0&&x.searchTarget==0,"action-only stock tab changed highlighting semantics");
  x.search=null;x.host.selected="settings";x.checkSelectionAsync();x.drain();check(x.sel==1,"separate search absent blocked navigation");
 }
}'''.replace('ACTUAL',methods))
    # The no-op pre-draw path must not box a fresh Float on every comparison.
    assert 'private float stockSearchTarget(' in DOCK


def test_selection_motion_only_relayouts_label_when_pixel_bounds_change(tmp_path):
    method = java_block(DOCK, 'private void applyProgress(')
    run(tmp_path, 'DockMotionFrames', '''import java.util.*;
class DockMotionFrames {
 static int dp(int d){return d;}
 static class LinearLayout {static class LayoutParams{float weight;int width,leftMargin;}}
 static class View {
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams();int layoutWrites;
  float alpha=1,scaleX=1,scaleY=1,translationX,translationY;
  Object getLayoutParams(){return lp;}void setLayoutParams(LinearLayout.LayoutParams p){layoutWrites++;lp=p;}
  void setAlpha(float v){alpha=v;}void setTranslationX(float v){translationX=v;}void setTranslationY(float v){translationY=v;}
  void setScaleX(float v){scaleX=v;}void setScaleY(float v){scaleY=v;}float getScaleX(){return scaleX;}
 }
 static class Slot{View slot=new View(),labelHolder=new View(),tv=new View(),img=new View();int labelW=36;}
 List<Slot> slots=List.of(new Slot(),new Slot(),new Slot());
 float[] prog={1,0,0},applied=new float[0],selW={110,105,90};
 int rowInner=240,labelGap=6;float iconScale=1.2f,iconLift=3;
 int indicators;void syncIndicator(){indicators++;}
 ACTUAL
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){DockMotionFrames x=new DockMotionFrames();int pixelChanges=0;
  int[] lastWidth={0,0,0},lastMargin={0,0,0};
  for(int frame=0;frame<=1000;frame++){
   float p=frame/1000f;x.prog[0]=1f-p;x.prog[1]=p;x.prog[2]=0;
   float[] expectedWeights=new float[3];float sum=0,widthSum=0;
   for(int i=0;i<3;i++){float q=x.prog[i];sum+=q;expectedWeights[i]=48+(x.selW[i]-48)*q;widthSum+=expectedWeights[i];}
   float spare=Math.max(0,240-widthSum)/Math.max(.000001f,3-sum);
   for(int i=0;i<3;i++){float q=x.prog[i];expectedWeights[i]+=spare*(1-q);
    int w=(int)(36*q),margin=(int)(6*q);if(w!=lastWidth[i]||margin!=lastMargin[i])pixelChanges++;
    lastWidth[i]=w;lastMargin[i]=margin;
   }
   x.applyProgress();
   for(int i=0;i<3;i++){Slot slot=x.slots.get(i);float q=x.prog[i];
    check(Math.abs(slot.slot.lp.weight-expectedWeights[i])<.001f,"selection weight changed");
    check(slot.labelHolder.lp.width==lastWidth[i]&&slot.labelHolder.lp.leftMargin==lastMargin[i],"label bounds changed");
    check(Math.abs(slot.img.scaleX-(1f+.2f*q))<.001f&&Math.abs(slot.img.translationY+3*q)<.001f,"icon motion changed");
   }
  }
  int writes=x.slots.stream().mapToInt(s->s.labelHolder.layoutWrites).sum();
  check(writes==pixelChanges,"label layouts per 1001 frames: "+writes+" for "+pixelChanges+" actual pixel changes");
  System.out.println("label layout changes="+writes);
 }
}'''.replace('ACTUAL',method))
    assert 'new float[n]' not in method.replace('applied = new float[n]',''), 'motion loop still allocates scratch buffers'


def test_selection_animation_reuses_progress_storage_and_keeps_stale_generation_guard(tmp_path):
    method = java_block(DOCK, 'private void animateTo(')
    run(tmp_path, 'DockAnimationBuffer', '''import java.util.*;
class DockAnimationBuffer {
 static class FloatingDockConfig{static boolean bool(String k){return true;}}
 static class ValueAnimator {
  interface Update{void run(ValueAnimator value);}
  Update update;float fraction;boolean cancelled;
  static ValueAnimator ofFloat(float a,float b){return new ValueAnimator();}
  void addUpdateListener(Update u){update=u;}void start(){}void cancel(){cancelled=true;}
  Object getAnimatedValue(){return fraction;}void frame(float f){fraction=f;update.run(this);}
 }
 ValueAnimator anim;boolean attached=true;int gen,sel=1,updates,scrolls;float[] prog={1,0};
 int durationFor(String part){return 320;}void configureAnimation(ValueAnimator a,String part){}
 void applyProgress(){updates++;}void scrollToSelection(){scrolls++;}
 ACTUAL
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){DockAnimationBuffer x=new DockAnimationBuffer();float[] original=x.prog;
  x.animateTo(new float[]{0,1});ValueAnimator first=x.anim;
  for(int i=0;i<=1000;i++){float f=i/1000f;first.frame(f);check(x.prog==original,"new progress array every animation frame");
   check(Math.abs(x.prog[0]-(1-f))<.001f&&Math.abs(x.prog[1]-f)<.001f,"interpolation changed");}
  check(x.scrolls==1,"selection scroll completion lost");
  x.animateTo(new float[]{1,0});ValueAnimator second=x.anim;second.frame(.3f);float saved=x.prog[0];
  first.frame(.2f);check(x.prog[0]==saved,"cancelled animation updated current progress");
  x.gen++;second.frame(1);check(x.prog[0]==saved,"old generation modified new dock");
 }
}'''.replace('ACTUAL',method))
