"""Exercise live dock layout, click identity, FAB ownership and attach callbacks."""
from pathlib import Path
import shutil
import subprocess
import re

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/appearance/FloatingDockView.java'


def run_probe(tmp_path, name, java_code):
    if not shutil.which('java') or not shutil.which('javac'):
        pytest.skip('JDK required')
    src = tmp_path / (name + '.java')
    src.write_text(java_code)
    subprocess.run(['javac', '-d', str(tmp_path), str(src)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), name], check=True, timeout=30)


def methods(src, signatures, optional=()):
    return '\n'.join(java_block(src, s) for s in (*signatures, *optional) if s in src)


def test_old_tab_and_search_callbacks_cannot_target_rebuilt_controls(tmp_path):
    src = SOURCE.read_text()
    slot_wiring = '\n'.join(re.findall(r's\.slot\.setOn(?:Long)?ClickListener\(v -> onTab\w+\([^;]+;', src))
    search_wiring = '\n'.join(re.findall(r'newSearch\.setOn(?:Long)?ClickListener\(v -> onSearch\w+\([^;]+;', src))
    assert slot_wiring.count('Listener(') == 2 and search_wiring.count('Listener(') == 2
    actual = methods(src, ('private void onTabClick(', 'private boolean onTabLongClick(',
                           'private void onSearchClick(', 'private boolean onSearchLongClick('),
                     ('private boolean isCurrentSlot(', 'private boolean isCurrentSearch('))
    run_probe(tmp_path, 'DockCallbacks', '''import java.util.*;
class DockCallbacks {
 static class View {
  interface Click { void run(View v); }
  interface LongClick { boolean run(View v); }
  Click click; LongClick longClick; boolean attached=true,enabled=true,shown=true;
  void setOnClickListener(Click c){click=c;} void setOnLongClickListener(LongClick c){longClick=c;}
  boolean isAttachedToWindow(){return attached;}boolean isEnabled(){return enabled;}boolean isShown(){return shown;}
  int getVisibility(){return 0;}
  void tap(){click.run(this);} boolean hold(){return longClick.run(this);}
 }
 static final int VISIBLE=0;
 static class Slot {View slot=new View();}
 static class Host {boolean nativeLongClick(String key,View a){return true;}}
 static class PreviewHost extends Host {}
 static class FloatingDockConfig {static int num(String key){return 0;}}
 static class Log {static void w(String tag,String message,Throwable e){throw new AssertionError(e);}}
 static final String TAG="dock";
 boolean attached=true,building=false,enabled=true; Boolean searchInteractive=true;
 View search; Host host=new Host(); Object thumbnail; List<Slot> slots=new ArrayList<>();
 List<String> keys=new ArrayList<>();Set<String> stockKeys=new HashSet<>();List<String> actions=new ArrayList<>();
 boolean isEnabled(){return enabled;}
 void haptic(View v){}void performKey(String key){actions.add("click:"+key);}
 boolean showTabMenu(String key,View v){actions.add("long:"+key);return true;}void openEditor(){}
 void wire(Slot s,int index){'''+slot_wiring+'''}
 void wireSearch(View newSearch){'''+search_wiring+'''}
 '''+actual+'''
 static void check(boolean result,String message){if(!result)throw new AssertionError(message);}
 public static void main(String[] args){
  DockCallbacks p=new DockCallbacks(); Slot previous=new Slot();p.slots.add(previous);p.keys.add("chats");p.wire(previous,0);
  previous.slot.tap();check(previous.slot.hold(),"active long click rejected");
  check(p.actions.equals(List.of("click:chats","long:chats")),"active callback wrong");
  Slot current=new Slot();p.slots.set(0,current);p.keys.set(0,"settings");p.wire(current,0);
  previous.slot.tap();check(!previous.slot.hold(),"stale long click accepted");
  check(p.actions.size()==2,"queued old listener selected a different tab after rebuild");
  current.slot.tap();check(current.slot.hold(),"new long click rejected");
  check(p.actions.equals(List.of("click:chats","long:chats","click:settings","long:settings")),"new callback wrong");
  View previousSearch=new View();p.search=previousSearch;p.wireSearch(previousSearch);
  previousSearch.tap();check(previousSearch.hold(),"active search long click rejected");
  View currentSearch=new View();p.search=currentSearch;p.wireSearch(currentSearch);
  previousSearch.tap();check(!previousSearch.hold(),"old search long click accepted");
  check(p.actions.size()==6,"stale search action escaped");
  currentSearch.tap();check(currentSearch.hold(),"new search long click rejected");
  check(p.actions.size()==8,"new search action lost");
 }
}''')


