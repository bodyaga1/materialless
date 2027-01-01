import java.util.ArrayList;
import java.util.List;

class MotionEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6;
    final int action,index;
    final int[] ids;
    final float[] xs;
    MotionEvent(int action,int index,int[] ids,float[] xs){this.action=action;this.index=index;this.ids=ids;this.xs=xs;}
    int getActionMasked(){return action;}
    int getActionIndex(){return index;}
    int getPointerCount(){return ids.length;}
    int getPointerId(int i){return ids[i];}
    int findPointerIndex(int id){for(int i=0;i<ids.length;i++)if(ids[i]==id)return i;return -1;}
    float getX(){return getX(0);}
    float getX(int i){return xs[i];}
}
class FrameLayout {
    int invalidations,keyboardHaptics;
    void invalidate(){invalidations++;}
    boolean performHapticFeedback(int type,int flags){keyboardHaptics++;return true;}
}
class HapticFeedbackConstants {
    static final int KEYBOARD_TAP=3,FLAG_IGNORE_VIEW_SETTING=1;
}
class Build {
    static class VERSION {static int SDK_INT=27;}
    static class VERSION_CODES {static final int O_MR1=27;}
}
class NekoConfig {
    static final class Setting {boolean disabled;boolean Bool(){return disabled;}}
    static final Setting disableVibration=new Setting();
}
class AndroidUtilities {
    static float density=1f;
    static int cursorHaptics;
    static final ArrayList<String> announcements=new ArrayList<>();
    static void vibrateCursor(FrameLayout view){cursorHaptics++;}
    static void makeAccessibilityAnnouncement(String text){announcements.add(text);}
}
class CropRotationWheel extends FrameLayout {
    // PRODUCTION_INTERFACE
    // PRODUCTION_FIELDS
    // PRODUCTION_METHODS
}
public class CropRotationWheelPointerTest {
    final CropRotationWheel wheel=new CropRotationWheel();
    final List<String> order=new ArrayList<>();
    final List<Float> changes=new ArrayList<>();
    final List<Float> ends=new ArrayList<>();
    CropRotationWheelPointerTest(){
        wheel.setListener(new CropRotationWheel.RotationWheelListener(){
            public void onStart(){order.add("start");}
            public void onChange(float angle){
                near(wheel.getRotation(),angle,"callback sees updated wheel");
                check(wheel.invalidations>0,"rotation not invalidated before callback");
                changes.add(angle);order.add("change");
            }
            public void onEnd(float angle){near(wheel.getRotation(),angle,"terminal callback value");ends.add(angle);order.add("end");}
            public void aspectRatioPressed(){}
            public boolean rotate90Pressed(){return false;}
            public boolean mirror(){return false;}
        });
    }
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    static void near(float v,float expected,String label){check(Math.abs(v-expected)<.0001f,label+" actual="+v+" expected="+expected);}
    static float delta(float dx){return (float)(dx/AndroidUtilities.density/Math.PI/1.65f);}
    void event(int action,int index,int[] ids,float... xs){check(wheel.onTouchEvent(new MotionEvent(action,index,ids,xs)),"touch not consumed");}
    void one(int action,int id,float x){event(action,0,new int[]{id},x);}
    void down(float x){one(MotionEvent.ACTION_DOWN,7,x);}
    void move(float x){one(MotionEvent.ACTION_MOVE,7,x);}
    void up(float x){one(MotionEvent.ACTION_UP,7,x);}
    void add(){event(MotionEvent.ACTION_POINTER_DOWN,1,new int[]{7,13},120,260);}
    void assertNoChange(){near(wheel.getRotation(),0,"stationary pointer changed rotation");check(changes.isEmpty(),"stationary pointer callback");check(AndroidUtilities.cursorHaptics==0&&wheel.keyboardHaptics==0,"stationary pointer produced haptic");}
    void assertFinished(int expectedChanges){
        check(changes.size()==expectedChanges,"unexpected change count "+changes.size());
        check(ends.size()==1,"unexpected end count "+ends.size());
        check(AndroidUtilities.announcements.size()==1,"unexpected accessibility announcement count");
        check(order.size()==expectedChanges+2&&order.get(0).equals("start")&&order.get(order.size()-1).equals("end"),"callback ordering "+order);
        for(int i=1;i<order.size()-1;i++)check(order.get(i).equals("change"),"extra start/end "+order);
    }
    void run(String name){
        switch(name){
            case "active-lift":
                down(120);add();event(MotionEvent.ACTION_POINTER_UP,0,new int[]{7,13},120,260);
                one(MotionEvent.ACTION_MOVE,13,260);assertNoChange();
                one(MotionEvent.ACTION_MOVE,13,250);near(wheel.getRotation(),delta(10),"handoff movement");
                one(MotionEvent.ACTION_UP,13,250);assertFinished(1);break;
            case "active-lift-index1":
                down(120);add();event(MotionEvent.ACTION_POINTER_UP,1,new int[]{13,7},260,120);
                one(MotionEvent.ACTION_MOVE,13,260);assertNoChange();
                one(MotionEvent.ACTION_MOVE,13,270);near(wheel.getRotation(),delta(-10),"reverse handoff movement");
                one(MotionEvent.ACTION_UP,13,270);assertFinished(1);break;
            case "reordered-ids":
                down(120);add();event(MotionEvent.ACTION_MOVE,0,new int[]{13,7},260,120);assertNoChange();
                event(MotionEvent.ACTION_MOVE,0,new int[]{13,7},280,110);near(wheel.getRotation(),delta(10),"active pointer move after reorder");
                event(MotionEvent.ACTION_POINTER_UP,0,new int[]{13,7},280,110);
                move(100);near(wheel.getRotation(),delta(20),"passive reordered lift changed anchor");up(100);assertFinished(2);break;
            case "secondary-lift":
                down(120);add();event(MotionEvent.ACTION_MOVE,0,new int[]{7,13},120,270);assertNoChange();
                event(MotionEvent.ACTION_POINTER_UP,1,new int[]{7,13},120,270);
                move(110);near(wheel.getRotation(),delta(10),"secondary lift changed active pointer");up(110);assertFinished(1);break;
            case "three-pointer-handoff":
                down(120);add();event(MotionEvent.ACTION_POINTER_DOWN,2,new int[]{7,13,19},120,260,300);
                event(MotionEvent.ACTION_POINTER_UP,0,new int[]{7,13,19},120,260,300);
                event(MotionEvent.ACTION_MOVE,0,new int[]{19,13},300,260);assertNoChange();
                event(MotionEvent.ACTION_POINTER_UP,1,new int[]{19,13},300,260);
                one(MotionEvent.ACTION_MOVE,19,300);assertNoChange();
                one(MotionEvent.ACTION_MOVE,19,290);near(wheel.getRotation(),delta(10),"second handoff motion");
                one(MotionEvent.ACTION_UP,19,290);assertFinished(1);break;
            case "missing-id":
                down(120);one(MotionEvent.ACTION_MOVE,13,260);assertNoChange();
                move(110);near(wheel.getRotation(),delta(10),"active pointer resumed correctly");up(110);assertFinished(1);break;
            case "cancel-stale":
                down(120);move(110);one(MotionEvent.ACTION_CANCEL,7,110);
                float ended=wheel.getRotation();one(MotionEvent.ACTION_MOVE,7,250);near(wheel.getRotation(),ended,"stale move after cancel");
                up(250);assertFinished(1);break;
            case "cancel-reentry":
                down(120);add();event(MotionEvent.ACTION_CANCEL,0,new int[]{7,13},120,260);assertFinished(0);
                one(MotionEvent.ACTION_DOWN,19,260);one(MotionEvent.ACTION_MOVE,19,250);one(MotionEvent.ACTION_UP,19,250);
                near(wheel.getRotation(),delta(10),"fresh gesture after cancel");
                check(order.equals(List.of("start","end","start","change","end")),"cancel/reentry callback order "+order);
                check(AndroidUtilities.announcements.size()==2,"fresh terminal announcement");break;
            case "single-density":
                AndroidUtilities.density=2f;
                down(180);move(160);near(wheel.getRotation(),delta(20),"single drag sensitivity");
                move(180);near(wheel.getRotation(),0,"single drag return");
                up(180);assertFinished(2);break;
            case "bound-haptics":
                down(200);move(100);near(wheel.getRotation(),delta(100),"normal motion before clamp");
                check(AndroidUtilities.cursorHaptics==1&&wheel.keyboardHaptics==0,"normal haptic");
                move(-200);near(wheel.getRotation(),45,"upper clamp");
                check(wheel.keyboardHaptics==1,"upper-bound haptic missing");
                move(-300);near(wheel.getRotation(),45,"absolute upper clamp");
                check(wheel.keyboardHaptics==1,"repeated upper-bound haptic");
                NekoConfig.disableVibration.disabled=true;
                move(400);near(wheel.getRotation(),-45,"lower clamp");
                check(wheel.keyboardHaptics==1,"disabled bound haptic triggered");
                up(400);assertFinished(3);break;
            case "snap-zero":
                wheel.setRotation(.06f,false);down(200);move(200.2f);
                near(wheel.getRotation(),0,"near-zero snap");up(200.2f);assertFinished(1);break;
            case "stray-terminal":
                one(MotionEvent.ACTION_CANCEL,7,120);up(120);check(order.isEmpty(),"terminal without DOWN emitted callback");
                check(AndroidUtilities.announcements.isEmpty(),"terminal without DOWN announced");break;
            default:throw new AssertionError(name);
        }
    }
    public static void main(String[] args){new CropRotationWheelPointerTest().run(args[0]);}
}
