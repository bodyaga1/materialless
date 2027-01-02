"""Exercise the shared state owner with frame-controlled AndroidX doubles.
The real spring engine remains AndroidX; test policy, retarget and detach contracts.
"""
from pathlib import Path
from test_beta8_ui_motion import JAVA, run
from java_source import java_block


def test_material_spring_tokens_follow_motion_preset_and_retarget(tmp_path):
    src = (JAVA / 'app/exteraless/appearance/MaterialSpring.java').read_text()
    spring = java_block(src, 'public final class MaterialSpring').replace('public final class MaterialSpring', 'static final class MaterialSpring', 1)
    preset = java_block((JAVA / 'app/exteraless/appearance/MotionPreset.java').read_text(), 'public enum MotionPreset').replace('public enum MotionPreset', 'enum MotionPreset', 1)
    tokens = (JAVA / 'com/exteragram/messenger/utils/ui/material/Material3Tokens.java').read_text()
    # Use actual shared numeric tokens, not guessed duplicate defaults.
    token_constants = '\n'.join(line for line in tokens.splitlines() if 'public static final float ' in line)
    code = '''
import java.util.*;
import java.util.function.Consumer;
class MaterialSpringProbe {
 static class Material3Tokens { TOKENS }
 PRESET
 static class MaterialMotion {
    static boolean active=true;static MotionPreset type=MotionPreset.SPRING;
    static boolean enabled(){return active;}static MotionPreset preset(){return type;}
 }
 static class View {
    interface OnAttachStateChangeListener{void onViewAttachedToWindow(View v);void onViewDetachedFromWindow(View v);}
    boolean attached=true,shown=true;
    ArrayList<OnAttachStateChangeListener> listeners=new ArrayList<>();
    boolean isAttachedToWindow(){return attached;}boolean isShown(){return shown;}
    void addOnAttachStateChangeListener(OnAttachStateChangeListener l){listeners.add(l);}
    void removeOnAttachStateChangeListener(OnAttachStateChangeListener l){listeners.remove(l);}
    void detach(){attached=false;for(var l: new ArrayList<>(listeners))l.onViewDetachedFromWindow(this);}
 }
 static class FloatValueHolder {
    float val;FloatValueHolder(float v){val=v;}float getValue(){return val;}void setValue(float v){val=v;}
 }
 static class SpringForce {
    float damping,stiffness,finalPosition;
    SpringForce(float f){finalPosition=f;}
    SpringForce setDampingRatio(float d){damping=d;return this;}SpringForce setStiffness(float s){stiffness=s;return this;}
    float getDampingRatio(){return damping;}float getStiffness(){return stiffness;}
 }
 static class SpringAnimation {
    static SpringAnimation last;
    FloatValueHolder holder; SpringForce force;float initial,velocity,target;int cancels,starts,retargets;boolean running;
    interface Update {void update(SpringAnimation animation,float value,float velocity);}
    interface End {void end(SpringAnimation animation,boolean cancelled,float value,float velocity);}
    Update update; End end;
    SpringAnimation(FloatValueHolder h){last=this;holder=h;}
    void setMinimumVisibleChange(float f){}void setSpring(SpringForce f){force=f;}SpringForce getSpring(){return force;}
    void addUpdateListener(Update u){update=u;}void addEndListener(End e){end=e;}
    boolean isRunning(){return running;}
    void setStartValue(float v){if(running)throw new Error("reset live position");initial=v;}
    void setStartVelocity(float v){if(running)throw new Error("reset live velocity");velocity=v;}
    void animateToFinalPosition(float t){target=t;if(running)retargets++;else {starts++;running=true;holder.val=initial;}}
    void cancel(){if(running){running=false;cancels++;end.end(this,true,holder.val,velocity);}}
    void tick(float v,float vel){if(running){holder.val=v;velocity=vel;update.update(this,v,vel);}}
    void finish(){tick(target,0);if(running){running=false;end.end(this,false,target,0);}}
 }
 SPRING
 static void yes(boolean v){if(!v)throw new AssertionError();}
 static void near(float v,float expected){if(Math.abs(v-expected)>.01f)throw new AssertionError(v+" != "+expected);}
 public static void main(String[] args){
    for(var speed: MaterialSpring.Speed.values()) {
      var f=MaterialSpring.force(speed,false);var fx=MaterialSpring.force(speed,true);
      near(f.damping,speed==MaterialSpring.Speed.FAST?.6f:.8f);near(fx.damping,1);
      near(f.stiffness,speed==MaterialSpring.Speed.FAST?800:speed==MaterialSpring.Speed.DEFAULT?380:200);
      near(fx.stiffness,speed==MaterialSpring.Speed.FAST?3800:speed==MaterialSpring.Speed.DEFAULT?1600:800);
    }
    MaterialMotion.type=MotionPreset.SMOOTH;near(MaterialSpring.force(MaterialSpring.Speed.FAST,false).damping,1);
    yes(MaterialSpring.force(MaterialSpring.Speed.FAST,false).stiffness<800);
    MaterialMotion.type=MotionPreset.FAST;yes(MaterialSpring.force(MaterialSpring.Speed.FAST,false).stiffness>800);
    MaterialMotion.type=MotionPreset.SPRING;
    View v=new View();ArrayList<Float> frames=new ArrayList<>();MaterialSpring s=new MaterialSpring(v,MaterialSpring.Speed.FAST,false,0,frames::add);
    SpringAnimation a=SpringAnimation.last;
    s.animateTo(1);yes(a.running && a.starts==1 && v.listeners.size()==1);a.tick(.4f,3);
    s.animateTo(0);yes(a.retargets==1 && a.cancels==0 && a.velocity==3 && s.value()==.4f);
    s.animateTo(0);yes(a.retargets==1);a.tick(-.05f,-.2f);yes(s.value()==0);a.tick(.02f,0);a.finish();
    yes(s.value()==0 && v.listeners.size()==0);
    s.animateTo(1);a.tick(1.05f,1);yes(s.value()==1);v.detach();yes(!a.running&&v.listeners.size()==0&&s.value()==1);
    v.attached=true; s.setDetachedAction(()->s.snapTo(0));s.animateTo(0);a.tick(.6f,1);v.detach();yes(s.value()==0&&!a.running);v.attached=true;s.setDetachedAction(null);s.snapTo(1);s.animateTo(0);a.tick(.6f,1); MaterialMotion.active=false;a.tick(.5f,1);yes(!a.running&&s.value()==0&&v.listeners.isEmpty());
    s.animateTo(1);yes(s.value()==1&&!a.running);MaterialMotion.active=true;
    s.animateTo(0);a.tick(.35f,-1);s.cancel();near(s.value(),.35f);yes(!a.running&&v.listeners.isEmpty());
    s.animateTo(1);near(a.initial,.35f);a.finish();yes(s.value()==1&&v.listeners.isEmpty());
    v.shown=false;s.animateTo(0);yes(s.value()==0&&!a.running);
    for(float f:frames)yes(f>=0&&f<=1);
 }
}
'''.replace('TOKENS',token_constants).replace('PRESET',preset).replace('\n SPRING\n','\n'+spring+'\n')
    run(tmp_path,'MaterialSpringProbe',code)