def test_dock_fab_suppression_preserves_native_interactions_and_recreated_source(tmp_path):
    src = SOURCE.read_text()
    actual = methods(src, ('private static final class FabState', 'private void restoreFab(',
                           'private void restoreAllFabs(', 'private void syncFabs(', 'public void onStockChanged('),
                     ('private void refreshFabSources(',))
    run_probe(tmp_path, 'FabOwnership', '''import java.util.*;
class FabOwnership {
 static final int VISIBLE=0,INVISIBLE=4,GONE=8,IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
 static final float STOCK_HIDDEN_ALPHA=.000001f,STOCK_ALPHA_EPS=.00000001f;
 static final String[][] FAB_FIELDS={{"compose"},{"story"}};
 static class View {
  int visibility=VISIBLE,accessibility=1,visibilityWrites,accessibilityWrites;float alpha=1;boolean enabled=true,clickable=true;
  int getVisibility(){return visibility;}void setVisibility(int v){visibility=v;visibilityWrites++;}
  float getAlpha(){return alpha;}void setAlpha(float a){alpha=a;}
  boolean isEnabled(){return enabled;}void setEnabled(boolean v){enabled=v;}
  boolean isClickable(){return clickable;}void setClickable(boolean v){clickable=v;}
  int getImportantForAccessibility(){return accessibility;}void setImportantForAccessibility(int v){accessibility=v;accessibilityWrites++;}
 }
 static class ValueAnimator {void cancel(){}}
 static class Host {View stock=new View(); View getStockView(){return stock;}}
 Host host=new Host();boolean attached=true,shown=true,enabled=true;float stockAlpha=1f;
 int getVisibility(){return VISIBLE;}boolean isShown(){return shown;}boolean isEnabled(){return enabled;}
 boolean isAttachedToWindow(){return attached;}
 Map<String,View> fabSources=new HashMap<>(), discovered=new HashMap<>();
 Map<String,FabState> fabState=new HashMap<>();List<String> keys=List.of("compose");
 Map<String,View> discoverFabs(){return new HashMap<>(discovered);}
 void startFabMerge(String k,FabState s){s.mergePending=false;}
 void checkSelectionAsync(){}void syncBadges(){}
 '''+actual+'''
 static void check(boolean result,String message){if(!result)throw new AssertionError(message);}
 public static void main(String[] args){
  FabOwnership p=new FabOwnership();View oldView=new View();oldView.clickable=false;
  p.discovered.put("compose",oldView);p.fabSources.put("compose",oldView);
  p.syncFabs();check(oldView.visibility==INVISIBLE,"native button not suppressed");
  check(oldView.enabled,"dock changed native enabled state");
  for(int i=0;i<10000;i++)p.syncFabs();
  check(oldView.visibilityWrites==1&&oldView.accessibilityWrites==1,"steady FAB sync repeatedly changed native view properties");
  // The host's own button animation finishes while it is merged into the dock.
  oldView.clickable=true;p.syncFabs();
  check(oldView.clickable,"dock overwrote the latest host clickability");
  // The dock is hidden but the host still wants to show the compose button.
  p.shown=false;p.syncFabs();
  check(oldView.visibility==VISIBLE && oldView.clickable && oldView.alpha==1f && oldView.accessibility==1,
      "hidden dock left native FAB suppressed");
  p.shown=true;p.syncFabs();check(oldView.visibility==INVISIBLE,"reappearing dock did not merge native FAB");
  // Main page recreated without changing the map key. Restore the old View and suppress the new instance.
  View currentView=new View();p.discovered.put("compose",currentView);p.onStockChanged();
  check(oldView.visibility==VISIBLE && oldView.alpha==1f,"old source remained owned after recreation");
  check(currentView.visibility==INVISIBLE,"new source not merged, duplicate native FAB visible");
 }
}''')


def test_stable_fab_sync_does_not_allocate_target_collections():
    source = java_block(SOURCE.read_text(), 'private void syncFabs(')
    assert 'new HashMap<' not in source and 'new ArrayList<' not in source


