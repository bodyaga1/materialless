"""Exercise the full morph view with a controllable animator and window lifecycle."""
from pathlib import Path
import re
from test_beta7_regressions import run, JAVA


def test_morph_retargeting_reduced_motion_and_window_lifecycle(tmp_path):
    source = (JAVA / 'app/exteraless/settingslist/MorphingBadgeView.java').read_text()
    source = re.sub(r'^(?:package|import) .*?;\n', '', source, flags=re.M)
    source = source.replace('public final class MorphingBadgeView', 'final class MorphingBadgeView').replace('android.os.SystemClock', 'SystemClock')
    stubs = '''
import java.util.function.Consumer;
class Context{} class Canvas{int turns;int save(){return 1;}void restoreToCount(int n){}void rotate(float a,float x,float y){turns++;}void drawPath(Path p,Paint c){}}
class SystemClock{static long uptimeMillis(){return 4000;}}
class Paint{static int ANTI_ALIAS_FLAG=1;Paint(int f){}void setColor(int c){}}
class Path{void rewind(){}void moveTo(float x,float y){}void lineTo(float x,float y){}void close(){}}
class FrameLayout{
 static int VISIBLE=0;boolean attached;int visibility;
 FrameLayout(Context c){}void setWillNotDraw(boolean b){}void invalidate(){}
 boolean isAttachedToWindow(){return attached;}int getWindowVisibility(){return visibility;}
 int posts;boolean focused=true;
 boolean isShown(){return attached&&visibility==0;}boolean hasWindowFocus(){return focused;}
 void postInvalidateDelayed(int n){posts++;}public void onWindowFocusChanged(boolean f){focused=f;}
 int getWidth(){return 72;}int getHeight(){return 72;}
 protected void onAttachedToWindow(){attached=true;}protected void onDetachedFromWindow(){attached=false;}
 protected void onWindowVisibilityChanged(int v){visibility=v;}protected void onDraw(Canvas c){}
}
class MaterialMotion{static boolean enabled=true;static boolean enabled(){return enabled;}}
class CubicBezierInterpolator{static Object EASE_OUT_QUINT=new Object();}
class ValueAnimator{
 static int INFINITE=-1,REVERSE=2,starts,cancels;static ValueAnimator last;
 Consumer<ValueAnimator> update;boolean running;float value;int duration;
 static ValueAnimator ofFloat(float a,float b){last=new ValueAnimator();return last;}
 void setDuration(int n){duration=n;}void setRepeatCount(int n){}void setRepeatMode(int n){}void setInterpolator(Object i){}
 void addUpdateListener(Consumer<ValueAnimator> c){update=c;}
 void start(){running=true;starts++;}void cancel(){running=false;cancels++;}
 Object getAnimatedValue(){return value;}void tick(float f){value=f;if(running)update.accept(this);}
}
'''
    test = '''
public class MorphLifecycle {
 static float[] radii(MorphingBadgeView v)throws Exception{
  var f=MorphingBadgeView.class.getDeclaredField("radii");f.setAccessible(true);return ((float[])f.get(v)).clone();
 }
 static void eq(float[] a,float[] b){for(int i=0;i<a.length;i++)if(Math.abs(a[i]-b[i])>.0001)throw new AssertionError("Morph jumped");}
 public static void main(String[] args)throws Exception{
  MorphingBadgeView v=new MorphingBadgeView(new Context());v.onAttachedToWindow();
  float[] idle=radii(v);v.setStatus(1,true);ValueAnimator check=ValueAnimator.last;
  if(check.duration>250)throw new AssertionError("Morph should be quick");check.tick(.4f);
  float[] midpoint=radii(v);v.setColor(0xff112233);v.setStatus(1,true);
  eq(midpoint,radii(v));if(ValueAnimator.starts!=1)throw new AssertionError("Refresh restarted animation");
  v.setStatus(2,true);eq(midpoint,radii(v));if(check.running)throw new AssertionError("Previous animator not cancelled");
  ValueAnimator.last.tick(1);float[] available=radii(v);boolean changed=false;
  for(int i=0;i<idle.length;i++){changed|=Math.abs(idle[i]-available[i])>.01;if(available[i]<.7||available[i]>1)throw new AssertionError("Shape outside bounds");}
  if(!changed)throw new AssertionError("Available update must have a distinct outline");
  MaterialMotion.enabled=false;int count=ValueAnimator.starts;v.setStatus(0,true);eq(idle,radii(v));
  if(ValueAnimator.starts!=count)throw new AssertionError("Reduced motion animated");
  MaterialMotion.enabled=true;MorphingBadgeView about=new MorphingBadgeView(new Context());about.setAmbient(true);about.onAttachedToWindow();
  float[] aboutIdle=radii(about);int starts=ValueAnimator.starts;Canvas canvas=new Canvas();about.onDraw(canvas);
  if(canvas.turns!=1||about.posts!=1||ValueAnimator.starts!=starts)throw new AssertionError("About should rotate one outline");eq(aboutIdle,radii(about));
  about.onWindowVisibilityChanged(8);canvas=new Canvas();int posts=about.posts;about.onDraw(canvas);
  if(canvas.turns!=0||about.posts!=posts)throw new AssertionError("Hidden window animating");
  about.onWindowVisibilityChanged(0);canvas=new Canvas();about.onDraw(canvas);if(canvas.turns!=1)throw new AssertionError("Rotation did not resume");
  MaterialMotion.enabled=false;canvas=new Canvas();posts=about.posts;about.onDraw(canvas);if(canvas.turns!=0||about.posts!=posts)throw new AssertionError("Reduced motion spinning");
  MaterialMotion.enabled=true;about.setStatus(1,true);ValueAnimator pending=ValueAnimator.last;about.onDetachedFromWindow();if(pending.running)throw new AssertionError("Detached animator retained");
 }
}
'''
    run(tmp_path, 'MorphLifecycle', stubs + source + test)
