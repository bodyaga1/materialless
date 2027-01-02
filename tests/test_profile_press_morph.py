"""Exercise the actual shared press progress, radius interpolation and relevant UI wiring."""
from java_source import java_block
from test_beta8_ui_motion import JAVA, run


def test_profile_press_shape_transitions_and_fast_taps(tmp_path):
    morph = (JAVA / 'app/exteraless/appearance/PressMorph.java').read_text()
    radius = java_block(morph, 'public static float radius(') + '\n' + java_block(morph, 'public static float groupedRadius(')
    progress = java_block(morph, 'public static final class Progress')
    surface = java_block(morph, 'public static final class Surface')
    code = r'''
import java.util.Arrays;
class PressProbe {
 static class android {static class graphics {static class drawable {static class Drawable extends PressProbe.Drawable {}}}static class R {static class attr {static final int state_enabled=1,state_pressed=2,state_focused=3;}}}
 static class Color {static int alpha(int c){return c>>>24;}}
 static class Outline {}
 static class AndroidUtilities {static float dpf2(float x){return x;}}
 static class StateSet {static boolean stateSetMatches(int[] pattern,int[] state){
  for(int wanted:pattern){boolean found=false;for(int actual:state)if(actual==wanted)found=true;if(!found)return false;}return true;}}
 static class Drawable {}
 static class GradientDrawable extends Drawable {
  float radius;int color;float[] corners;
  void setCornerRadius(float r){radius=r;}void setCornerRadii(float[] r){corners=r.clone();}
  void setColor(int c){color=c;} ColorStateList getColor(){return new ColorStateList(color);}
  void getOutline(Outline o){}
 }
 static class ColorStateList {int color; ColorStateList(int c){color=c;}int getDefaultColor(){return color;}}
 static class LayerDrawable extends Drawable {
  Drawable[] layers;LayerDrawable(Drawable[] d){layers=d;}Drawable getDrawable(int i){return layers[i];}
  void getOutline(Outline o){}boolean isStateful(){return false;}protected boolean onStateChange(int[] s){return false;}
  boolean setVisible(boolean visible,boolean restart){return true;}void jumpToCurrentState(){}void invalidateSelf(){}
 }
 static class MaterialMotion {
  static boolean active=true;
  static boolean enabled(){return active;} static int duration(int d){return d;}
  static Object ROUTE_EASING;static Object easing(Object o){return o;}
 }
 static class View { boolean attached=true,shown=true;
  boolean isAttachedToWindow(){return attached;}boolean isShown(){return shown;}
  Drawable background; Drawable getBackground(){return background;}void invalidateOutline(){}
 }
 static class MaterialSpring {
  enum Speed {FAST,DEFAULT,SLOW}
  static MaterialSpring latest;float value,target;boolean running;int retargets;java.util.function.Consumer<Float> onFrame;Runnable detached;
  MaterialSpring(View owner,Speed speed,boolean effects,float initial,java.util.function.Consumer<Float> frame){latest=this;value=target=initial;onFrame=frame;}
  void setDetachedAction(Runnable a){detached=a;}
  void animateTo(float to){if(running)retargets++;target=to;running=true;}
  void snapTo(float to){running=false;target=to;if(value!=to){value=to;onFrame.accept(to);}}
  void cancel(){snapTo(value);}
  void tick(float v){if(running){value=v;onFrame.accept(v);}}
 }
 static class ValueAnimator {
  static ValueAnimator latest;boolean running;float[] frames;float value;Listener listener;long duration;
  interface Listener {void update(ValueAnimator a);}
  static ValueAnimator ofFloat(float... values){ValueAnimator a=new ValueAnimator();a.frames=values;latest=a;return a;}
  void setDuration(long d){duration=d;}void setInterpolator(Object o){}
  void addUpdateListener(Listener l){listener=l;}void start(){running=true;}void cancel(){running=false;}
  Object getAnimatedValue(){return value;}
  void tick(float v){if(running){value=v;listener.update(this);}}
 }
 RADIUS
 PROGRESS
 SURFACE
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args) {
  check(radius(26,13,0)==26 && radius(26,13,1)==13);
  check(radius(7,13,1)==7 && radius(26,13,.5f)==19.5f);
  check(radius(26,13,-1)==26 && radius(26,13,2)==13);
  View host=new View();int[] invalidate={0}; Progress p=new Progress(host,()->invalidate[0]++);
  p.setPressed(true);ValueAnimator down=ValueAnimator.latest;
  check(down.duration==110 && down.frames[1]==1);down.tick(.5f);
  check(p.value()==.5f && invalidate[0]==1);
  p.setPressed(true);check(ValueAnimator.latest==down);
  p.setPressed(false);ValueAnimator up=ValueAnimator.latest;
  check(!down.running && up.frames[0]==.5f && up.frames[1]==0);
  up.tick(0);check(p.value()==0);
  p.setPressed(true);p.setPressed(false);up=ValueAnimator.latest;
  check(up.frames.length==3 && up.frames[1]>.3f && up.frames[2]==0);
  up.tick(.35f);check(radius(26,13,p.value())<26);
  p.setPressed(true);down=ValueAnimator.latest;
  check(!up.running && down.frames[0]==.35f);
  down.tick(.8f);host.attached=false;down.tick(.9f);
  check(p.value()==0 && !down.running);
  host.attached=true;MaterialMotion.active=false;p.setPressed(true);
  check(p.value()==0 && !down.running);
  MaterialMotion.active=true;p.setPressed(true);down=ValueAnimator.latest;
  host.shown=false;down.tick(.5f);check(!down.running && p.value()==0);

  View button=new View();Surface shape=Surface.flat(button,0xff121212,0xffffffff,13,26);button.background=shape;
  check(shape.body.color==0xff121212 && shape.stateLayer.color==0x00ffffff);
  shape.onStateChange(new int[]{1,2});down=ValueAnimator.latest;down.tick(.5f);
  check(shape.body.radius==19.5f && Color.alpha(shape.stateLayer.color)==10);
  check(Surface.flat(button,0xff181818,0xffffffff,13,26)==shape);
  check(shape.body.color==0xff181818 && shape.value()==.5f && ValueAnimator.latest==down);
  shape.jumpToCurrentState();check(shape.value()==.5f && down.running);
  shape.onStateChange(new int[]{1});up=ValueAnimator.latest;up.tick(0);
  check(shape.body.radius==26 && Color.alpha(shape.stateLayer.color)==0);
  shape.onStateChange(new int[]{1,2});down=ValueAnimator.latest;down.tick(.5f);
  shape.setVisible(false,false);check(shape.value()==0 && Color.alpha(shape.stateLayer.color)==0);
  MaterialMotion.active=false;shape.onStateChange(new int[]{1,2});
  check(shape.body.radius==26 && Color.alpha(shape.stateLayer.color)==20);
  shape.onStateChange(new int[]{1});check(Color.alpha(shape.stateLayer.color)==0);

  MaterialMotion.active=true;
  View menu=new View();
  Surface middle=Surface.grouped(menu,0xff121212,0xffffffff,13,4,4,4,4);menu.background=middle;
  check(middle.body.corners[0]==4);
  middle.onStateChange(new int[]{1,2});MaterialSpring connected=MaterialSpring.latest;connected.tick(.5f);
  check(middle.body.corners[0]==8.5f&&middle.stateLayer.corners[0]==8.5f);
  middle.onStateChange(new int[]{1});check(connected.target==0&&connected.retargets==1&&middle.value()==.5f);
  connected.tick(0);check(middle.body.corners[0]==4);
  middle.onStateChange(new int[]{1,2});connected.tick(1);check(middle.body.corners[0]==13);
  connected.detached.run();check(middle.value()==0&&middle.body.corners[0]==4);
  middle.onStateChange(new int[]{1,2});check(connected.target==1);middle.onStateChange(new int[]{1});up=ValueAnimator.latest;
  check(up.frames.length==3&&up.frames[1]==.35f);up.tick(.35f);
  middle.onStateChange(new int[]{1,2});check(!up.running&&connected.value==.35f&&connected.target==1);
  connected.tick(1);middle.setVisible(false,false);check(middle.value()==0&&middle.body.corners[0]==4);
  View text=new View();Surface cancel=Surface.flat(text,0,0xffaabbcc,13,20);text.background=cancel;
  check(Color.alpha(cancel.stateLayer.color)==0);
  cancel.onStateChange(new int[]{1,3});
  check(Color.alpha(cancel.stateLayer.color)>0&&cancel.body.color==0);
  cancel.onStateChange(new int[]{1});check(Color.alpha(cancel.stateLayer.color)==0);
  MaterialMotion.active=false;cancel.onStateChange(new int[]{1,2});
  check(cancel.body.radius==20&&Color.alpha(cancel.stateLayer.color)>0);
  cancel.onStateChange(new int[]{1});check(Color.alpha(cancel.stateLayer.color)==0);

 }
}
'''.replace('RADIUS', radius).replace('PROGRESS', progress).replace('SURFACE', surface.replace('android.graphics.drawable.Drawable[]', 'Drawable[]'))
    run(tmp_path, 'PressProbe', code)