def test_automatic_width_falls_back_to_available_window(tmp_path):
    src = SOURCE.read_text()
    sizing = src[src.index('        int widthSetting = FloatingDockConfig.num("width_dp");'):src.index('        HashSet<String> newStock = detectStockKeys();')]
    run_probe(tmp_path, 'DockSizeProbe', '''class DockSizeProbe {
 static int dp(int value){return value;}
 static class Container {int width;int getWidth(){return width;}int getPaddingLeft(){return 8;}int getPaddingRight(){return 8;}}
 static class FloatingDockConfig {
  static int width=0,placement=1,height=0;
  static int num(String k){return switch(k){case "width_dp"->width;case "height_dp"->height;
   case "search_placement"->placement;case "search_size"->52;case "search_gap"->10;default->0;};}
 }
 static class Host {int width;int getStockWidthDp(){return width;}int getStockHeightDp(){return 64;}}
 static class PreviewHost extends Host{}
 Host host=new Host();Container container=new Container();
 int[] sizes(int width,int stock){container.width=width;host.width=stock;
 '''+sizing+'''
 return new int[]{w,h,sSize,sGap,barW};}
 static void check(boolean r,String m){if(!r)throw new AssertionError(m);}
 public static void main(String[] args){DockSizeProbe p=new DockSizeProbe();
  int[] normal=p.sizes(360,320);check(normal[0]==320 && normal[4]>0,"normal automatic width changed");
  int[] match=p.sizes(360,-1);check(match[0]==344 && match[4]>0,"MATCH_PARENT used as dp instead of available width");
  int[] wrap=p.sizes(280,-2);check(wrap[0]==264 && wrap[4]>0,"invalid automatic stock width");
  int[] narrow=p.sizes(92,-1);check(narrow[0]==76&&narrow[2]==0&&narrow[3]==0&&narrow[4]==76,"search not folded into narrow dock");
  FloatingDockConfig.width=400;int[] fit=p.sizes(320,-1);check(fit[0]==304 && fit[4]>0,"explicit width overflowed window");
  FloatingDockConfig.height=40;int[] live=p.sizes(320,-1);p.host=new PreviewHost();int[] preview=p.sizes(320,-1);
  check(live[1]==40 && preview[1]==live[1],"native preview enlarged the 40dp dock so the slider misrepresented it");
 }
}''')


def test_dock_retries_and_delayed_actions_invalidated_on_detach(tmp_path):
    src = SOURCE.read_text()
    actual = methods(src, ('protected void onAttachedToWindow(', 'protected void onDetachedFromWindow(',
                           'private void buildLater('), ('private void scheduleBuild(',))
    run_probe(tmp_path, 'DockLifecycle', '''import java.util.*;
class Base {static final int VISIBLE=0;int getWindowVisibility(){return VISIBLE;}protected void onAttachedToWindow(){}protected void onDetachedFromWindow(){}}
class DockLifecycle extends Base {
 static class AndroidUtilities {
  static List<Runnable> queue=new ArrayList<>();
  static void runOnUIThread(Runnable task,long delay){queue.add(task);}
  static void cancelRunOnUIThread(Runnable task){queue.removeIf(x->x==task);}
 }
 static class FloatingDockConfig {static void addChangeListener(Runnable r){}static void removeChangeListener(Runnable r){}}
 boolean attached,tickWindowVisible;Object thumbnail;int attempt,gen;Object actionToken=new Object();String requestKey="settings",requestOrigin="chats";
 long requestDeadline;boolean selPending;Object pressedDockButton;Runnable tickRunnable=()->{},settingsListener=()->{},buildRunnable=this::buildLater;
 boolean build(){return false;}void ensureObserver(){}void scheduleTick(long d){}void removeObserver(){}void dismissPopup(){}
 void restoreAllFabs(){}void cancelAnimators(){}void resetInteractionState(){actionToken=new Object();pressedDockButton=null;}
 '''+actual+'''
 static void check(boolean r,String m){if(!r)throw new AssertionError(m);}
 public static void main(String[] args){DockLifecycle p=new DockLifecycle();
  p.onAttachedToWindow();check(AndroidUtilities.queue.size()==1,"initial build not queued");
  check(p.tickWindowVisible,"visible window was not observed on attach");
  AndroidUtilities.queue.remove(0).run();check(AndroidUtilities.queue.size()==1,"retry not queued");
  Object oldToken=p.actionToken;int oldGen=p.gen;p.onDetachedFromWindow();
  check(AndroidUtilities.queue.isEmpty(),"build retry left queued on detach");
  check(!p.tickWindowVisible,"window flag survived detach");
  check(p.actionToken!=oldToken && p.gen!=oldGen,"old delayed action/selection not invalidated");
  p.onAttachedToWindow();check(AndroidUtilities.queue.size()==1,"duplicate build loop after reattach");
 }
}''')


