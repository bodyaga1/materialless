package app.materialless.photocurvestest;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.Arrays;

final class AndroidUtilities {
    static float density=1f;
    static int dp(float v){return (int)Math.ceil(v*density);}
}

public final class PhotoCurvesGestureNativeTest extends Instrumentation {
    int count;
    void check(boolean yes,String label){if(!yes)throw new AssertionError(label);count++;}
    void near(float v,float expected,String label){check(Math.abs(v-expected)<.0001f,label+" actual="+v+" expected="+expected);}
    static float x(int segment){return 70+segment*100;}

    final class Scenario {
        final FrameLayout root;
        final PhotoFilterView.CurvesToolValue model=new PhotoFilterView.CurvesToolValue();
        final PhotoFilterCurvesControl curves;
        final ArrayList<float[]> callbacks=new ArrayList<>();
        long downTime;
        Scenario(int channel){
            Configuration configuration=new Configuration(getTargetContext().getResources().getConfiguration());
            configuration.densityDpi=160;
            Context context=getTargetContext().createConfigurationContext(configuration);
            AndroidUtilities.density=context.getResources().getDisplayMetrics().density;
            near(AndroidUtilities.density,1f,"native mdpi configuration");
            root=new FrameLayout(context);model.activeType=channel;
            curves=new PhotoFilterCurvesControl(context,model);curves.setActualArea(20,20,500,400);
            curves.setDelegate(()->callbacks.add(snapshot()));
            root.addView(curves,new FrameLayout.LayoutParams(-1,-1));
            root.measure(View.MeasureSpec.makeMeasureSpec(540,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(440,View.MeasureSpec.EXACTLY));
            root.layout(0,0,540,440);
            check(curves.getWidth()==540&&curves.getHeight()==440,"native curve dimensions");
        }
        PhotoFilterView.CurvesValue channel(int ch){return switch(ch){case 0->model.luminanceCurve;case 1->model.redCurve;case 2->model.greenCurve;case 3->model.blueCurve;default->throw new AssertionError(ch);};}
        float level(int ch,int seg){PhotoFilterView.CurvesValue c=channel(ch);return switch(seg){case 0->c.blacksLevel;case 1->c.shadowsLevel;case 2->c.midtonesLevel;case 3->c.highlightsLevel;case 4->c.whitesLevel;default->throw new AssertionError(seg);};}
        void setLevel(int ch,int seg,float v){PhotoFilterView.CurvesValue c=channel(ch);switch(seg){case 0->c.blacksLevel=v;case 1->c.shadowsLevel=v;case 2->c.midtonesLevel=v;case 3->c.highlightsLevel=v;case 4->c.whitesLevel=v;}}
        float[] snapshot(){float[] v=new float[20];for(int c=0;c<4;c++)for(int s=0;s<5;s++)v[c*5+s]=level(c,s);return v;}
        void unchangedExcept(float[] before,int ch,int seg,float expected){
            float[] now=snapshot();
            for(int i=0;i<now.length;i++)near(now[i],i==ch*5+seg?expected:before[i],"native channel/segment "+i);
        }
        void callbacks(int expected){
            check(callbacks.size()==expected,"native callback count: "+callbacks.size()+" expected "+expected);
            if(expected>0)check(Arrays.equals(callbacks.get(expected-1),snapshot()),"native delegate snapshot not current");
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
            MotionEvent touch=MotionEvent.obtain(downTime,now,encoded,ids.length,properties,coords,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
            try{return root.dispatchTouchEvent(touch);}finally{touch.recycle();}
        }
        void one(int action,float x,float y){check(event(action,0,new int[]{7},x,y),"native single-pointer event not consumed");}
        void two(int action,float x,float y,float x2,float y2){
            int index=action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_POINTER_UP?1:0;
            check(event(action,index,new int[]{7,13},x,y,x2,y2),"native two-pointer event not consumed");
        }
        void down(int seg,float y){one(MotionEvent.ACTION_DOWN,x(seg),y);}
        void move(int seg,float y){one(MotionEvent.ACTION_MOVE,x(seg),y);}
        void up(int seg,float y){one(MotionEvent.ACTION_UP,x(seg),y);}
        int[] render(){
            Bitmap bitmap=Bitmap.createBitmap(540,440,Bitmap.Config.ARGB_8888);
            try{
                root.draw(new Canvas(bitmap));
                int[] pixels=new int[540*440];bitmap.getPixels(pixels,0,540,0,0,540,440);
                return pixels;
            }finally{bitmap.recycle();}
        }
        void dispose(){root.removeAllViews();}
    }

    interface TestCase {void run(Scenario s);}
    void scenario(int ch,TestCase test){Scenario s=new Scenario(ch);try{test.run(s);}finally{s.dispose();}}

    void run(){
        // Compare monotonic, unsaturated moves. Clamp history for reversing saturated gestures is tested separately.
        for(int ch=0;ch<4;ch++)for(int seg=0;seg<5;seg++){
            Scenario coarse=new Scenario(ch),split=new Scenario(ch);
            try{
                coarse.setLevel(ch,seg,50);split.setLevel(ch,seg,50);
                float[] initial=coarse.snapshot();
                int[] original=coarse.render();
                coarse.down(seg,200);coarse.move(seg,120);coarse.up(seg,120);
                coarse.unchangedExcept(initial,ch,seg,60);coarse.callbacks(1);
                split.down(seg,200);for(int y=190;y>=120;y-=10)split.move(seg,y);split.up(seg,120);
                split.unchangedExcept(initial,ch,seg,60);split.callbacks(8);
                check(Arrays.equals(coarse.snapshot(),split.snapshot()),"native event batching changed curve");
                float[] a=coarse.channel(ch).interpolateCurve(),b=split.channel(ch).interpolateCurve();
                check(Arrays.equals(a,b),"native event batching changed real interpolation");
                int[] drawn=coarse.render();
                check(!Arrays.equals(original,drawn),"native production drawing did not change");
                check(Arrays.equals(drawn,split.render()),"native production drawing depends on event batching");
            }finally{coarse.dispose();split.dispose();}
        }
        scenario(0,s->{s.down(2,200);s.move(2,120);near(s.level(0,2),60,"native upward displacement");
            s.move(2,200);s.up(2,200);near(s.level(0,2),50,"native coarse return path");s.callbacks(2);});
        scenario(0,s->{s.setLevel(0,2,99);s.down(2,200);s.move(2,120);near(s.level(0,2),100,"native upper clamp");
            s.move(2,200);s.up(2,200);near(s.level(0,2),90,"native reverse after upper clamp");s.callbacks(2);});
        scenario(0,s->{s.setLevel(0,2,1);s.down(2,120);s.move(2,200);near(s.level(0,2),0,"native lower clamp");
            s.move(2,120);s.up(2,120);near(s.level(0,2),10,"native reverse after lower clamp");s.callbacks(2);});
        scenario(0,s->{s.down(2,200);s.move(2,192);near(s.level(0,2),51,"native 8px");
            s.move(2,176);near(s.level(0,2),53,"native 16px");s.move(2,180);s.up(2,180);
            near(s.level(0,2),52.5f,"native 4px reverse");s.callbacks(3);});
        scenario(0,s->{float[] initial=s.snapshot();s.down(2,200);s.move(4,192);s.up(4,192);
            s.unchangedExcept(initial,0,2,51);s.callbacks(1);});
        scenario(0,s->{s.down(2,200);s.move(2,192);s.one(MotionEvent.ACTION_CANCEL,x(2),192);
            s.event(MotionEvent.ACTION_MOVE,0,new int[]{7},x(2),180);s.callbacks(1);
            s.down(1,200);s.move(1,192);s.up(1,192);near(s.level(0,2),51,"cancelled native segment changed");
            near(s.level(0,1),26,"native fresh segment");s.callbacks(2);});
        scenario(0,s->{s.down(2,200);s.move(2,192);s.two(MotionEvent.ACTION_POINTER_DOWN,x(2),192,360,192);
            s.two(MotionEvent.ACTION_MOVE,x(2),180,360,180);s.two(MotionEvent.ACTION_POINTER_UP,x(2),180,360,180);
            s.move(2,176);s.up(2,176);s.callbacks(1);
            s.down(3,200);s.move(3,192);s.up(3,192);near(s.level(0,2),51,"old multi-pointer segment changed");
            near(s.level(0,3),76,"native fresh post-pointer segment");s.callbacks(2);});
        scenario(0,s->{s.one(MotionEvent.ACTION_DOWN,10,200);s.move(2,120);s.up(2,120);
            s.callbacks(0);near(s.level(0,2),50,"native outside hit changed curve");
            s.down(2,200);s.move(2,200);s.up(2,200);s.callbacks(1);near(s.level(0,2),50,"native zero-motion changed curve");});
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle result=new Bundle();final Throwable[] failure={null};
        runOnMainSync(()->{try{run();}catch(Throwable error){failure[0]=error;}});
        result.putString("stream",failure[0]==null?count+" Android photo curves gesture checks passed":android.util.Log.getStackTraceString(failure[0]));
        finish(failure[0]==null?-1:0,result);
    }
}
