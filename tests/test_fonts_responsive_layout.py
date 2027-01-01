from pathlib import Path
import subprocess
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
FONT=ROOT/'TMessagesProj/src/main/java/app/exteraless/settings/MaterialFontsActivity.java'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    src=FONT.read_text(encoding='utf-8')
    a=src.index('final android.content.res.Configuration config =')
    b=src.index('LinearLayout hero =',a)
    initial=src[a:b].replace('android.content.res.Configuration','Configuration')
    a=src.index('LinearLayout.LayoutParams lp = singleColumn ? row(')
    b=src.index('weightRow.addView(option, lp);',a)+len('weightRow.addView(option, lp);')
    initial_weights=src[a:b]
    present='private final class ResponsiveFontLayout' in src
    actual=java_block(src,'private final class ResponsiveFontLayout') if present else OLD
    capture='responsiveLayout.captureBeforeResize();' if 'void captureBeforeResize()' in src else ''
    out=tmp_path_factory.mktemp('fonts-responsive')
    (out/'Probe.java').write_text(PROBE.replace('/* INITIAL */',initial)
                                      .replace('/* WEIGHT_INIT */',initial_weights)
                                      .replace('/* RESPONSIVE */',actual)
                                      .replace('/* ADAPT_ENABLED */',str(present).lower())
                                      .replace('/* PRE_RESIZE */',capture),encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(out),str(out/'Probe.java')],
                   check=True,capture_output=True,text=True)
    return out


@pytest.mark.parametrize('case',['roundtrip','initialcompact','narrow','largefont','stale','scroll','touch','category','coalesce','clamp','oldobserver','mergedobserver','detach','rapid','dispose','interimclamp','rapidearlyclamp','snapshotuser','snapshotactive','snapshotnoop','pendingresize','pendingresizeclamp'])
def test_retained_font_layout(compiled,case):
    p=subprocess.run(['java','-cp',str(compiled),'Probe',case],capture_output=True,text=True)
    assert p.returncode==0,p.stderr+p.stdout


def test_actual_resize_wiring():
    src=FONT.read_text(encoding='utf-8')
    assert 'ownerScreen.addOnLayoutChangeListener(layoutListener)' in src
    assert 'layout.schedule();' in src
    assert 'responsiveLayout.schedule();' in java_block(src,'public void onInsets(')
    assert 'responsiveLayout.schedule();' in java_block(src,'public void onConfigurationChanged(')
    assert 'invalidateAnchor();' in java_block(src,'private void showCategory(')
    actual=java_block(src,'private final class ResponsiveFontLayout')
    for forbidden in ('InterfaceFonts.', 'select(', 'showCategory(', 'updatePreview(', 'applySelectedFont(', 'new TextView('):
        assert forbidden not in actual
    assert 'originalOrClamp(actualY, interimY)' in actual
    assert 'originalOrClamp(interimY, saved.observedY)' in actual
    assert 'final ResizeAnchor saved = resizeAnchor;' in actual
    assert 'resizeAnchor = null;' in actual
    size_change=java_block(src,'protected void onSizeChanged(')
    assert size_change.index('captureBeforeResize') < size_change.index('super.onSizeChanged')
    assert 'column.getHeight() - viewport' in actual
    assert 'observer == null || !observer.isAlive()' in actual
    assert 'removeOnPreDrawListener(anchorListener)' in actual
    assert 'removeCallbacks(adaptRunnable)' in actual
    assert 'onViewDetachedFromWindow(View v) { cancelPending(); }' in actual
    assert 'removeOnLayoutChangeListener(layoutListener)' in actual
    assert 'activeCategory() == group' in actual
    assert 'fragmentView == frame' in actual


