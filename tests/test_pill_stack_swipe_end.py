"""Actual PillStack gesture, transform and selection code with synthetic local views."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/pillstack/PillStackView.java"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    root = tmp_path_factory.mktemp("pill-swipe-end")
    source = SOURCE.read_text()
    methods = "\n".join(java_block(source, signature) for signature in (
        "public void addPill(", "private void resetGesture(", "protected void onDetachedFromWindow(",
        "public void setCurrentIndex(", "public void onVisibilityAggregated(",
        "public boolean onTouchEvent(", "private boolean settleAnimation(",
        "private void handleSwipeProgress(", "private void finishSwipe(", "private void applyProgress(",
        "private void animateToNextPill(", "private void cancelSwipe(",
    ))
    long_press = java_block(source, "private final Runnable longPressRunnable = () -> {") + ";"
    harness = root / "PillSwipeEndProbe.java"
    harness.write_text(r'''
import java.util.*;

class MotionEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;
    final int action;
    final float y;
    MotionEvent(int action,float y){this.action=action;this.y=y;}
    int getActionMasked(){return action;}
    float getRawX(){return 50;}float getRawY(){return y;}
    float getX(){return 50;}float getY(){return y;}
}
class Host {
    boolean onTouchEvent(MotionEvent event){return false;}
    void onVisibilityAggregated(boolean visible){}
    protected void onDetachedFromWindow(){}
}
class PillSwipeEndProbe extends Host {
    static final int GONE=8,VISIBLE=0;
    static class PillStackConfig {
        static boolean loop;
        static int saved=-1,saves;
        static boolean infiniteScrolling(){return loop;}
        static void saveLastActivePillId(int id){saved=id;saves++;}
    }
    static class MaterialMotion {static boolean animated=true;static boolean enabled(){return animated;}}
    static class CubicBezierInterpolator {static final Object EASE_OUT_QUINT=new Object();}
    static class ViewConfiguration {static int getLongPressTimeout(){return 500;}}
    static class BasePill {
        final int id;
        int visibility=VISIBLE,selects,unselects,clicks,holds;
        boolean active,pressed;
        float alpha=1,scaleX=1,scaleY=1,y;
        BasePill(int id){this.id=id;}
        void onStackVisibilityChanged(boolean active){this.active=active;}
        void onPillSelected(){selects++;}
        void onPillUnselected(){unselects++;}
        int getPillId(){return id;}
        boolean onPillLongClicked(){holds++;return true;}
        void onPillClicked(){clicks++;}
        void setVisibility(int n){visibility=n;}int getVisibility(){return visibility;}
        void setAlpha(float n){alpha=n;}
        void setScaleX(float n){scaleX=n;}void setScaleY(float n){scaleY=n;}
        void setTranslationY(float n){y=n;}
        void setPressed(boolean n){pressed=n;}
        void drawableHotspotChanged(float x,float y){}
    }
    static class Animator{}
    static class AnimatorListenerAdapter {
        public void onAnimationCancel(Animator animation){}
        public void onAnimationEnd(Animator animation){}
    }
    interface Update {void frame(ValueAnimator a);}
    static class ValueAnimator extends Animator {
        final float from,to;
        float value;
        boolean started;
        Update update;
        AnimatorListenerAdapter listener;
        ValueAnimator(float from,float to){this.from=from;this.to=to;}
        static ValueAnimator ofFloat(float from,float to){return new ValueAnimator(from,to);}
        void setDuration(long n){}
        void setInterpolator(Object value){}
        void addUpdateListener(Update update){this.update=update;}
        void addListener(AnimatorListenerAdapter listener){this.listener=listener;}
        Object getAnimatedValue(){return value;}
        boolean isStarted(){return started;}
        void start(){started=true;send(from);}
        void send(float value){this.value=value;update.frame(this);}
        void end(){if(!started)return;send(to);started=false;listener.onAnimationEnd(this);}
        void cancel(){if(!started)return;started=false;listener.onAnimationCancel(this);listener.onAnimationEnd(this);}
    }
    static class Parent {void requestDisallowInterceptTouchEvent(boolean disallow){}}
    final Parent parent=new Parent();
    Parent getParent(){return parent;}
    final List<BasePill> pills=new ArrayList<>();
    final float touchSlop=8f;
    int currentIndex;
    ValueAnimator currentAnimator;
    float currentSwipeProgress;
    boolean isSwiping,isSwipingUp,maybeClick,longClickPerformed;
    float startX,startY;
    boolean stackOnScreen=true;
    Runnable pendingHold;
    int haptics;
    int getHeight(){return 100;}
    void addView(BasePill pill){}
    void requestLayout(){}
    void removeCallbacks(Runnable action){if(pendingHold==action)pendingHold=null;}
    void postDelayed(Runnable action,long delay){pendingHold=action;}
    boolean performHapticFeedback(int code){haptics++;return true;}
''' + long_press + "\n" + methods + r'''
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    static void near(float actual,float expected,String label){check(Math.abs(actual-expected)<.001f,label+": "+actual+" != "+expected);}
    PillSwipeEndProbe(int initial,boolean loop,boolean animated){
        MaterialMotion.animated=animated;PillStackConfig.loop=loop;
        PillStackConfig.saved=-1;PillStackConfig.saves=0;
        for(int i=0;i<3;i++)addPill(new BasePill(i+10));
        setCurrentIndex(initial);
        for(BasePill pill:pills)pill.selects=pill.unselects=0;
    }
    void touch(int action,float y){check(onTouchEvent(new MotionEvent(action,y)),"touch rejected");}
    void move(boolean up,float progress){
        touch(MotionEvent.ACTION_DOWN,90);
        touch(MotionEvent.ACTION_MOVE,up?60:120); // establishes drag anchor
        touch(MotionEvent.ACTION_MOVE,startY+(up?-progress:progress));
    }
    void up(float dy){touch(MotionEvent.ACTION_UP,startY+dy);}
    void finish(){if(currentAnimator!=null)currentAnimator.end();}
    void activeOnly(int wanted){
        for(int i=0;i<pills.size();i++)check(pills.get(i).active==(stackOnScreen&&i==wanted),"timer changed for slot "+i);
    }
    void settled(int slot,int saves){
        check(currentIndex==slot,"selected slot "+currentIndex+" expected "+slot);
        check(PillStackConfig.saves==saves && (saves==0 || PillStackConfig.saved==slot+10),"wrong persisted selection in synthetic sink");
        activeOnly(slot);
        for(int i=0;i<pills.size();i++)check(pills.get(i).visibility==(i==slot?VISIBLE:GONE),"stale visible pill "+i);
        BasePill current=pills.get(slot);
        near(current.y,0,"settled offset");near(current.scaleX,1,"settled scale X");
        near(current.scaleY,1,"settled scale Y");near(current.alpha,1,"settled alpha");
        check(pendingHold==null && !current.pressed,"settled gesture hold/press");
    }
    void previewGeometry(int slot,int neighbor,float dy){
        BasePill current=pills.get(slot);
        float progress=Math.min(1f,Math.abs(dy)/100f);
        near(currentSwipeProgress,progress,"stale swipe progress");
        near(current.y,dy,"stale release offset");
        near(current.scaleX,1-.2f*progress,"release scale");
        near(current.alpha,1-progress,"release alpha");
        check(pills.get(neighbor).visibility==VISIBLE,"wrong incoming neighbor");
        for(int i=0;i<pills.size();i++)if(i!=slot&&i!=neighbor)check(pills.get(i).visibility==GONE,"stale opposite neighbor");
        activeOnly(slot);
    }
    static void run(String scenario){
        PillSwipeEndProbe p;
        switch(scenario){
        case "reverse-middle":
            p=new PillSwipeEndProbe(1,false,true);
            p.move(true,70);p.up(55);
            p.previewGeometry(1,0,55);
            p.finish();p.settled(0,1);
            check(p.pills.get(1).unselects==1&&p.pills.get(0).selects==1,"selection callbacks");
            break;
        case "reverse-first-blocked":
            p=new PillSwipeEndProbe(0,false,true);
            p.move(true,80);p.up(50);
            check(p.currentAnimator.to==0,"first blocked edge committed");
            near(p.pills.get(0).scaleX,1,"blocked edge retained shrink");
            p.activeOnly(0);p.finish();p.settled(0,0);
            break;
        case "reverse-last-blocked":
            p=new PillSwipeEndProbe(2,false,true);
            p.move(false,80);p.up(-50);
            check(p.currentAnimator.to==0,"last blocked edge committed");
            near(p.pills.get(2).scaleY,1,"blocked edge retained shrink");
            p.activeOnly(2);p.finish();p.settled(2,0);
            break;
        case "blocked-move":
            p=new PillSwipeEndProbe(0,false,true);
            p.move(true,80);p.touch(MotionEvent.ACTION_MOVE,p.startY+25);
            near(p.pills.get(0).scaleX,1,"blocked reversal scale X");
            near(p.pills.get(0).scaleY,1,"blocked reversal scale Y");
            near(p.pills.get(0).alpha,1,"blocked reversal alpha");
            check(p.pills.get(1).visibility==GONE,"opposite preview leaked");
            p.touch(MotionEvent.ACTION_CANCEL,p.startY+25);p.finish();p.settled(0,0);
            break;
        case "same-direction-threshold":
            p=new PillSwipeEndProbe(1,false,true);
            p.move(true,10);p.up(-50);
            p.previewGeometry(1,2,-50);
            near(p.currentAnimator.from,.5f,"return animation starts at stale MOVE");
            p.finish();p.settled(2,1);
            break;
        case "below-threshold":
            p=new PillSwipeEndProbe(1,false,true);
            p.move(true,80);p.up(-10);
            p.previewGeometry(1,2,-10);
            check(p.currentAnimator.to==0,"below threshold committed");
            p.finish();p.settled(1,0);
            break;
        case "exact-threshold":
            p=new PillSwipeEndProbe(1,false,true);
            p.move(true,50);p.up(-25);
            check(p.currentAnimator.to==0,"strict threshold changed");
            p.finish();p.settled(1,0);
            break;
        case "reverse-wrap":
            p=new PillSwipeEndProbe(0,true,true);
            p.move(true,80);p.up(60);
            p.previewGeometry(0,2,60);
            p.finish();p.settled(2,1);
            break;
        case "usual-wrap":
            p=new PillSwipeEndProbe(2,true,true);
            p.move(true,75);p.up(-75);
            p.finish();p.settled(0,1);
            break;
        case "reduced-reverse":
            p=new PillSwipeEndProbe(1,false,false);
            p.move(true,60);p.up(60);
            p.settled(0,1);check(p.currentAnimator==null,"reduced motion created animator");
            break;
        case "reduced-blocked":
            p=new PillSwipeEndProbe(0,false,false);
            p.move(true,60);p.up(60);
            p.settled(0,0);check(p.currentAnimator==null,"reduced motion created animator");
            break;
        case "cancel":
            p=new PillSwipeEndProbe(1,false,true);
            p.move(true,80);p.touch(MotionEvent.ACTION_CANCEL,p.startY+50);
            p.finish();p.settled(1,0);
            break;
        case "cancel-reduced":
            p=new PillSwipeEndProbe(1,false,false);
            p.move(true,80);p.touch(MotionEvent.ACTION_CANCEL,p.startY+50);
            p.settled(1,0);check(p.currentAnimator==null,"cancel animated under reduced motion");
            break;
        case "hidden-cancel":
            p=new PillSwipeEndProbe(1,false,true);
            p.move(true,65);p.up(-65);
            p.onVisibilityAggregated(false);
            p.settled(1,0);check(p.currentAnimator==null,"hidden animator not cancelled");
            break;
        case "tap":
            p=new PillSwipeEndProbe(1,false,true);
            p.touch(MotionEvent.ACTION_DOWN,90);p.touch(MotionEvent.ACTION_UP,90);
            p.settled(1,0);check(p.pills.get(1).clicks==1,"tap lost");
            break;
        case "hold":
            p=new PillSwipeEndProbe(1,false,true);
            p.touch(MotionEvent.ACTION_DOWN,90);p.pendingHold.run();
            p.touch(MotionEvent.ACTION_UP,90);
            p.settled(1,0);check(p.pills.get(1).holds==1&&p.pills.get(1).clicks==0&&p.haptics==1,"hold/click changed");
            break;
        default:throw new AssertionError(scenario);
        }
    }
    public static void main(String[] args){run(args[0]);}
}
''', encoding="utf-8")
    stub = root / "android/view/HapticFeedbackConstants.java"
    stub.parent.mkdir(parents=True)
    stub.write_text("package android.view; public class HapticFeedbackConstants {public static final int LONG_PRESS=1;}")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(root), str(stub), str(harness)], check=True)
    return root


@pytest.mark.parametrize("scenario", [
    "reverse-middle", "reverse-first-blocked", "reverse-last-blocked", "blocked-move",
    "same-direction-threshold", "below-threshold", "exact-threshold", "reverse-wrap", "usual-wrap",
    "reduced-reverse", "reduced-blocked", "cancel", "cancel-reduced", "hidden-cancel", "tap", "hold",
])
def test_pill_stack_swipe_end(compiled, scenario):
    subprocess.run(["java", "-cp", str(compiled), "PillSwipeEndProbe", scenario], check=True)
