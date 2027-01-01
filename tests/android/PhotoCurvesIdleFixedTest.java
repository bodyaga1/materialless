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
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.concurrent.atomic.AtomicReference;
import app.materialless.photocurvescadencetest.PhotoFilterView.CurvesToolValue;
import static android.view.View.VISIBLE;
import static android.view.View.INVISIBLE;

final class AndroidUtilities {
    static float density=1f;
    static int dp(float v){return (int)Math.ceil(v*density);}
}

public final class PhotoCurvesIdleFixedTest extends Instrumentation {
    public static final class Host extends Activity {
        FrameLayout root;
        int preDraw,focusEpoch;
        @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);focusEpoch++;}
        @Override public void onCreate(Bundle saved){super.onCreate(saved);AndroidUtilities.density=getResources().getDisplayMetrics().density;
            root=new FrameLayout(this);root.setBackgroundColor(0xff101010);setContentView(root);
            root.getViewTreeObserver().addOnPreDrawListener(()->{preDraw++;return true;});}
    }
    record Geometry(float x,float y,float width,float height) {
        void apply(Probe p){p.setActualArea(x,y,width,height);}
    }
    static final class Probe extends PhotoFilterCurvesControl {
        final PhotoFilterView.CurvesToolValue model;
        final Field geometryField;
        boolean inside;
        int draws,requests,inDrawRequests,pointArrays,callbacks,lastType=-1,requestsAtCallback;
        int lifecycleEpoch,nonHardwareDraws;
        float lastMidtone,delegateMidtone;
        Geometry lastGeometry;
        Probe(Context context){this(context,new PhotoFilterView.CurvesToolValue());}
        private Probe(Context context,PhotoFilterView.CurvesToolValue values){
            super(context,values);model=values;
            try{geometryField=PhotoFilterCurvesControl.class.getDeclaredField("actualArea");geometryField.setAccessible(true);}catch(ReflectiveOperationException e){throw new AssertionError(e);}
            setDelegate(()->{callbacks++;requestsAtCallback=requests;delegateMidtone=active().midtonesLevel;});
        }
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();lifecycleEpoch++;}
        @Override protected void onDetachedFromWindow(){lifecycleEpoch++;super.onDetachedFromWindow();}
        @Override protected void onVisibilityChanged(View changed,int visibility){super.onVisibilityChanged(changed,visibility);lifecycleEpoch++;}
        @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);lifecycleEpoch++;}
        @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);lifecycleEpoch++;}
        PhotoFilterView.CurvesValue active(){return switch(model.activeType){case 0->model.luminanceCurve;case 1->model.redCurve;case 2->model.greenCurve;case 3->model.blueCurve;default->throw new AssertionError();};}
        Geometry geometry(){try{RectOld r=(RectOld)geometryField.get(this);return new Geometry(r.x,r.y,r.width,r.height);}catch(IllegalAccessException e){throw new AssertionError(e);}}
        @Override public void invalidate(){requests++;if(inside)inDrawRequests++;super.invalidate();}
        @Override protected void onDraw(Canvas canvas){
            PhotoFilterView.CurvesValue value=active();float[] previous=value.cachedDataPoints;
            inside=true;try{super.onDraw(canvas);}finally{inside=false;}
            draws++;if(!canvas.isHardwareAccelerated())nonHardwareDraws++;
            if(previous!=value.cachedDataPoints)pointArrays++;
            lastType=model.activeType;lastMidtone=value.midtonesLevel;lastGeometry=geometry();
        }
    }
    // Extract the actual caller blocks; only unrelated tool views/radios are local peers.
    // No PhotoFilterView constructor, bitmap, texture view or GL thread can run.
    static final class RadioPeer {boolean checked;void setChecked(boolean value,boolean animated){checked=value;}}
    static final class ModeController {
        final Probe curvesControl;
        final PhotoFilterView.CurvesToolValue curvesToolValue;
        final View blurControl,blurLayout,curveLayout,recyclerListView;
        final RadioPeer[] curveRadioButton=new RadioPeer[4];
        final FrameLayout[] channels=new FrameLayout[4];
        int selectedTool=2,blurType;
        ModeController(Context context,Probe p){curvesControl=p;curvesToolValue=p.model;
            blurControl=new View(context);blurLayout=new View(context);curveLayout=new View(context);recyclerListView=new View(context);
            for(int i=0;i<4;i++){curveRadioButton[i]=new RadioPeer();FrameLayout frameLayout1=channels[i]=new FrameLayout(context);frameLayout1.setTag(i);
                // EXTRACT_CHANNEL_CLICK
            }
        }
        void updateSelectedBlurType(){throw new AssertionError("blur activation not in scope");}
        // EXTRACT_SWITCH_MODE
        void mode(int selected){selectedTool=selected;switchMode();}
        boolean checked(int type){for(int i=0;i<4;i++)if(curveRadioButton[i].checked!=(i==type))return false;return true;}
    }
    record WindowState(int focusEpoch,int lifecycleEpoch,boolean attached,boolean shown,boolean windowVisible,boolean focused,boolean hardware) {
        boolean visibleHardware(){return attached&&shown&&windowVisible&&focused&&hardware;}
    }
    record Snapshot(long time,int pre,int draw,int request,int inDraw,int points,int nonHardware,WindowState state) {
        Sample minus(Snapshot old){return new Sample(time-old.time,pre-old.pre,draw-old.draw,request-old.request,inDraw-old.inDraw,points-old.points,nonHardware-old.nonHardware,old.state,state);}
    }
    record Sample(long time,int pre,int draw,int request,int inDraw,int points,int nonHardware,WindowState start,WindowState end) {
        boolean valid(){return start.visibleHardware()&&end.visibleHardware()&&start.equals(end)&&nonHardware==0;}
        @Override public String toString(){return time+"ms preDraw="+pre+" draw="+draw+" invalidate="+request+" inDraw="+inDraw+" pointArrays="+points+" nonHardware="+nonHardware+" stableVisibleHardware="+valid()+" start="+start+" end="+end;}
    }
    int checks,pairs,geometryDraws;
    final StringBuilder diagnostics=new StringBuilder();
    Host host;Probe probe;ModeController controller;
    void check(boolean yes,String label){if(!yes)throw new AssertionError(label);checks++;}
    void main(Runnable action){AtomicReference<Throwable> failure=new AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable error){failure.set(error);}});
        Throwable error=failure.get();if(error instanceof Error e)throw e;if(error instanceof RuntimeException e)throw e;if(error!=null)throw new AssertionError(error);}
    void await(BooleanSupplier condition,String label){long deadline=SystemClock.uptimeMillis()+3000;boolean[] ready={false};do{main(()->ready[0]=condition.getAsBoolean());if(ready[0])return;SystemClock.sleep(25);}while(SystemClock.uptimeMillis()<deadline);throw new AssertionError(label);}
    Snapshot snap(){Snapshot[] out={null};main(()->out[0]=new Snapshot(SystemClock.uptimeMillis(),host.preDraw,probe.draws,probe.requests,probe.inDrawRequests,probe.pointArrays,probe.nonHardwareDraws,
        new WindowState(host.focusEpoch,probe.lifecycleEpoch,probe.isAttachedToWindow(),probe.isShown(),probe.getWindowVisibility()==View.VISIBLE,host.hasWindowFocus()&&probe.hasWindowFocus(),probe.isHardwareAccelerated())));return out[0];}
    Sample sample(String label){
        Snapshot before=snap();SystemClock.sleep(700);Sample delta=snap().minus(before);diagnostics.append(label).append(": ").append(delta).append('\n');return delta;
    }
    void settle(){SystemClock.sleep(500);}
    void quietPair(String label){
        settle();Sample a=sample(label+"-1"),b=sample(label+"-2");
        check(a.valid()&&b.valid()&&a.end.equals(b.start),label+" unstable hardware window (inconclusive, not passing)");
        for(Sample s:new Sample[]{a,b}){check(s.draw<=2,label+" persistent actual hardware draws: "+s.draw);
            check(s.inDraw==0,label+" production onDraw requested another frame");check(s.draw==s.points,label+" real model allocation counter mismatch");}
        pairs++;
    }
    void event(int action,float x,float y,long down){MotionEvent touch=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        try{check(host.root.dispatchTouchEvent(touch),"native curve drag event not consumed");}finally{touch.recycle();}}
    void attach(Geometry initial){main(()->{probe=new Probe(host);initial.apply(probe);host.root.addView(probe,new FrameLayout.LayoutParams(-1,-1));controller=new ModeController(host,probe);});
        await(()->probe.isAttachedToWindow()&&probe.isShown()&&probe.getWindowVisibility()==View.VISIBLE&&host.hasWindowFocus()&&probe.hasWindowFocus()&&probe.isHardwareAccelerated()&&probe.getWidth()>=300&&probe.getHeight()>=340&&probe.draws>0&&initial.equals(probe.lastGeometry),"native hardware view did not draw initial geometry");
        main(()->check(probe.nonHardwareDraws==0&&probe.inDrawRequests==0&&probe.model.luminanceCurve.cachedDataPoints!=null,"initial native draw must be hardware, publish actual curve, and not loop"));
    }
    void changedGeometry(Geometry value){
        int[] before={0},nonHardware={0},width={0},height={0};
        main(()->{before[0]=probe.draws;nonHardware[0]=probe.nonHardwareDraws;width[0]=probe.getWidth();height[0]=probe.getHeight();int requests=probe.requests;
            check(!value.equals(probe.geometry()),"geometry precondition differs");value.apply(probe);
            check(value.equals(probe.geometry())&&probe.requests==requests+1,"actual geometry-only setter must invalidate exactly once");});
        await(()->probe.draws>before[0]&&value.equals(probe.lastGeometry),"changed geometry did not reach actual hardware onDraw without parent requestLayout");
        main(()->check(probe.nonHardwareDraws==nonHardware[0]&&probe.getWidth()==width[0]&&probe.getHeight()==height[0]&&probe.inDrawRequests==0,"geometry draw without changed View bounds or self-invalidation"));geometryDraws++;
    }
    void channel(int type){int[] before={0},nonHardware={0};main(()->{before[0]=probe.draws;nonHardware[0]=probe.nonHardwareDraws;int requests=probe.requests;
        check(controller.channels[type].performClick(),"actual extracted channel click listener absent");
        check(probe.model.activeType==type&&controller.checked(type)&&probe.requests==requests+1,"actual channel selection/reselection explicitly invalidates");});
        await(()->probe.draws>before[0]&&probe.lastType==type,"actual channel redraw missing");main(()->check(probe.nonHardwareDraws==nonHardware[0]&&probe.inDrawRequests==0,"channel actual hardware draw/no loop"));}
    void visibleModeReset(){int[] before={0};main(()->{before[0]=probe.draws;int requests=probe.requests;
        check(probe.getVisibility()==VISIBLE&&probe.model.activeType!=0,"visible non-default channel reset precondition");controller.mode(2);
        check(probe.getVisibility()==VISIBLE&&probe.model.activeType==0&&controller.checked(0)&&probe.requests==requests+1,"actual visible-to-visible reset must explicitly invalidate");});
        await(()->probe.draws>before[0]&&probe.lastType==0,"visible mode reset did not really redraw");
        main(()->{int requests=probe.requests;controller.mode(2);check(probe.model.activeType==0&&controller.checked(0)&&probe.requests==requests,"unchanged visible luminance mode must not add invalidation");});}
    void drag(Geometry geometry){int[] prior={0};float[][] oldCache={null};
        main(()->{prior[0]=probe.draws;oldCache[0]=probe.active().cachedDataPoints;int requests=probe.requests;
            check(probe.model.activeType==0&&probe.callbacks==0&&oldCache[0]!=null&&Math.abs(probe.active().midtonesLevel-50)<.0001f,"native drag initial real curve");
            float x=geometry.x+geometry.width/2f,y=geometry.y+geometry.height/2f;long down=SystemClock.uptimeMillis();
            event(MotionEvent.ACTION_DOWN,x,y,down);event(MotionEvent.ACTION_MOVE,x,y-80,down);event(MotionEvent.ACTION_UP,x,y-80,down);
            check(probe.callbacks==1&&Math.abs(probe.model.luminanceCurve.midtonesLevel-60)<.0001f&&Math.abs(probe.delegateMidtone-60)<.0001f&&probe.requestsAtCallback>requests,"one actual drag callback with changed model and earlier invalidate");});
        await(()->probe.draws>prior[0]&&probe.lastType==0&&Math.abs(probe.lastMidtone-60)<.0001f,"gesture did not redraw actual changed midpoint");
        main(()->{float[] current=probe.active().cachedDataPoints;check(current!=null&&current!=oldCache[0]&&!Arrays.equals(current,oldCache[0])&&probe.inDrawRequests==0&&probe.nonHardwareDraws==0,"actual post-hardware-draw cache published; no GL/cache timing claim before draw");});
    }
    void hideShowDetach(){channel(3);main(()->{controller.mode(0);check(probe.getVisibility()==INVISIBLE&&probe.model.activeType==3,"actual mode hides control without altering active type");});
        settle();Sample hidden=sample("hidden");check(hidden.start.attached&&hidden.end.attached&&!hidden.start.shown&&!hidden.end.shown&&hidden.start.equals(hidden.end)&&hidden.draw==0&&hidden.points==0&&hidden.inDraw==0&&hidden.nonHardware==0,"real hidden control was not drawing/allocating");
        int[] prior={0};main(()->{prior[0]=probe.draws;controller.mode(2);check(probe.getVisibility()==VISIBLE&&probe.model.activeType==0&&controller.checked(0),"actual mode reentry resets channel");});
        await(()->probe.draws>prior[0]&&probe.lastType==0&&Math.abs(probe.lastMidtone-60)<.0001f&&probe.isShown(),"actual reentry restored changed luminance display");
        main(()->host.root.removeView(probe));settle();Sample detached=sample("detached");check(!detached.start.attached&&!detached.end.attached&&detached.start.equals(detached.end)&&detached.draw==0&&detached.points==0&&detached.inDraw==0&&detached.nonHardware==0,"detached control drew/allocated");
    }
    void run(){Intent intent=new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);host=(Host)startActivitySync(intent);
        try{
            Geometry initial=new Geometry(20,20,280,320),changed=new Geometry(24,22,272,310);attach(initial);quietPair("production initial idle");
            // Every individual bound changes without modifying the parent or View measured size.
            changedGeometry(new Geometry(24,20,280,320));changedGeometry(new Geometry(24,22,280,320));changedGeometry(new Geometry(24,22,272,320));changedGeometry(changed);
            main(()->{int requests=probe.requests;for(int i=0;i<30;i++)changed.apply(probe);
                check(changed.equals(probe.geometry())&&probe.requests==requests,"identical actual geometry setters must not invalidate");});quietPair("same geometry idle");
            channel(1);channel(1);visibleModeReset();drag(changed);quietPair("post-interaction production idle");hideShowDetach();
            main(()->check(probe.inDrawRequests==0&&probe.nonHardwareDraws==0&&probe.callbacks==1,"strict unsuppressed native draw/invalidate totals"));check(pairs==3&&geometryDraws==4,"complete strict fixture coverage");
        }finally{main(()->host.finish());}
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();Throwable failure=null;try{run();}catch(Throwable e){failure=e;}
        result.putString("stream",diagnostics.toString()+(failure==null?checks+" Android photo curves idle fixed checks passed; stablePairs="+pairs+" geometryDraws="+geometryDraws:android.util.Log.getStackTraceString(failure)));finish(failure==null?-1:0,result);}
}