def test_native_state_layer_and_custom_pills_share_the_press_morph():
    base = JAVA / 'app/exteraless'
    settings = (base / 'settingslist/ExpressiveSettings.java').read_text()
    profile = (base / 'settingslist/ExpressiveProfile.java').read_text()
    music = (base / 'components/ProfileMusicCard.java').read_text()
    audio = (base / 'components/ProfileAudioBadge.java').read_text()
    pill = (JAVA / 'org/telegram/ui/Components/ProfileMusicView.java').read_text()
    balance = (JAVA / 'org/telegram/ui/Components/ProfileBalanceView.java').read_text()
    activity = (JAVA / 'org/telegram/ui/ProfileActivity.java').read_text()
    helper = (base / 'appearance/PressMorph.java').read_text()
    actions = java_block(settings, 'private void applyProfileActionColors()')
    assert 'applyProfileActionSurface(accountsButton' in actions and 'applyProfileActionSurface(editButton' in actions
    assert 'applyProfileActionSurface(cameraButton' in actions
    assert 'ProfileActionGroup.surface(button, bg, ink' in java_block(profile, 'private void syncPrimaryActions()')
    group = (base / 'settingslist/ProfileActionGroup.java').read_text()
    assert 'PressMorph.Surface.grouped(button' in group and 'PressMorph.Surface.flat(button' in group
    assert 'new ProfileMusicView(context, resourcesProvider, R.drawable.msg_emoji_gem)' in activity
    assert 'class ProfileBalanceView extends ProfileMusicView' in balance
    touch = java_block(pill, 'public boolean dispatchTouchEvent(')
    assert 'setPillPressed(inside)' in touch and 'setPillPressed(false, click)' in touch
    assert 'performClick()' in touch and 'ACTION_CANCEL' in touch
    assert 'performLongClick()' in pill and 'pressMorph.reset()' in pill
    assert 'drawRoundRect(rect, corner, corner, backgroundPaint)' in pill
    assert 'clipPath.addRoundRect(rect, corner, corner' in pill
    assert 'PressMorph.Surface(cardLayout, background' in music
    assert 'playback.setPressMorph(pressShape.value())' in music
    assert 'cardLayout.setOnClickListener' in music and 'cardLayout.setOnLongClickListener' in music
    assert 'drawRoundRect(-22, -22, 22, 22, corner, corner, paint)' in audio
    assert 'extends LayerDrawable' in helper and 'state_pressed' in helper and 'state_enabled' in helper
    assert 'host.invalidateOutline()' in helper and 'progress.reset()' in helper

    assert 'RippleDrawable' not in helper
    assert 'current.body.setColor(fill)' in helper and 'return current;' in helper
    assert 'Arrays.equals(current.normalDp, normalDp)' in helper
    assert 'stateLayer.setCornerRadius(current[0])' in helper
    assert 'stateLayer.setCornerRadii(current)' in helper
    assert 'Color.alpha(stateColor) * opacity' in helper
    assert '0x14000000' in helper
    assert all(f'press({name});' not in settings for name in ('cameraButton', 'accountsButton', 'editButton'))
    assert 'pressFeedback(button)' not in java_block(profile, 'private LinearLayout pill(')
    assert 'isMaterial() ? 1f : bounce.getScale' in pill
