"""Exercise the shared shape drawable's press/release behavior and row propagation wiring."""
from java_source import java_block
from test_beta8_ui_motion import JAVA, run


def test_held_shape_turns_only_its_background_and_resets(tmp_path):
    source = (JAVA / 'app/exteraless/settingslist/ExpressiveSettings.java').read_text()
    drawable = java_block(source, 'static final class SectionShapeDrawable')
    code = r'''
class HeldShape {
 static class android { static class R { static class attr { static int state_pressed=1,state_enabled=2; } } }
 static class StateSet {static boolean stateSetMatches(int[] wanted,int[] actual){for(int w:wanted){boolean found=false;for(int a:actual)found|=w==a;if(!found)return false;}return true;}}
 static class MaterialMotion { static boolean active=true;static Object ROUTE_EASING;static boolean enabled(){return active;}static MaterialMotion preset(){return new MaterialMotion();}float pressDepth(float d){return d;}static long duration(int d){return active?d:0;}static Object easing(Object o){return o;}}
 static class View { boolean attached=true; boolean isAttachedToWindow(){return attached;} }
 static class Paint {static final int ANTI_ALIAS_FLAG=1;Paint(int i){}void setColor(int i){}void setAlpha(int a){}void setColorFilter(ColorFilter f){}}
 static class PixelFormat{static final int TRANSLUCENT=-3;}static class ColorFilter{}
 static class Rect{float exactCenterX(){return 50;}float exactCenterY(){return 50;}int width(){return 100;}int height(){return 100;}}
 static class RectF{float left=-5,top=-5,right=105,bottom=105;}
 static class Matrix{float angle;void setRotate(float a,float x,float y){angle=a;}}
 static class Path{float angle;void transform(Matrix m,Path p){p.angle=m.angle;}void computeBounds(RectF r,boolean e){}}
 static class Canvas{float angle,scale=1f;int saves,restores;int save(){return ++saves;}void scale(float x,float y,float a,float b){scale=x;}void drawPath(Path p,Paint paint){angle=p.angle;}void restoreToCount(int count){restores++;}}
 static class Drawable{boolean visible=true;View host=new View();Object getCallback(){return host;}boolean isVisible(){return visible;}public boolean setVisible(boolean v,boolean r){visible=v;return true;}public void jumpToCurrentState(){}void invalidateSelf(){}Rect getBounds(){return new Rect();}public boolean isStateful(){return false;}protected boolean onStateChange(int[] s){return false;}protected void onBoundsChange(Rect b){}public void draw(Canvas c){}public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return 0;}}
 static class ValueAnimator{
  static int running;float from,to,v;boolean active;long duration;interface Listener{void update(ValueAnimator a);}Listener l;
  static ValueAnimator ofFloat(float f,float t){ValueAnimator a=new ValueAnimator();a.from=f;a.to=t;a.v=f;return a;}
  void setDuration(long d){duration=d;}void setInterpolator(Object o){}void addUpdateListener(Listener l){this.l=l;}void start(){active=true;running++;}void cancel(){if(active){running--;active=false;}}
  Object getAnimatedValue(){return v;}void tick(float p){if(!active)return;v=from+(to-from)*p;l.update(this);if(p==1)cancel();}
 }
 static void sectionIconShape(Path path,float cx,float cy,float radius,int outline){}
 DRAWABLE
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  int[] press={1,2}, release={2}, disabled={1};
  SectionShapeDrawable one=new SectionShapeDrawable(20), two=new SectionShapeDrawable(5);
  check(one.isStateful());one.onStateChange(press);ValueAnimator old=one.rotationAnimator;
  check(old.duration==180 && old.from==0 && old.to==40 && ValueAnimator.running==1);
  old.tick(.5f);Canvas frame=new Canvas();one.draw(frame);check(frame.angle==20 && frame.scale<1f && frame.restores==1);check(two.rotation==0 && two.rotationAnimator==null);
  one.onStateChange(press);check(one.rotationAnimator==old); // held state doesn't restart
  one.onStateChange(release);check(!old.active && one.rotationAnimator.from==20 && one.rotationAnimator.to==0 && one.rotationAnimator.duration==260);
  one.rotationAnimator.tick(.5f);check(one.rotation==10);one.onStateChange(press);check(one.rotationAnimator.from==10 && ValueAnimator.running==1);
  one.rotationAnimator.tick(1f);check(one.rotation==40 && ValueAnimator.running==0);
  one.onStateChange(release);one.rotationAnimator.tick(1f);check(one.rotation==0);
  one.onStateChange(press);one.rotationAnimator.tick(.5f);one.setVisible(false,false);check(one.rotation==0 && one.targetRotation==0 && ValueAnimator.running==0);
  one.setVisible(true,false);one.onStateChange(press);one.rotationAnimator.tick(.5f);one.jumpToCurrentState();check(one.rotation==0 && ValueAnimator.running==0);
  one.onStateChange(press);one.rotationAnimator.tick(.5f);MaterialMotion.active=false;one.rotationAnimator.tick(.6f);check(one.rotation==0 && ValueAnimator.running==0);one.onStateChange(release);one.onStateChange(press);check(one.rotationAnimator==null);
  MaterialMotion.active=true;one.onStateChange(disabled);check(one.rotationAnimator==null);one.host.attached=false;one.onStateChange(press);check(one.rotationAnimator==null);
  SectionShapeDrawable circle=new SectionShapeDrawable(0);circle.onStateChange(press);check(circle.rotationAnimator==null);
 }
}
'''.replace('DRAWABLE', drawable.replace('@NonNull ', ''))
    run(tmp_path, 'HeldShape', code)


def test_shared_shape_follows_existing_press_and_recycler_cancellation():
    settings = JAVA / 'app/exteraless/settingslist'
    preference = (settings / 'ExpressivePreference.java').read_text()
    root = (settings / 'ExpressiveSettings.java').read_text()
    about = (settings / 'ExpressiveAbout.java').read_text()
    recycler = (JAVA / 'org/telegram/ui/Components/RecyclerListView.java').read_text()
    assert 'body.setDuplicateParentStateEnabled(true)' in preference
    assert 'badge.setDuplicateParentStateEnabled(true)' in preference
    assert 'view.setDuplicateParentStateEnabled(true)' in java_block(root, 'private final class Badge')
    assert 'line.setDuplicateParentStateEnabled(true)' in java_block(about, 'private Row row(')
    assert 'column.setDuplicateParentStateEnabled(true)' in java_block(about, 'private Tile tile(')
    assert 'child.setPressed(pressed)' in java_block(recycler, 'protected void onChildPressed(')
    assert 'onChildPressed(currentChildView, 0, 0, false)' in java_block(recycler, 'public void cancelClickRunnables(')
    assert 'child.setPressed(false)' in java_block(recycler, 'public void onChildDetachedFromWindow(')
    assert 'child.jumpDrawablesToCurrentState()' in java_block(recycler, 'public void onChildDetachedFromWindow(')
    assert 'if (!TextUtils.equals(lastBoundSettingKey, settingKey)) setPressed(false)' in preference
