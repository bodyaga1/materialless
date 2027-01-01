import java.util.ArrayList;

class MotionEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;
    final int action;final float x,y;
    MotionEvent(int action,float x,float y){this.action=action;this.x=x;this.y=y;}
    int getAction(){return action;}float getX(){return x;}float getY(){return y;}
}
class Paint {void setAlpha(int alpha){}}
class RectF {
    float left,top,right,bottom;
    void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
    void inset(float x,float y){left+=x;right-=x;top+=y;bottom-=y;}
}
class Canvas {float lastCenter;void drawRoundRect(RectF r,float rx,float ry,Paint paint){lastCenter=(r.left+r.right)/2f;}}
class Parent {void requestDisallowInterceptTouchEvent(boolean disallow){}}
class View {
    int measuredWidth=300,measuredHeight=48;
    final Parent parent=new Parent();
    int getMeasuredWidth(){return measuredWidth;}int getMeasuredHeight(){return measuredHeight;}
    Parent getParent(){return parent;}void invalidate(){}
}
public class VideoTimelineTouchGeometryTest extends View {
    float density=1f;
    int dp(float value){return (int)Math.ceil(density*value);}
    float dpf2(float value){return density*value;}
    float progressLeft=.25f,progressRight=.75f,playProgress=.5f,pressDx,maxProgressDiff=1f,minProgressDiff;
    boolean pressedLeft,pressedRight,pressedPlay;
    final Object mediaMetadataRetriever=new Object();
    final RectF rect3=new RectF();final Paint shadowPaint=new Paint(),whitePaint=new Paint();
    static final int TYPE_LEFT=0,TYPE_RIGHT=1,TYPE_PROGRESS=2;
    final Delegate delegate=new Delegate();
    static class Delegate {
        final ArrayList<Integer> starts=new ArrayList<>(),stops=new ArrayList<>();
        float left=Float.NaN,right=Float.NaN,play=Float.NaN;
        void didStartDragging(int type){starts.add(type);}void didStopDragging(int type){stops.add(type);}
        void onLeftProgressChanged(float p){left=p;}void onRightProgressChanged(float p){right=p;}void onPlayProgressChanged(float p){play=p;}
    }
    // PRODUCTION_GEOMETRY
    // PRODUCTION_TOUCH
    // PRODUCTION_DRAW_PLAYHEAD
    float[] trimPixels(){
        // PRODUCTION_DRAW_TRIM_COORDINATES
        return new float[]{startX,endX};
    }
    float pixel(float progress){Canvas c=new Canvas();drawProgress(c,progress,1f,whitePaint);return c.lastCenter;}
    boolean touch(int action,float x){return onTouchEvent(new MotionEvent(action,x,24));}
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    static void near(float actual,float expected,String label){check(Math.abs(actual-expected)<.0001f,label+" actual="+actual+" expected="+expected);}
    void drag(int type,float from,float to){
        check(touch(MotionEvent.ACTION_DOWN,from),"DOWN not consumed");
        check(delegate.starts.size()==1&&delegate.starts.get(0)==type,"wrong handle selected");
        check(touch(MotionEvent.ACTION_MOVE,to),"MOVE not consumed");
        check(touch(MotionEvent.ACTION_UP,to),"UP not consumed");
        check(delegate.stops.size()==1&&delegate.stops.get(0)==type,"wrong stop callback");
    }
    void fractional(){density=1.3f;measuredWidth=390;}
    void run(String name){
        switch(name){
            case "play-no-motion": drag(TYPE_PROGRESS,pixel(.5f),pixel(.5f));near(playProgress,.5f,"zero-motion playhead");near(delegate.play,.5f,"zero-motion delegate");break;
            case "play-tap":
                playProgress=.26f;check(touch(MotionEvent.ACTION_DOWN,pixel(.5f)),"timeline tap not consumed");
                near(playProgress,.5f,"tap displaced from drawn playhead");near(delegate.play,.5f,"tap delegate");touch(MotionEvent.ACTION_UP,pixel(.5f));break;
            case "play-drag": drag(TYPE_PROGRESS,pixel(.5f),pixel(.60f));near(playProgress,.60f,"drag offset");break;
            case "left-no-motion": drag(TYPE_LEFT,trimPixels()[0],trimPixels()[0]);near(progressLeft,.25f,"zero-motion left trim");break;
            case "right-no-motion": drag(TYPE_RIGHT,trimPixels()[1],trimPixels()[1]);near(progressRight,.75f,"zero-motion right trim");break;
            case "left-endpoint": drag(TYPE_LEFT,trimPixels()[0],pixel(0));near(progressLeft,0f,"left endpoint unreachable at drawn track start");break;
            case "right-endpoint": drag(TYPE_RIGHT,trimPixels()[1],pixel(1));near(progressRight,1f,"right endpoint");break;
            case "play-trim-clamp": drag(TYPE_PROGRESS,pixel(.5f),pixel(1));near(playProgress,progressRight,"play outside selected trim");break;
            case "max-span": progressLeft=.25f;progressRight=.75f;maxProgressDiff=.5f;drag(TYPE_LEFT,trimPixels()[0],pixel(.125f));near(progressLeft,.125f,"max-span left");near(progressRight,.625f,"max-span right");break;
            case "min-span": minProgressDiff=.25f;drag(TYPE_RIGHT,trimPixels()[1],pixel(.375f));near(progressRight,.5f,"min-span constraint");break;
            case "fractional-density-play": fractional();drag(TYPE_PROGRESS,pixel(.5f)+.6f,pixel(.5f)+.6f);near(playProgress,.5f,"fractional-density zero motion play");break;
            case "fractional-density-trim": fractional();drag(TYPE_LEFT,trimPixels()[0]+.6f,trimPixels()[0]+.6f);near(progressLeft,.25f,"fractional-density zero motion trim");break;
            case "fractional-density-tap": fractional();playProgress=.26f;check(touch(MotionEvent.ACTION_DOWN,pixel(.55f)),"fractional tap not consumed");near(playProgress,.55f,"fractional tap mapping");break;
            case "fractional-left-endpoint": fractional();drag(TYPE_LEFT,trimPixels()[0],pixel(0));near(progressLeft,0f,"fractional left endpoint");break;
            case "fractional-right-endpoint": fractional();drag(TYPE_RIGHT,trimPixels()[1],pixel(1));near(progressRight,1f,"fractional right endpoint");break;
            case "fractional-right-inner": fractional();drag(TYPE_RIGHT,trimPixels()[1],pixel(.625f));near(progressRight,.625f,"right trim from actual drawn boundary");break;
            case "fractional-trim-render": fractional();measuredWidth=391;progressLeft=.253f;progressRight=.753f;
                near(trimPixels()[0],pixel(progressLeft),"fractional left rendered boundary");near(trimPixels()[1],pixel(progressRight),"fractional right rendered boundary");break;
            case "narrow-valid-track": fractional();measuredWidth=58;
                near(trimPixels()[0],pixel(progressLeft),"very narrow left drawn boundary");near(trimPixels()[1],pixel(progressRight),"very narrow right drawn boundary");
                progressLeft=0;progressRight=1;drag(TYPE_PROGRESS,pixel(.5f),pixel(.9f));near(playProgress,.9f,"very narrow valid playhead mapping");break;
            case "hit-width": {float x=pixel(.25f)-dp(15);drag(TYPE_LEFT,x,x);near(progressLeft,.25f,"off-center hit changed trim");break;}
            case "hit-priority": playProgress=progressLeft;check(touch(MotionEvent.ACTION_DOWN,pixel(playProgress)),"overlap not consumed");check(delegate.starts.get(0)==TYPE_PROGRESS,"playhead lost hit priority");touch(MotionEvent.ACTION_CANCEL,pixel(playProgress));break;
            case "narrow-resize": check(touch(MotionEvent.ACTION_DOWN,pixel(.5f)),"resize precondition");measuredWidth=44;check(touch(MotionEvent.ACTION_MOVE,22),"active drag lost on narrow resize");check(Float.isNaN(delegate.play)&&playProgress==.5f,"zero-width move divided or notified");check(touch(MotionEvent.ACTION_CANCEL,22)&&delegate.stops.size()==1,"zero-width resize left active handle");break;
            case "narrow-width": measuredWidth=44;check(!touch(MotionEvent.ACTION_DOWN,22)&&delegate.starts.isEmpty(),"zero-width track accepted gesture");break;
            case "cancel":
                check(touch(MotionEvent.ACTION_DOWN,pixel(.5f)),"cancel DOWN not consumed");check(touch(MotionEvent.ACTION_CANCEL,pixel(.5f)),"CANCEL not consumed");
                check(!pressedPlay&&delegate.stops.size()==1&&delegate.stops.get(0)==TYPE_PROGRESS,"cancel left active handle");near(playProgress,.5f,"cancel without move changed progress");break;
            default: throw new AssertionError(name);
        }
    }
    public static void main(String[] args){new VideoTimelineTouchGeometryTest().run(args[0]);}
}
