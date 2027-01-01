import java.util.ArrayList;

class PointF {float x,y;PointF(){}PointF(float x,float y){this.x=x;this.y=y;}}
class RectF {}
class RectOld {float x,y,width,height;RectOld(float x,float y,float width,float height){this.x=x;this.y=y;this.width=width;this.height=height;}}
class Size {float width,height;}
class AndroidUtilities {static float density=1f;static int statusBarHeight=0;static int dp(float v){return (int)Math.ceil(v*density);}}
class Build {static class VERSION {static int SDK_INT=36;}}
class MotionEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6;
    final int action;final int[] ids;final float[] xy;
    MotionEvent(int action,int[] ids,float... xy){this.action=action;this.ids=ids;this.xy=xy;if(xy.length!=ids.length*2)throw new AssertionError("invalid pointer fixture");}
    int getActionMasked(){return action;}int getPointerCount(){return ids.length;}int getPointerId(int index){return ids[index];}
    float getX(){return getX(0);}float getY(){return getY(0);}float getX(int index){return xy[index*2];}float getY(int index){return xy[index*2+1];}
}
class FrameLayout {
    static final int VISIBLE=0,INVISIBLE=4;int visibility=VISIBLE;
    void setVisibility(int value){visibility=value;}int getWidth(){return 400;}int getHeight(){return 400;}void invalidate(){}
}
public class PhotoBlurFirstPinchTest extends FrameLayout {
    // PRODUCTION_FIELDS
    private boolean inBubbleMode;
    private PhotoFilterLinearBlurControlDelegate delegate;
    // PRODUCTION_METHODS