def test_small_scroller_keeps_full_touch_targets_and_caps_selected_label(tmp_path):
    src = SOURCE.read_text()
    actual = methods(src, ('private int minimumRowWidth(', 'private void layoutWeights('))
    run_probe(tmp_path, 'DockWeights', '''import java.util.*;
class DockWeights {
 static int dp(int d){return d;}
 static class ViewGroup {static class LayoutParams{int width;}}
 static class TextView{ViewGroup.LayoutParams lp=new ViewGroup.LayoutParams();ViewGroup.LayoutParams getLayoutParams(){return lp;}void setLayoutParams(ViewGroup.LayoutParams p){lp=p;}}
 static class Column{void setPadding(int l,int t,int r,int b){}}
 static class Slot{int labelFullW=120,labelW;Column col=new Column();TextView tv=new TextView();}
 List<Slot> slots=new ArrayList<>(List.of(new Slot(),new Slot(),new Slot(),new Slot()));
 int rowInsets=12,labelGap=6,iconPx=24,lpWidth=118,searchSize=52,searchGap=10;float searchProgress=1,searchTarget=1;
 float[] selW=new float[0];
 '''+actual+'''
 static void check(boolean r,String m){if(!r)throw new AssertionError(m);}
 public static void main(String[] args){DockWeights p=new DockWeights();
  int baseline=p.minimumRowWidth();check(baseline>=48*4+12+32+6,"minimum touch width below 48dp");
  // Separate search leaves only 56dp of the visible scroller. The row can scroll,
  // but the selected button and its icon must fit the viewport even with long labels.
  int inner=baseline-p.rowInsets;p.layoutWeights(inner,-1);
  for(int i=0;i<4;i++){check(p.selW[i]>=48&&p.selW[i]<=56,"selected button extends past viewport");
    check(p.slots.get(i).labelW<=2,"long label not capped to visible width");}
  // Wider viewport should show meaningful text, with no change to the stored label.
  p.lpWidth=360;p.layoutWeights(286,-1);
  check(p.slots.get(0).labelW>=32 && p.slots.get(0).labelFullW==120,"normal label shortened permanently");
 }
}''')


def test_scroll_selection_does_not_oscillate_if_viewport_is_too_narrow(tmp_path):
    src = SOURCE.read_text()
    actual = methods(src, ('private void scrollToSelection(',))
    run_probe(tmp_path, 'DockScroll', '''import java.util.*;
class DockScroll {
 static class View{int left=40,width=80;int getLeft(){return left;}int getWidth(){return width;}}
 static class Slot{View slot=new View();}
 static class Scroller{int scroll=0,width=56,updates;int getScrollX(){return scroll;}int getWidth(){return width;}
  void smoothScrollTo(int x,int y){scroll=x;updates++;}}
 static class AndroidUtilities{static void runOnUIThread(Runnable r,long delay){r.run();}}
 boolean attached=true;int gen,sel=0;List<Slot> slots=new ArrayList<>(List.of(new Slot()));Scroller scroller=new Scroller();
 '''+actual+'''
 static void check(boolean r,String m){if(!r)throw new AssertionError(m);}
 public static void main(String[] args){DockScroll p=new DockScroll();
  p.scrollToSelection();check(p.scroller.scroll==40,"wide selected slot should retain its leading icon");
  for(int i=0;i<5;i++)p.scrollToSelection();check(p.scroller.updates==1,"wide selected slot oscillated");
  p.scroller.width=150;p.scroller.scroll=60;p.scrollToSelection();check(p.scroller.scroll==40,"normal selection no longer visible");
 }
}''')


