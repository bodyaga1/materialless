import java.util.ArrayList;
import java.util.Arrays;
import java.nio.ByteBuffer;

class RectOld {float x,y,width,height;}
class MotionEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6;
    final int action,pointers; final float x,y;
    MotionEvent(int action,int pointers,float x,float y){this.action=action;this.pointers=pointers;this.x=x;this.y=y;}
    int getActionMasked(){return action;}int getPointerCount(){return pointers;}float getX(){return x;}float getY(){return y;}
}
class View {void invalidate(){}}
class PhotoFilterView {
    // PRODUCTION_MODEL
}
public class PhotoCurvesGestureDeltaTest extends View {
    // PRODUCTION_FIELDS
    final PhotoFilterView.CurvesToolValue curveValue=new PhotoFilterView.CurvesToolValue();
    final ArrayList<float[]> callbacks=new ArrayList<>();
    private PhotoFilterCurvesControlDelegate delegate=()->callbacks.add(snapshot());
    // PRODUCTION_METHODS

    PhotoCurvesGestureDeltaTest(){setActualArea(0,0,500,400);}
    PhotoFilterView.CurvesValue channel(int ch){return switch(ch){case 0->curveValue.luminanceCurve;case 1->curveValue.redCurve;case 2->curveValue.greenCurve;case 3->curveValue.blueCurve;default->throw new AssertionError(ch);};}
    float level(int ch,int seg){PhotoFilterView.CurvesValue c=channel(ch);return switch(seg){case 0->c.blacksLevel;case 1->c.shadowsLevel;case 2->c.midtonesLevel;case 3->c.highlightsLevel;case 4->c.whitesLevel;default->throw new AssertionError(seg);};}
    void setLevel(int ch,int seg,float value){PhotoFilterView.CurvesValue c=channel(ch);switch(seg){case 0->c.blacksLevel=value;case 1->c.shadowsLevel=value;case 2->c.midtonesLevel=value;case 3->c.highlightsLevel=value;case 4->c.whitesLevel=value;default->throw new AssertionError(seg);}}
    float[] snapshot(){float[] values=new float[20];for(int c=0;c<4;c++)for(int s=0;s<5;s++)values[c*5+s]=level(c,s);return values;}
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    static void near(float v,float expected,String label){check(Math.abs(v-expected)<.0001f,label+" actual="+v+" expected="+expected);}
    void unchangedExcept(float[] before,int ch,int seg,float expected){float[] actual=snapshot();for(int i=0;i<actual.length;i++)near(actual[i],i==ch*5+seg?expected:before[i],"channel/segment "+i);}
    static float x(int segment){return 50+segment*100;}
    void event(int action,int pointers,float x,float y){check(onTouchEvent(new MotionEvent(action,pointers,x,y)),"touch not consumed");}
    void down(int seg,float y){event(MotionEvent.ACTION_DOWN,1,x(seg),y);}
    void move(int seg,float y){event(MotionEvent.ACTION_MOVE,1,x(seg),y);}
    void up(int seg,float y){event(MotionEvent.ACTION_UP,1,x(seg),y);}
    void select(int c,int seg,float value){curveValue.activeType=c;setLevel(c,seg,value);}
    void assertCallback(float[] expected){check(!callbacks.isEmpty()&&Arrays.equals(callbacks.get(callbacks.size()-1),expected),"delegate observed stale or wrong curve");}
    void assertEnded(){check(!isMoving&&checkForMoving&&activeSegment==CurvesSegmentNone,"gesture state not reset");}
    void allChannels(int ch,int seg){
        select(ch,seg,50);float[] initial=snapshot();down(seg,200);move(seg,120);up(seg,120);
        unchangedExcept(initial,ch,seg,60);assertCallback(snapshot());check(callbacks.size()==1,"coarse callback count");assertEnded();
        // Same physical motion in smaller events: actual selected values and interpolation match.
        PhotoCurvesGestureDeltaTest split=new PhotoCurvesGestureDeltaTest();split.select(ch,seg,50);split.down(seg,200);
        for(int y=190;y>=120;y-=10)split.move(seg,y);split.up(seg,120);
        check(Arrays.equals(snapshot(),split.snapshot()),"batching changed final curve values");
        check(Arrays.equals(channel(ch).interpolateCurve(),split.channel(ch).interpolateCurve()),"batching changed interpolated curve");
        check(split.callbacks.size()==8,"split callback count");split.assertCallback(split.snapshot());split.assertEnded();
    }
    void run(String name){
        if(name.startsWith("channel-")){String[] parts=name.split("-");allChannels(Integer.parseInt(parts[1]),Integer.parseInt(parts[2]));return;}
        switch(name){
            case "coarse-reversal": down(2,200);move(2,120);near(level(0,2),60,"upward displacement");move(2,200);up(2,200);near(level(0,2),50,"return path drift");check(callbacks.size()==2,"reversal callbacks");assertCallback(snapshot());break;
            case "coarse-return": down(2,200);move(2,120);move(2,200);up(2,200);near(level(0,2),50,"closed coarse gesture drift");check(callbacks.size()==2,"closed gesture callbacks");break;
            case "split-reversal": down(2,200);for(int y=190;y>=120;y-=10)move(2,y);for(int y=130;y<=200;y+=10)move(2,y);up(2,200);near(level(0,2),50,"split return path drift");check(callbacks.size()==16,"split reversal callbacks");break;
            case "upper-saturation": select(0,2,99);down(2,200);move(2,120);near(level(0,2),100,"upper bound");move(2,200);near(level(0,2),90,"reverse from upper saturation");up(2,200);break;
            case "lower-saturation": select(0,2,1);down(2,120);move(2,200);near(level(0,2),0,"lower bound");move(2,120);near(level(0,2),10,"reverse from lower saturation");up(2,120);break;
            case "slow-motion": down(2,200);move(2,192);near(level(0,2),51,"8px upwards");move(2,176);near(level(0,2),53,"16px upwards");move(2,180);near(level(0,2),52.5f,"4px downwards");up(2,180);check(callbacks.size()==3,"slow callbacks");break;
            case "segment-lock": {float[] initial=snapshot();down(2,200);move(4,192);up(4,192);unchangedExcept(initial,0,2,51);assertEnded();break;}
            case "cancel-reentry": down(2,200);move(2,192);event(MotionEvent.ACTION_CANCEL,1,x(2),192);assertEnded();int count=callbacks.size();move(2,180);check(callbacks.size()==count,"cancelled gesture updated curve");down(1,200);move(1,192);up(1,192);near(level(0,2),51,"old segment changed after cancellation");near(level(0,1),26,"fresh segment not edited");assertEnded();break;
            case "pointer-reentry": down(2,200);move(2,192);event(MotionEvent.ACTION_POINTER_DOWN,2,x(2),192);assertEnded();int previous=callbacks.size();event(MotionEvent.ACTION_MOVE,2,x(2),180);event(MotionEvent.ACTION_POINTER_UP,2,x(2),180);move(2,176);check(callbacks.size()==previous,"stale move after second pointer");up(2,176);down(3,200);move(3,192);up(3,192);near(level(0,2),51,"old multi-pointer segment changed");near(level(0,3),76,"new segment not edited");assertEnded();break;
            case "outside-hit": event(MotionEvent.ACTION_DOWN,1,-1,200);event(MotionEvent.ACTION_MOVE,1,x(2),120);event(MotionEvent.ACTION_UP,1,x(2),120);check(callbacks.isEmpty(),"outside hit changed curve");near(level(0,2),50,"outside hit changed midtones");assertEnded();break;
            case "zero-motion-callback": down(2,200);move(2,200);up(2,200);near(level(0,2),50,"zero motion changed curve");check(callbacks.size()==1,"zero-motion callback changed");assertEnded();break;
            default: throw new AssertionError(name);
        }
    }
    public static void main(String[] args){new PhotoCurvesGestureDeltaTest().run(args[0]);}
}