# Old tree has no resize callback/class at all; this inert holder lets the same
# test compile the actual creation block without fake old adaptive logic.
OLD=r'''private final class ResponsiveFontLayout {
 final SectionsScrollView ownerScroll;
 ResponsiveFontLayout(FrameLayout f, LinearLayout s, LinearLayout c, LinearLayout p, LinearLayout w, SectionsScrollView v){ownerScroll=v;}
 void schedule(){} void invalidateAnchor(){} void onTouch(int action){} void dispose(){}
}'''
PROBE=r'''
import java.util.*;
public class Probe {
 static final boolean HAS_ADAPT=/* ADAPT_ENABLED */;
 static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;
 static final class Configuration{int screenWidthDp=360,screenHeightDp=720;float fontScale=1;}
 static class Metrics{float density=1;}
 static class Resources{final Configuration c=new Configuration();final Metrics m=new Metrics();Configuration getConfiguration(){return c;}Metrics getDisplayMetrics(){return m;}}
 static class Context{final Resources res;Context(Resources r){res=r;}Resources getResources(){return res;}}
 static class MotionEvent{static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_CANCEL=3;}
 static class ViewTreeObserver{
  interface OnPreDrawListener{boolean onPreDraw();}
  final ArrayList<OnPreDrawListener> listeners=new ArrayList<>();
  boolean alive=true;
  boolean isAlive(){return alive;}
  void addOnPreDrawListener(OnPreDrawListener l){require(alive,"register live observer");listeners.add(l);}
  void removeOnPreDrawListener(OnPreDrawListener l){require(alive,"remove from live observer");listeners.remove(l);}
  void draw(){require(alive,"draw live observer");for(OnPreDrawListener l:new ArrayList<>(listeners))l.onPreDraw();}
  void mergeInto(ViewTreeObserver next){next.listeners.addAll(listeners);listeners.clear();alive=false;}
 }
 static final ArrayDeque<Runnable> posts=new ArrayDeque<>();
 static class View{
  interface OnAttachStateChangeListener{void onViewAttachedToWindow(View v);void onViewDetachedFromWindow(View v);}
  interface OnLayoutChangeListener{void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob);}
  LinearLayout parent; int top,width,height,pl,pt,pr,pb; LinearLayout.LayoutParams lp;
  Resources res; ViewTreeObserver observer=new ViewTreeObserver();
  boolean attached=true;
  final ArrayList<OnAttachStateChangeListener> attachListeners=new ArrayList<>();
  final ArrayList<OnLayoutChangeListener> layoutListeners=new ArrayList<>();
  View(Context c){res=c.res;} Object getParent(){return parent;}
  int getWidth(){return width;}int getHeight(){return height;}int getTop(){return top;}
  int getPaddingLeft(){return pl;} int getPaddingRight(){return pr;} int getPaddingTop(){return pt;}int getPaddingBottom(){return pb;}
  void setPadding(int l,int t,int r,int b){pl=l;pt=t;pr=r;pb=b;}
  Resources getResources(){return res;}ViewTreeObserver getViewTreeObserver(){return observer;}
  void post(Runnable r){posts.add(r);}boolean removeCallbacks(Runnable r){return posts.remove(r);}
  void setLayoutParams(LinearLayout.LayoutParams p){lp=p;}
  boolean isAttachedToWindow(){return attached;}
  void addOnAttachStateChangeListener(OnAttachStateChangeListener l){attachListeners.add(l);}
  void removeOnAttachStateChangeListener(OnAttachStateChangeListener l){attachListeners.remove(l);}
  void addOnLayoutChangeListener(OnLayoutChangeListener l){layoutListeners.add(l);}
  void removeOnLayoutChangeListener(OnLayoutChangeListener l){layoutListeners.remove(l);}
  void setAttached(boolean value){attached=value;for(OnAttachStateChangeListener l:new ArrayList<>(attachListeners)){if(value)l.onViewAttachedToWindow(this);else l.onViewDetachedFromWindow(this);}}
 }
 static class LinearLayout extends View{
  static final int VERTICAL=1,HORIZONTAL=0;int orientation;
  final List<View> children=new ArrayList<>();
  LinearLayout(Context c){super(c);}
  static class LayoutParams{int width,height,topMargin,start;float weight;LayoutParams(int w,int h){this(w,h,0);}LayoutParams(int w,int h,float weight){width=w;height=h;this.weight=weight;}void setMarginStart(int m){start=m;}}
  void setOrientation(int o){orientation=o;}int getOrientation(){return orientation;}
  void addView(View v,int w,int h){addView(v,children.size(),new LayoutParams(w,h));}
  void addView(View v,LayoutParams p){addView(v,children.size(),p);}
  void addView(View v,int index,LayoutParams p){if(v.parent!=null)throw new AssertionError("duplicate parent");v.parent=this;v.lp=p;children.add(index,v);}
  void removeView(View v){require(children.remove(v),"correct old parent");v.parent=null;}
  int indexOfChild(View child){return children.indexOf(child);}int getChildCount(){return children.size();}View getChildAt(int i){return children.get(i);}
 }
 static class FrameLayout extends LinearLayout{FrameLayout(Context c){super(c);}}
 static class SectionsScrollView extends View{
  int y,scrolls,maxY=2000;SectionsScrollView(Context c){super(c);}int getScrollY(){return y;}
  void scrollTo(int x,int v){y=Math.max(0,Math.min(maxY,v));scrolls++;}
 }
 static int dp(int v){return v;}static LinearLayout.LayoutParams row(int w,int h,float weight,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h,weight);p.topMargin=top;return p;}
 final Resources res=new Resources();final Context context=new Context(res);
 final FrameLayout frame=new FrameLayout(context);final LinearLayout screen=new LinearLayout(context),column=new LinearLayout(context),footer=new LinearLayout(context);
 final SectionsScrollView scroll=new SectionsScrollView(context);
 LinearLayout preview,weights;
 final LinearLayout[] categories={new LinearLayout(context),new LinearLayout(context)};
 Object fragmentView=frame;boolean isFinished;boolean isFinishing(){return false;}
 int selection=7,category=1;final int[] pendingWeights={-1,2,-1};final Object draft=new Object();
 ResponsiveFontLayout responsiveLayout;final View[] weightChildren=new View[3];
 void create(){
  /* INITIAL */
  this.preview=previewBlock;
  LinearLayout weightRow=new LinearLayout(context);
  weightRow.setOrientation(singleColumn?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
  for(int w=0;w<3;w++){View option=weightChildren[w]=new View(context);/* WEIGHT_INIT */}
  weights=weightRow;
  preview.addView(weightRow,MATCH_PARENT,WRAP_CONTENT);
  for(LinearLayout group:categories)column.addView(group,MATCH_PARENT,WRAP_CONTENT);
  screen.addView(footer,MATCH_PARENT,WRAP_CONTENT);
  responsiveLayout=new ResponsiveFontLayout(frame,screen,column,preview,weights,scroll);
 }
 /* RESPONSIVE */
 void dimensions(int w,int h){
  boolean change=screen.width!=w||screen.height!=h;
  screen.width=w;screen.height=h;
  if(change&&HAS_ADAPT&&responsiveLayout!=null){/* PRE_RESIZE */}
 }
 void queue(){if(HAS_ADAPT)responsiveLayout.schedule();}
 static void drain(){while(!posts.isEmpty())posts.remove().run();}
 void relayout(){
  int previewHeight=weights.orientation==LinearLayout.VERTICAL?300:200;
  int top=preview.parent==column?previewHeight:0;
  for(LinearLayout group:categories)group.top=top;
  column.height=1100+top;
  scroll.height=Math.max(0,screen.height-64-(preview.parent==screen?previewHeight:0));
  scroll.maxY=Math.max(0,column.height-scroll.height);
  scroll.y=Math.max(0,Math.min(scroll.y,scroll.maxY)); // framework layout clamp, no app callback
 }
 void draw(){relayout();screen.observer.draw();}
 void resize(int w,int h){dimensions(w,h);relayout();queue();drain();draw();}
 boolean pinned(){return preview.parent==screen&&screen.indexOfChild(preview)==0&&screen.indexOfChild(scroll)==1;}
 boolean compact(){return preview.parent==column&&column.indexOfChild(preview)==0&&screen.indexOfChild(scroll)==0;}
 void unchanged(){require(selection==7&&category==1&&pendingWeights[1]==2&&weights.getChildAt(1)==weightChildren[1]&&footer.parent==screen,"retained drafts/footer/weights");}
 static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
 public static void main(String[] args){
  Probe p=new Probe();p.create();require(p.pinned(),"actual tall creation fallback");p.relayout();
  if(args[0].equals("initialcompact")){p.resize(360,240);require(p.compact()&&p.scroll.y==0,"first measured compact starts at hero");return;}
  p.resize(360,720);p.scroll.y=75;
  switch(args[0]){
   case "roundtrip":p.resize(360,240);require(p.compact()&&p.scroll.y==275,"compact preserves category anchor");p.resize(360,720);require(p.pinned()&&p.scroll.y==75,"repin preserves offset");break;
   case "narrow":p.resize(280,720);require(p.compact()&&p.weights.orientation==LinearLayout.VERTICAL&&p.weightChildren[1].lp.topMargin==4&&p.weightChildren[1].lp.start==0,"vertical narrow row");p.resize(411,800);require(p.pinned()&&p.weights.orientation==LinearLayout.HORIZONTAL&&p.weightChildren[1].lp.weight==1&&p.weightChildren[1].lp.start==4&&p.weightChildren[1].lp.topMargin==0,"fresh horizontal params");break;
   case "largefont":p.res.c.fontScale=2;p.resize(411,800);require(p.compact()&&p.weights.orientation==LinearLayout.VERTICAL,"large effective font reflow");break;
   case "stale":p.dimensions(360,240);p.queue();p.fragmentView=new Object();drain();p.draw();require(p.pinned()&&p.scroll.y==75,"old owner does nothing");break;
   case "scroll":p.dimensions(360,240);p.queue();drain();p.scroll.y=101;p.draw();require(p.compact()&&p.scroll.y==101,"newer scroll wins");break;
   case "touch":p.dimensions(360,240);p.queue();drain();p.responsiveLayout.onTouch(MotionEvent.ACTION_DOWN);p.draw();require(p.compact()&&p.scroll.y==75,"new touch cancels anchor");p.responsiveLayout.onTouch(MotionEvent.ACTION_UP);break;
   case "category":p.dimensions(360,240);p.queue();drain();p.responsiveLayout.invalidateAnchor();p.scroll.y=0;p.draw();require(p.compact()&&p.scroll.y==0,"explicit category top wins");break;
   case "coalesce":p.dimensions(360,240);p.queue();p.queue();require(posts.size()==1,"one posted adapt");drain();p.draw();int n=p.scroll.scrolls;p.resize(360,240);require(p.compact()&&p.scroll.scrolls==n,"stable dimensions no extra scroll");break;
   case "clamp":
    p.resize(360,240);p.scroll.y=750;
    p.dimensions(360,720);p.queue();drain();p.relayout();
    require(p.pinned()&&p.scroll.y==644,"framework clamps to new max");
    p.screen.observer.draw();require(p.scroll.y==550,"anchored target differs from clamp");break;
   case "oldobserver": {
    p.dimensions(360,240);p.queue();drain();
    ViewTreeObserver old=p.screen.observer;require(old.listeners.size()==1,"one pending anchor");
    p.screen.observer=new ViewTreeObserver();p.responsiveLayout.invalidateAnchor();
    require(old.listeners.isEmpty(),"removed from originally registered live observer");
    old.draw();p.draw();require(p.scroll.y==75,"no stale callback");break;
   }
   case "mergedobserver": {
    p.dimensions(360,240);p.queue();drain();
    ViewTreeObserver old=p.screen.observer,next=new ViewTreeObserver();require(old.listeners.size()==1,"one pending anchor");
    old.mergeInto(next);p.screen.observer=next;p.responsiveLayout.invalidateAnchor();
    require(next.listeners.isEmpty(),"removed from merged live observer");
    p.draw();require(p.scroll.y==75,"no merged callback");break;
   }
   case "detach":
    p.dimensions(360,240);p.queue();drain();
    require(p.screen.observer.listeners.size()==1,"pending before detach");
    p.queue();p.screen.setAttached(false);
    require(posts.isEmpty()&&p.screen.observer.listeners.isEmpty(),"detach clears runnable and anchor");
    p.screen.setAttached(true);drain();p.draw();require(p.compact()&&p.scroll.y==75,"reattach no stale anchor");break;
   case "rapid":
    p.dimensions(360,240);p.queue();drain();require(p.screen.observer.listeners.size()==1,"first topology pending");
    p.dimensions(360,720);p.queue();drain();require(p.screen.observer.listeners.size()==1,"new topology cancels old anchor");
    p.draw();require(p.pinned()&&p.scroll.y==75&&p.screen.observer.listeners.isEmpty(),"rapid A-B-A stable");break;
   case "dispose":
    p.dimensions(360,240);p.queue();drain();require(p.screen.observer.listeners.size()==1,"pending before destroy");
    p.queue();p.responsiveLayout.dispose();p.responsiveLayout=null;
    require(posts.isEmpty()&&p.screen.observer.listeners.isEmpty()&&p.screen.attachListeners.isEmpty()&&p.screen.layoutListeners.isEmpty(),"dispose clears all callbacks");
    p.draw();require(p.scroll.y==75,"no disposed anchor");break;
   case "interimclamp":
    p.resize(360,240);p.scroll.y=750;
    p.dimensions(360,720);p.relayout();
    require(p.compact()&&p.scroll.y==644,"first resize clamps before posted adapt");
    p.queue();drain();p.relayout();
    require(p.pinned()&&p.scroll.y==644,"new layout clamped position still 644");
    p.screen.observer.draw();require(p.scroll.y==550,"pre-layout logical anchor750−200, not interim644−200");break;
   case "rapidearlyclamp":
    p.resize(360,240);p.scroll.y=750;
    p.dimensions(360,720);p.relayout();require(p.scroll.y==644,"interim clamp");
    p.queue();drain();require(p.pinned(),"repin pending before draw");
    p.dimensions(360,240);p.relayout();p.queue();drain();p.draw();
    require(p.compact()&&p.scroll.y==750,"rapid return retains earliest logical anchor across clamp");break;
   case "snapshotuser":
    p.resize(360,240);p.scroll.y=750;
    p.dimensions(360,720);p.relayout();require(p.scroll.y==644,"interim clamp");
    p.responsiveLayout.onTouch(MotionEvent.ACTION_DOWN);p.scroll.y=620;p.responsiveLayout.onTouch(MotionEvent.ACTION_UP);
    p.queue();drain();p.draw();require(p.pinned()&&p.scroll.y==420,"new user position620−200, not stale750−200");break;
   case "snapshotactive":
    p.resize(360,240);p.scroll.y=750;
    p.dimensions(360,720);p.relayout();p.responsiveLayout.onTouch(MotionEvent.ACTION_DOWN);p.scroll.y=620;
    p.queue();drain();p.draw();require(p.pinned()&&p.scroll.y==620,"active touch suppresses restoration");p.responsiveLayout.onTouch(MotionEvent.ACTION_UP);break;
   case "snapshotnoop":
    p.resize(360,240);p.scroll.y=400;
    p.resize(360,260);require(p.compact()&&p.scroll.y==400,"same topology no anchor");
    p.scroll.y=750;p.dimensions(360,720);p.relayout();p.queue();drain();p.draw();
    require(p.pinned()&&p.scroll.y==550,"new resize uses new snapshot after no-op");break;
   case "pendingresize":
    p.dimensions(360,240);p.relayout();p.queue();drain();
    require(p.compact()&&p.screen.observer.listeners.size()==1,"B reparent pending");
    p.dimensions(360,260);p.relayout();p.queue();drain();
    require(p.compact()&&p.screen.observer.listeners.size()==1,"B→B retains pending logical target");
    p.draw();require(p.scroll.y==275,"original pinned75 + compact200");break;
   case "pendingresizeclamp":
    p.resize(360,240);p.scroll.y=750;
    p.dimensions(360,720);p.relayout();require(p.scroll.y==644,"interim clamp before repin");
    p.queue();drain();require(p.pinned(),"repin pending");
    p.dimensions(360,800);p.relayout();require(p.scroll.y==564,"second resize clamp before pending restore");
    p.queue();drain();p.draw();require(p.pinned()&&p.scroll.y==550,"logical750−200 survives two clamps and same topology");break;
   default:throw new AssertionError(args[0]);
  }
  p.unchanged();
 }
}
'''