def test_reduced_motion_during_press_restores_resting_scale(tmp_path):
    src=SOURCE.read_text()
    actual=methods(src,('private boolean onDockTouch(',))
    run_probe(tmp_path,'DockPress','''class DockPress {
 static class MaterialMotion{static boolean on=true;static boolean enabled(){return on;}}
 static class FloatingDockConfig{static boolean dockMotion=true;static int num(String k){return 1;}static boolean bool(String k){return dockMotion;}}
 static class View{float x=1,y=1;int cancels;View animate(){return this;}View scaleX(float s){x=s;return this;}
  View scaleY(float s){y=s;return this;}View setDuration(int n){return this;}void start(){}void cancel(){cancels++;}
  void setScaleX(float s){x=s;}void setScaleY(float s){y=s;}}
 static class MotionEvent{static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6;
  int action;MotionEvent(int a){action=a;}int getActionMasked(){return action;}}
 static class DockMenuGesture {View anchor;boolean handle(MotionEvent e){return false;}}
 static class Slot{View slot;Slot(View v){slot=v;}}
 static class MaterialSpring{
  enum Speed{FAST} float target;
  MaterialSpring(Object owner,Speed speed,boolean effects,float initial,java.util.function.Consumer<Float> onFrame){}
  void animateTo(float x){target=x;}void snapTo(float x){target=x;}
 }
 MaterialSpring indicatorPress;java.util.List<Slot> slots=new java.util.ArrayList<>();int sel=-1,indicatorRadius,indicatorStyle;
 void syncIndicator(){}
 DockMenuGesture menuGesture;View pressedDockButton,search;float searchProgress=1f;
 '''+actual+'''
 static void check(boolean r,String m){if(!r)throw new AssertionError(m);}
 public static void main(String[] args){DockPress p=new DockPress();View v=new View();
  p.slots.add(new Slot(v));p.sel=0;
  p.onDockTouch(v,new MotionEvent(0));check(v.x<1&&v.y<1&&p.indicatorPress.target==1f,"press animation did not start");
  MaterialMotion.on=false;p.onDockTouch(v,new MotionEvent(1));
  check(v.x==1&&v.y==1&&v.cancels>0&&p.pressedDockButton==null&&p.indicatorPress.target==0f,"button stuck shrunk after disabling motion mid-press");
  MaterialMotion.on=true;FloatingDockConfig.dockMotion=false;
  p.onDockTouch(v,new MotionEvent(0));check(v.x==1&&v.y==1,"dock animations disabled but button still animates");
  p.onDockTouch(v,new MotionEvent(1));
  p.search=new View();p.searchProgress=.5f;p.search.x=p.search.y=.825f;
  p.onDockTouch(p.search,new MotionEvent(3));check(Math.abs(p.search.x-.825f)<.001f&&Math.abs(p.search.y-.825f)<.001f,"cancel distorted in-flight search animation");
 }
}''')



def test_profile_menu_and_row_motion_respect_dock_animation_settings(tmp_path):
    src = SOURCE.read_text()
    duration = java_block(src, 'private static int durationFor(')
    menu = java_block(src, 'private boolean showTabMenu(')
    row = re.search(r'if \(([^\n]+)\) ScaleStateListAnimator\.apply\(row,', menu).group(1)
    exit_motion = re.search(r'if \(([^\n]+)\) \{\n\s+View content = window.getContentView\(\);', menu).group(1)
    spring = re.search(r'if \(([^\n]+)\) \{\n\s+scroll.setPivotY\(down \? 0 : height\);', menu).group(1)
    run_probe(tmp_path, 'DockMenuMotion', '''class DockMenuMotion {
 static class MaterialMotion {static boolean enabled = true; static boolean enabled(){return enabled;}}
 static class FloatingDockConfig {
  static boolean animations=true,menu=true;static int shared=320,custom=0,reveal=0;
  static boolean bool(String k){return "animations".equals(k)?animations:menu;}
  static int num(String k){return "animation_ms".equals(k)?shared:"menu_reveal".equals(k)?reveal:custom;}
 }
 static class View {boolean isEnabled(){return true;}}
 static class Window {View getContentView(){return new View();}}
 Object palette=new Object(); Window window=new Window();
 DURATION
 boolean animateRow(){return ROW;}
 boolean animateExit(){return EXIT;}
 boolean useSpring(){int duration=durationFor("menu");int reveal=FloatingDockConfig.num("menu_reveal");return SPRING;}
 void check(boolean expected){if(animateRow()!=expected||animateExit()!=expected||useSpring()!=expected)throw new AssertionError("menu motion ignored preference");}
 public static void main(String[] args){DockMenuMotion p=new DockMenuMotion();
  p.check(true);FloatingDockConfig.menu=false;p.check(false);
  FloatingDockConfig.menu=true;FloatingDockConfig.animations=false;p.check(false);
  FloatingDockConfig.animations=true;FloatingDockConfig.shared=0;FloatingDockConfig.custom=500;p.check(false);
  FloatingDockConfig.shared=320;MaterialMotion.enabled=false;p.check(false);
  MaterialMotion.enabled=true;p.check(true);
  FloatingDockConfig.reveal=1;if(p.useSpring())throw new AssertionError("profile ignored slide entrance");
  FloatingDockConfig.reveal=2;if(p.useSpring())throw new AssertionError("profile ignored fade entrance");
 }
}'''.replace('DURATION', duration).replace('ROW', row).replace('EXIT', exit_motion).replace('SPRING', spring))


