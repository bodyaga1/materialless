package app.materialless.photoblurtest;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import java.util.ArrayList;

final class AndroidUtilities {
    static float density=1f;
    static int statusBarHeight=0;
    static int dp(float v){return (int)Math.ceil(v*density);}
}
// Constructor's instanceof check only; no Activity is created or launched.
class BubbleActivity extends android.app.Activity {}

public final class PhotoBlurPinchNativeTest extends Instrumentation {
    int count;
    void check(boolean yes,String label){if(!yes)throw new AssertionError(label);count++;}
    void near(float v,float expected,String label){check(Math.abs(v-expected)<.0001f,label+" actual="+v+" expected="+expected);}

    final class Scenario {
        final FrameLayout root;
        final PhotoFilterBlurControl blur;
        final ArrayList<float[]> callbacks=new ArrayList<>();
        long downTime;
        Scenario(int type){
            Configuration configuration=new Configuration(getTargetContext().getResources().getConfiguration());
            configuration.densityDpi=160;
            Context context=getTargetContext().createConfigurationContext(configuration);
            AndroidUtilities.density=context.getResources().getDisplayMetrics().density;
            near(AndroidUtilities.density,1f,"native mdpi configuration not applied");
            root=new FrameLayout(context);blur=new PhotoFilterBlurControl(context);
            blur.setActualAreaSize(400,400);blur.setType(type);
            blur.setDelegate((center,inner,outer,angle)->callbacks.add(new float[]{center.x,center.y,inner,outer,angle}));
            root.addView(blur,new FrameLayout.LayoutParams(-1,-1));
            root.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY));
            root.layout(0,0,400,400);
            check(blur.getWidth()==400&&blur.getHeight()==400,"native blur geometry not laid out");
        }
        boolean event(int action,int index,int[] ids,float... xy){
            long now=SystemClock.uptimeMillis();if(action==MotionEvent.ACTION_DOWN)downTime=now;
            MotionEvent.PointerProperties[] properties=new MotionEvent.PointerProperties[ids.length];
            MotionEvent.PointerCoords[] coords=new MotionEvent.PointerCoords[ids.length];
            for(int i=0;i<ids.length;i++){
                properties[i]=new MotionEvent.PointerProperties();properties[i].id=ids[i];properties[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
                coords[i]=new MotionEvent.PointerCoords();coords[i].x=xy[i*2];coords[i].y=xy[i*2+1];coords[i].pressure=1f;coords[i].size=1f;
            }
            int encoded=action|(index<<MotionEvent.ACTION_POINTER_INDEX_SHIFT);
            MotionEvent event=MotionEvent.obtain(downTime,now,encoded,ids.length,properties,coords,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
            try{return root.dispatchTouchEvent(event);}finally{event.recycle();}
        }
        void one(int action,float x,float y){check(event(action,0,new int[]{7},x,y),"native single-pointer event not consumed");}
        void two(int action,float x,float y,float x2,float y2){int index=action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_POINTER_UP?1:0;check(event(action,index,new int[]{7,13},x,y,x2,y2),"native two-pointer event not consumed");}
        void beginPinch(){one(MotionEvent.ACTION_DOWN,180,200);two(MotionEvent.ACTION_POINTER_DOWN,180,200,220,200);}
        void enlarge(){two(MotionEvent.ACTION_MOVE,160,200,240,200);}
        void endPinch(){two(MotionEvent.ACTION_POINTER_UP,160,200,240,200);one(MotionEvent.ACTION_UP,160,200);}
        float[] last(){check(!callbacks.isEmpty(),"native blur callback missing");return callbacks.get(callbacks.size()-1);}
        void enlarged(float originalFalloff,float originalSize){
            float[] data=last();near(data[2],originalFalloff*1.4f,"native pinch inner radius");near(data[3],originalSize*1.4f,"native pinch outer radius");
            near(data[0],.5f,"pinch shifted center x");near(data[1],.5f,"pinch shifted center y");
        }
        void dispose(){root.removeAllViews();}
    }
    interface TestCase {void run(Scenario scenario);}
    void scenario(int type,TestCase test){Scenario s=new Scenario(type);try{test.run(s);}finally{s.dispose();}}
    void run(){
        scenario(0,s->{s.beginPinch();s.enlarge();s.enlarged(.15f,.35f);s.endPinch();});
        scenario(1,s->{s.beginPinch();s.enlarge();s.enlarged(.15f,.35f);s.endPinch();});
        scenario(1,s->{s.one(MotionEvent.ACTION_DOWN,20,20);s.two(MotionEvent.ACTION_POINTER_DOWN,20,20,40,20);s.two(MotionEvent.ACTION_MOVE,10,20,70,20);s.enlarged(.15f,.35f);s.two(MotionEvent.ACTION_POINTER_UP,10,20,70,20);s.one(MotionEvent.ACTION_UP,10,20);});
        scenario(1,s->{s.beginPinch();check(s.event(MotionEvent.ACTION_MOVE,0,new int[]{13,7},240,200,160,200),"native reordered pointers not consumed");s.enlarged(.15f,.35f);s.endPinch();});
        scenario(0,s->{s.blur.setVisibility(View.INVISIBLE);s.blur.setType(1);s.blur.setVisibility(View.VISIBLE);s.beginPinch();s.enlarge();s.enlarged(.15f,.35f);s.endPinch();});
        scenario(1,s->{s.beginPinch();s.enlarge();s.enlarged(.15f,.35f);s.two(MotionEvent.ACTION_CANCEL,160,200,240,200);
            int prior=s.callbacks.size();s.event(MotionEvent.ACTION_MOVE,0,new int[]{7,13},140,200,260,200);check(s.callbacks.size()==prior,"native CANCEL allowed stale pinch update");
            float[] prev=s.last();s.blur.setVisibility(View.INVISIBLE);s.blur.setType(0);s.blur.setVisibility(View.VISIBLE);s.beginPinch();s.enlarge();s.enlarged(prev[2],prev[3]);s.endPinch();});
        scenario(1,s->{s.beginPinch();s.enlarge();s.enlarged(.15f,.35f);s.two(MotionEvent.ACTION_POINTER_UP,160,200,240,200);
            int prior=s.callbacks.size();s.one(MotionEvent.ACTION_MOVE,150,200);check(s.callbacks.size()==prior,"remaining pointer continued old pinch");float[] prev=s.last();
            s.two(MotionEvent.ACTION_POINTER_DOWN,180,200,220,200);s.enlarge();s.enlarged(prev[2],prev[3]);s.endPinch();});
        scenario(1,s->{s.beginPinch();s.enlarge();s.enlarged(.15f,.35f);int prior=s.callbacks.size();
            check(s.event(MotionEvent.ACTION_POINTER_DOWN,2,new int[]{7,13,19},160,200,240,200,200,300),"third native pointer not consumed");
            check(s.event(MotionEvent.ACTION_MOVE,0,new int[]{7,13,19},120,200,280,200,200,300),"three-pointer native MOVE not consumed");check(s.callbacks.size()==prior,"third pointer changed blur");
            check(s.event(MotionEvent.ACTION_POINTER_UP,2,new int[]{7,13,19},120,200,280,200,200,300),"third pointer-up rejected");
            s.two(MotionEvent.ACTION_MOVE,140,200,260,200);check(s.callbacks.size()==prior,"remaining two restarted without new pinch");
            s.two(MotionEvent.ACTION_POINTER_UP,140,200,260,200);float[] prev=s.last();s.two(MotionEvent.ACTION_POINTER_DOWN,180,200,220,200);s.enlarge();s.enlarged(prev[2],prev[3]);s.endPinch();});
        for(int type:new int[]{0,1}){
            scenario(type,s->{s.one(MotionEvent.ACTION_DOWN,200,200);s.one(MotionEvent.ACTION_MOVE,220,210);s.one(MotionEvent.ACTION_UP,220,210);
                float[] data=s.last();near(data[0],.55f,"single-finger center x");near(data[1],.525f,"single-finger center y");near(data[2],.15f,"pan changed falloff");near(data[3],.35f,"pan changed outer size");check(s.callbacks.size()==1,"pan callback count changed");});
            final int mode=type;
            scenario(type,s->{if(mode==1){s.one(MotionEvent.ACTION_DOWN,260,200);s.one(MotionEvent.ACTION_MOVE,270,200);s.one(MotionEvent.ACTION_UP,270,200);}
                else{s.one(MotionEvent.ACTION_DOWN,200,260);s.one(MotionEvent.ACTION_MOVE,200,270);s.one(MotionEvent.ACTION_UP,200,270);}
                float[] data=s.last();near(data[2],.175f,"single inner-radius drag");near(data[3],.35f,"inner drag changed outer radius");check(s.callbacks.size()==1,"inner-radius callback count changed");});
        }
        scenario(1,s->{s.one(MotionEvent.ACTION_DOWN,20,20);s.one(MotionEvent.ACTION_MOVE,30,30);s.one(MotionEvent.ACTION_UP,30,30);check(s.callbacks.isEmpty(),"radial non-hit single pan changed blur");
            s.beginPinch();s.enlarge();s.enlarged(.15f,.35f);s.endPinch();});
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){Bundle result=new Bundle();final Throwable[] failure={null};
        runOnMainSync(()->{try{run();}catch(Throwable error){failure[0]=error;}});
        result.putString("stream",failure[0]==null?count+" Android photo blur pinch checks passed":android.util.Log.getStackTraceString(failure[0]));finish(failure[0]==null?-1:0,result);}
}