    final ArrayList<float[]> callbacks=new ArrayList<>();
    PhotoBlurFirstPinchTest(){setActualAreaSize(400,400);delegate=(center,inner,outer,rotation)->callbacks.add(new float[]{center.x,center.y,inner,outer,rotation});}
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    static void near(float v,float expected,String label){check(Math.abs(v-expected)<.0001f,label+" actual="+v+" expected="+expected);}
    void event(int action,int[] ids,float... xy){check(onTouchEvent(new MotionEvent(action,ids,xy)),"gesture not consumed");}
    void one(int action,float x,float y){event(action,new int[]{7},x,y);}
    void two(int action,float x,float y,float x2,float y2){event(action,new int[]{7,13},x,y,x2,y2);}
    void beginPinch(){one(MotionEvent.ACTION_DOWN,180,200);two(MotionEvent.ACTION_POINTER_DOWN,180,200,220,200);}
    void enlarge(){two(MotionEvent.ACTION_MOVE,160,200,240,200);}
    void endPinch(){two(MotionEvent.ACTION_POINTER_UP,160,200,240,200);one(MotionEvent.ACTION_UP,160,200);}
    void assertEnlarged(float originalFalloff,float originalSize){
        check(isZooming&&!isMoving&&activeControl==BlurViewActiveControl.BlurViewActiveControlWholeArea,"pinch did not enter active control");
        near(falloff,originalFalloff*1.4f,"inner radius not scaled");near(size,originalSize*1.4f,"outer radius not scaled");
        check(!callbacks.isEmpty(),"no blur delegate update");float[] last=callbacks.get(callbacks.size()-1);
        near(last[2],falloff,"delegate inner mismatch");near(last[3],size,"delegate outer mismatch");near(centerPoint.x,.5f,"pinch shifted center");near(centerPoint.y,.5f,"pinch shifted center y");
    }
    void assertEnded(){check(!isMoving&&!isZooming&&activeControl==BlurViewActiveControl.BlurViewActiveControlNone,"gesture state not reset");}
    void first(int mode){setType(mode);beginPinch();enlarge();assertEnlarged(.15f,.35f);endPinch();assertEnded();}
    void singleCenter(int mode){
        setType(mode);one(MotionEvent.ACTION_DOWN,200,200);one(MotionEvent.ACTION_MOVE,220,210);one(MotionEvent.ACTION_UP,220,210);
        near(centerPoint.x,.55f,"single-finger center x");near(centerPoint.y,.525f,"single-finger center y");near(falloff,.15f,"pan changed falloff");near(size,.35f,"pan changed size");
        check(callbacks.size()==1,"pan callback count");assertEnded();
    }
    void singleInner(int mode){
        setType(mode);if(mode==1){one(MotionEvent.ACTION_DOWN,260,200);one(MotionEvent.ACTION_MOVE,270,200);one(MotionEvent.ACTION_UP,270,200);}
        else{one(MotionEvent.ACTION_DOWN,200,260);one(MotionEvent.ACTION_MOVE,200,270);one(MotionEvent.ACTION_UP,200,270);}
        near(falloff,.175f,"single-finger inner radius");near(size,.35f,"inner drag changed outer radius");check(callbacks.size()==1,"inner callback count");assertEnded();
    }
    void run(String name){
        switch(name){
            case "first-linear": first(0);break;
            case "first-radial": first(1);break;
            case "first-nonhit": setType(1);one(MotionEvent.ACTION_DOWN,20,20);two(MotionEvent.ACTION_POINTER_DOWN,20,20,40,20);two(MotionEvent.ACTION_MOVE,10,20,70,20);assertEnlarged(.15f,.35f);break;
            case "first-reordered-pointers": setType(1);beginPinch();event(MotionEvent.ACTION_MOVE,new int[]{13,7},240,200,160,200);assertEnlarged(.15f,.35f);break;
            case "fresh-visibility-type": setVisibility(INVISIBLE);setVisibility(VISIBLE);setType(0);setVisibility(INVISIBLE);setVisibility(VISIBLE);first(1);break;
            case "second-pinch": setType(1);one(MotionEvent.ACTION_DOWN,20,20);one(MotionEvent.ACTION_UP,20,20);beginPinch();enlarge();assertEnlarged(.15f,.35f);break;
            case "cancel-reentry": setType(1);beginPinch();enlarge();assertEnlarged(.15f,.35f);two(MotionEvent.ACTION_CANCEL,160,200,240,200);assertEnded();int count=callbacks.size();enlarge();check(callbacks.size()==count,"cancelled gesture updated blur");float a=falloff,b=size;setVisibility(INVISIBLE);setType(0);setVisibility(VISIBLE);beginPinch();enlarge();assertEnlarged(a,b);break;
            case "pointer-up-reentry": setType(1);beginPinch();enlarge();assertEnlarged(.15f,.35f);two(MotionEvent.ACTION_POINTER_UP,160,200,240,200);assertEnded();int prior=callbacks.size();one(MotionEvent.ACTION_MOVE,150,200);check(callbacks.size()==prior,"pointer-up continued stale pinch");float i=falloff,o=size;two(MotionEvent.ACTION_POINTER_DOWN,180,200,220,200);enlarge();assertEnlarged(i,o);endPinch();assertEnded();break;
            case "three-pointers": setType(1);beginPinch();enlarge();assertEnlarged(.15f,.35f);
                event(MotionEvent.ACTION_POINTER_DOWN,new int[]{7,13,42},160,200,240,200,200,300);assertEnded();int before=callbacks.size();
                event(MotionEvent.ACTION_MOVE,new int[]{7,13,42},120,200,280,200,200,300);check(callbacks.size()==before,"unsupported third pointer changed blur");
                event(MotionEvent.ACTION_POINTER_UP,new int[]{7,13,42},120,200,280,200,200,300);two(MotionEvent.ACTION_MOVE,140,200,260,200);check(callbacks.size()==before,"two remaining pointers restarted without new gesture");
                two(MotionEvent.ACTION_POINTER_UP,140,200,260,200);float inner=falloff,outer=size;two(MotionEvent.ACTION_POINTER_DOWN,180,200,220,200);enlarge();assertEnlarged(inner,outer);endPinch();assertEnded();break;
            case "single-center-linear": singleCenter(0);break;
            case "single-center-radial": singleCenter(1);break;
            case "single-inner-linear": singleInner(0);break;
            case "single-inner-radial": singleInner(1);break;
            case "single-nonhit": setType(1);one(MotionEvent.ACTION_DOWN,20,20);one(MotionEvent.ACTION_MOVE,30,30);one(MotionEvent.ACTION_UP,30,30);check(callbacks.isEmpty(),"non-hit pan updated blur");near(size,.35f,"non-hit pan size");break;
            default: throw new AssertionError(name);
        }
    }
    public static void main(String[] args){new PhotoBlurFirstPinchTest().run(args[0]);}
}
