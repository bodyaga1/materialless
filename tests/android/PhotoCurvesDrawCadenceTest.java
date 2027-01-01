package app.materialless.photocurvescadencetest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.util.function.BooleanSupplier;
import java.util.concurrent.atomic.AtomicReference;

final class AndroidUtilities {
    static float density=1f;
    static int dp(float v){return (int)Math.ceil(v*density);}
}

public final class PhotoCurvesDrawCadenceTest extends Instrumentation {
    public static final class Host extends Activity {
        FrameLayout root;
        int preDraw,focusEpoch;
        @Override public void onWindowFocusChanged(boolean focused){
            super.onWindowFocusChanged(focused);focusEpoch++;
        }
        @Override public void onCreate(Bundle saved){
            super.onCreate(saved);
            AndroidUtilities.density=getResources().getDisplayMetrics().density;
            root=new FrameLayout(this);
            root.setBackgroundColor(0xff101010);
            setContentView(root);
            root.getViewTreeObserver().addOnPreDrawListener(()->{preDraw++;return true;});
        }
    }

    static final class Probe extends PhotoFilterCurvesControl {
        final PhotoFilterView.CurvesToolValue model;
        final boolean suppressInDraw;
        boolean inside;
        int draws,requests,pointArrays,callbacks,lastType=-1;
        int lifecycleEpoch,nonHardwareDraws;
        float lastMidtone;
        Probe(Context context,boolean suppress){this(context,new PhotoFilterView.CurvesToolValue(),suppress);}
        private Probe(Context context,PhotoFilterView.CurvesToolValue values,boolean suppress){
            super(context,values);model=values;suppressInDraw=suppress;
            setDelegate(()->callbacks++);
        }
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();lifecycleEpoch++;}
        @Override protected void onDetachedFromWindow(){lifecycleEpoch++;super.onDetachedFromWindow();}
        @Override protected void onVisibilityChanged(View changed,int visibility){super.onVisibilityChanged(changed,visibility);lifecycleEpoch++;}
        @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);lifecycleEpoch++;}
        @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);lifecycleEpoch++;}
        PhotoFilterView.CurvesValue active(){
            return switch(model.activeType){case 0->model.luminanceCurve;case 1->model.redCurve;case 2->model.greenCurve;case 3->model.blueCurve;default->throw new AssertionError();};
        }
        @Override public void invalidate(){
            if(inside){
                requests++;
                if(suppressInDraw)return;
            }
            super.invalidate();
        }
        @Override protected void onDraw(Canvas canvas){
            PhotoFilterView.CurvesValue value=active();
            float[] previous=value.cachedDataPoints;
            inside=true;
            try{super.onDraw(canvas);}finally{inside=false;}
            draws++;
            if(!canvas.isHardwareAccelerated())nonHardwareDraws++;
            if(previous!=value.cachedDataPoints)pointArrays++;
            lastType=model.activeType;lastMidtone=value.midtonesLevel;
        }
    }

    record WindowState(int focusEpoch,int lifecycleEpoch,boolean attached,boolean shown,
                       boolean windowVisible,boolean focused,boolean hardware) {
        boolean visibleHardware(){return attached&&shown&&windowVisible&&focused&&hardware;}
    }
    record Snapshot(long time,int pre,int draw,int request,int points,int nonHardware,WindowState state) {
        Sample minus(Snapshot old){
            return new Sample(time-old.time,pre-old.pre,draw-old.draw,request-old.request,
                              points-old.points,nonHardware-old.nonHardware,old.state,state);
        }
    }
    record Sample(long time,int pre,int draw,int request,int points,int nonHardware,WindowState start,WindowState end) {
        boolean valid(){return start.visibleHardware()&&end.visibleHardware()&&start.equals(end)&&nonHardware==0;}
        @Override public String toString(){return time+"ms preDraw="+pre+" draw="+draw+" invalidate="+request+
            " pointArrays="+points+" nonHardwareDraws="+nonHardware+" stableVisibleHardware="+valid()+
            " start="+start+" end="+end;}
    }
    static boolean stablePair(Sample[] pair){return pair[0].valid()&&pair[1].valid()&&pair[0].end.equals(pair[1].start);}

    int count;
    final StringBuilder diagnostics=new StringBuilder();
    Host host;
    Probe probe;
    void check(boolean yes,String label){if(!yes)throw new AssertionError(label);count++;}
    void main(Runnable action){
        AtomicReference<Throwable> failure=new AtomicReference<>();
        runOnMainSync(()->{try{action.run();}catch(Throwable error){failure.set(error);}});
        Throwable error=failure.get();
        if(error instanceof Error e)throw e;
        if(error instanceof RuntimeException e)throw e;
        if(error!=null)throw new AssertionError(error);
    }
    void await(BooleanSupplier condition,String label){
        long deadline=SystemClock.uptimeMillis()+3000;
        boolean[] ready={false};
        do{
            main(()->ready[0]=condition.getAsBoolean());
            if(ready[0])return;
            SystemClock.sleep(25);
        }while(SystemClock.uptimeMillis()<deadline);
        throw new AssertionError(label);
    }
    Snapshot snap(){
        Snapshot[] value={null};
        main(()->value[0]=new Snapshot(SystemClock.uptimeMillis(),host.preDraw,probe.draws,probe.requests,probe.pointArrays,
            probe.nonHardwareDraws,new WindowState(host.focusEpoch,probe.lifecycleEpoch,probe.isAttachedToWindow(),probe.isShown(),
                probe.getWindowVisibility()==View.VISIBLE,host.hasWindowFocus()&&probe.hasWindowFocus(),probe.isHardwareAccelerated())));
        return value[0];
    }
    Sample sample(String label){
        Snapshot start=snap();
        SystemClock.sleep(700);
        Sample delta=snap().minus(start);
        diagnostics.append(label).append(": ").append(delta).append('\n');
        return delta;
    }
    void settle(){SystemClock.sleep(500);}
    void event(int action,float x,float y,long down){
        MotionEvent touch=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        try{check(host.root.dispatchTouchEvent(touch),"native drag event not consumed");}finally{touch.recycle();}
    }
    void attach(boolean suppress){
        main(()->{
            host.root.removeAllViews();
            probe=new Probe(host,suppress);probe.setActualArea(20,20,280,320);
            host.root.addView(probe,new FrameLayout.LayoutParams(-1,-1));
        });
        await(()->probe.isAttachedToWindow()&&probe.isShown()&&probe.getWindowVisibility()==View.VISIBLE&&
                  host.hasWindowFocus()&&probe.isHardwareAccelerated()&&probe.getWidth()>=300&&probe.getHeight()>=340&&probe.draws>0,
              "native hardware-accelerated view never became visible");
        settle();
    }
    Sample[] runArm(boolean suppress){
        String label=suppress?"B suppresses in-draw invalidate":"A production invalidate";
        attach(suppress);
        Sample first=sample(label+" idle-1"),second=sample(label+" idle-2");
        Sample[] idle={first,second};
        if(!stablePair(idle)){
            diagnostics.append(label).append(" interrupted idle window; comparison inconclusive\n");
            main(()->host.root.removeView(probe));
            return idle;
        }
        // Draw and real model activity must agree even if the native framework coalesces invalidations.
        check(first.draw==first.points&&second.draw==second.points,label+" point-array count not tied to onDraw");
        check(first.draw==first.request&&second.draw==second.request,label+" in-draw invalidate count differs");
        final int priorDrag=snap().draw;
        main(()->{
            long down=SystemClock.uptimeMillis();
            event(MotionEvent.ACTION_DOWN,160,200,down);event(MotionEvent.ACTION_MOVE,160,120,down);event(MotionEvent.ACTION_UP,160,120,down);
            check(probe.callbacks==1,"native drag delegate not called once");
            check(Math.abs(probe.model.luminanceCurve.midtonesLevel-60)<.0001f,"native drag value not updated");
        });
        await(()->probe.draws>priorDrag&&probe.lastType==0&&Math.abs(probe.lastMidtone-60)<.0001f,label+" did not draw after drag");
        final int priorChannel=snap().draw;
        main(()->{probe.model.activeType=1;probe.invalidate();});
        await(()->probe.draws>priorChannel&&probe.lastType==1&&Math.abs(probe.lastMidtone-50)<.0001f,label+" did not draw after explicit channel switch");

        // Geometry-only setters currently do not invalidate. Observe, don't assume that
        // parent layout with unchanged child bounds invalidates the hardware display list.
        settle();int priorGeometry=snap().draw;
        main(()->{probe.setActualArea(24,22,272,310);host.root.requestLayout();});
        settle();
        diagnostics.append(label).append(" geometry-only layout draws=").append(snap().draw-priorGeometry).append('\n');
        final int priorExplicit=snap().draw;
        main(()->probe.invalidate());
        await(()->probe.draws>priorExplicit,label+" did not draw after explicit geometry invalidation");

        main(()->probe.setVisibility(View.INVISIBLE));settle();
        Sample hidden=sample(label+" invisible");
        check(hidden.draw==0&&hidden.points==0,label+" hidden control drew/allocated");
        final int priorShow=snap().draw;
        main(()->{probe.setVisibility(View.VISIBLE);probe.model.activeType=0;});
        await(()->probe.draws>priorShow&&probe.lastType==0&&Math.abs(probe.lastMidtone-60)<.0001f,label+" mode reentry not refreshed");
        main(()->host.root.removeView(probe));settle();
        Sample detached=sample(label+" detached");
        main(()->check(!probe.isAttachedToWindow(),label+" did not detach"));
        check(detached.draw==0&&detached.points==0,label+" detached control drew/allocated");
        return idle;
    }
    void run(){
        Intent intent=new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        host=(Host)startActivitySync(intent);
        try{
            Sample[] a=runArm(false);
            if(!stablePair(a)){diagnostics.append("classification=INCONCLUSIVE_UNSTABLE_WINDOW\n");return;}
            Sample[] b=runArm(true);
            if(!stablePair(b)){diagnostics.append("classification=INCONCLUSIVE_UNSTABLE_WINDOW\n");return;}
            boolean persistent=a[0].draw>=5&&a[1].draw>=5&&b[0].draw<=2&&b[1].draw<=2;
            diagnostics.append("classification=").append(persistent?"PERSISTENT_IN_DRAW_INVALIDATION":"NO_PERSISTENT_LOOP_PROVEN").append('\n');
        }finally{main(()->host.finish());}
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle result=new Bundle();Throwable failure=null;
        try{run();}catch(Throwable error){failure=error;}
        result.putString("stream",diagnostics.toString()+(failure==null?count+" Android photo curves draw cadence checks passed":android.util.Log.getStackTraceString(failure)));
        finish(failure==null?-1:0,result);
    }
}