def test_compact_dock_reserves_vertical_space_for_scaled_icon_and_labels(tmp_path):
    src = SOURCE.read_text()
    inset = re.search(r'(?:int minimumContentHeight =[^;]+;\s+)?int inset = [^;]+;(?=\s+colLp.setMargins)', src).group(0)
    scale = re.search(r'(?:newIconScale|iconScale) = ([^;]+);', src).group(1)
    lift = re.search(r'(?:newIconLift|iconLift) = ([^;]+);', src).group(1)
    run_probe(tmp_path, 'DockVerticalBudget', '''class DockVerticalBudget {
 static int dp(int d){return d;}
 static class FloatingDockConfig {
  static int px=24,scale=100,lift=0,inset=18;
  static int num(String k){return switch(k){case "icon_size"->px;case "icon_scale"->scale;case "icon_lift"->lift;default->inset;};}
 }
 static class TextView{int height;int getMeasuredHeight(){return height;}}
 static class Slot{TextView tv=new TextView();}
 static float[] layout(int h,int labelHeight){
  int newIconPx=FloatingDockConfig.num("icon_size");
  boolean hasLabel=labelHeight>0;Slot s=new Slot();s.tv.height=labelHeight;
  float newIconScale=SCALE_EXPRESSION;
  float newIconLift=LIFT_EXPRESSION;
  INSET_EXPRESSION
  return new float[]{newIconScale,newIconLift,inset};
 }
 static void check(boolean r,String m){if(!r)throw new AssertionError(m);}
 public static void main(String[] args){
  var clipped=layout(40,34);check(40-2*clipped[2]>=34,"large label clipped by indicator inset");
  FloatingDockConfig.px=32;FloatingDockConfig.scale=125;FloatingDockConfig.lift=5;
  var icon=layout(40,0);check(32*icon[0]+2*icon[1]<=40.001,"lifted active icon clipped at dock edge");
  for(int h:new int[]{40,48,56,66,76,160})for(int px:new int[]{18,24,32})for(int scale:new int[]{100,112,125})for(int lift=0;lift<=5;lift++)for(int inset=0;inset<=18;inset++)for(int label:new int[]{0,12,24,34,40}){
   FloatingDockConfig.px=px;FloatingDockConfig.scale=scale;FloatingDockConfig.lift=lift;FloatingDockConfig.inset=inset;
   var p=layout(h,label);float visible=h-2*p[2];
   check(visible>=label && visible+.001>=px*p[0]+2*p[1],"vertical geometry outside allocated content");
   check(p[0]>=1&&p[0]<=scale/100f&&p[1]>=0&&p[1]<=lift&&p[2]>=0&&p[2]<=inset,"projection enlarged or corrupted preferred values");
  }
  FloatingDockConfig.px=24;FloatingDockConfig.scale=110;FloatingDockConfig.lift=2;FloatingDockConfig.inset=8;
  var normal=layout(66,20);check(Math.abs(normal[0]-1.1f)<.001f&&normal[1]==2&&normal[2]==8,"normal configuration changed");
 }
}'''.replace('SCALE_EXPRESSION', scale).replace('LIFT_EXPRESSION', lift).replace('INSET_EXPRESSION', inset))
