package app.materialless.timelinegeometrytest;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import java.util.ArrayList;

public final class VideoTimelineGeometryNativeTest extends Instrumentation {
    int count;
    final StringBuilder diagnostics=new StringBuilder();
    // Bound the native input transport error in pixels, never relax progress equality.
    static final float NATIVE_SUBPIXEL_LIMIT=1f/256f;
    static float progressFromDeliveredDelta(float initial,float down,float move,float width){
        return (float)Math.max(0d,Math.min(1d,initial+((double)move-down)/width));
    }
    void check(boolean yes,String label){if(!yes)throw new AssertionError(label);count++;}
    void near(float actual,float expected,String label){check(Math.abs(actual-expected)<.0001f,label+" actual="+actual+" expected="+expected);}

    static final class Timeline extends View {
        final Object mediaMetadataRetriever=new Object(); // readiness seam only; never decodes media
        float progressLeft=.25f,progressRight=.75f,playProgress=.5f,pressDx,maxProgressDiff=1f,minProgressDiff;
        boolean pressedLeft,pressedRight,pressedPlay;
        float drawnLeft,drawnRight,drawnPlay;
        float deliveredDown=Float.NaN,deliveredMove=Float.NaN;
        int downDeliveries,moveDeliveries;
        final RectF rect3=new RectF();
        final Paint shadowPaint=new Paint(Paint.ANTI_ALIAS_FLAG),whitePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Listener delegate=new Listener();
        // PRODUCTION_DELEGATE
        // PRODUCTION_TYPES
        static final class Listener implements VideoTimelineViewDelegate {
            float play=Float.NaN,left=Float.NaN,right=Float.NaN;
            final ArrayList<Integer> starts=new ArrayList<>(),stops=new ArrayList<>();
            public void didStartDragging(int type){starts.add(type);}public void didStopDragging(int type){stops.add(type);}
            public void onPlayProgressChanged(float p){play=p;}public void onLeftProgressChanged(float p){left=p;}public void onRightProgressChanged(float p){right=p;}
        }
        Timeline(Context c){super(c);setWillNotDraw(false);shadowPaint.setColor(0x26000000);whitePaint.setColor(Color.WHITE);}
        // Use the fixture's real configuration-context density with the production dp rounding contract.
        int dp(float v){return (int)Math.ceil(v*getResources().getDisplayMetrics().density);}
        float dpf2(float v){return v*getResources().getDisplayMetrics().density;}
        int narrowFixtureWidth(){return (int)Math.floor(dpf2(12)*2+dp(20))+1;}
        @Override public boolean dispatchTouchEvent(MotionEvent event){
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN){deliveredDown=event.getX();downDeliveries++;}
            if(event.getActionMasked()==MotionEvent.ACTION_MOVE){deliveredMove=event.getX();moveDeliveries++;}
            return super.dispatchTouchEvent(event);
        }
        // PRODUCTION_GEOMETRY
        // PRODUCTION_TOUCH
        // PRODUCTION_PLAYHEAD
        @Override protected void onDraw(Canvas canvas){
            // Actual production trim-coordinate prefix; thumbnail drawing deliberately omitted.
            // PRODUCTION_TRIM_COORDINATES
            drawnLeft=startX;drawnRight=endX;
            drawProgress(canvas,playProgress,1f,whitePaint);
            drawnPlay=rect3.centerX();
        }
        float reference(Canvas canvas,float p){drawProgress(canvas,p,1f,whitePaint);return rect3.centerX();}
    }

    final class Scenario {
        final FrameLayout root;
        final Timeline timeline;
        final int height;
        int width;
        long downTime;
        Bitmap bitmap;
        Canvas canvas;
        Scenario(int densityDpi,int width){
            Configuration configuration=new Configuration(getTargetContext().getResources().getConfiguration());
            configuration.densityDpi=densityDpi;
            Context context=getTargetContext().createConfigurationContext(configuration);
            near(context.getResources().getDisplayMetrics().density,densityDpi/160f,"requested fixture density not applied");
            root=new FrameLayout(context);timeline=new Timeline(context);height=timeline.dp(52);
            root.addView(timeline,new FrameLayout.LayoutParams(-1,-1));resize(width);
        }
        void resize(int size){
            width=size;
            root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            root.layout(0,0,width,height);
            check(root.getWidth()==width&&timeline.getMeasuredWidth()==width&&timeline.getWidth()==width,"native exact layout width mismatch");
            if(bitmap!=null)bitmap.recycle();
            bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);canvas=new Canvas(bitmap);
        }
        void render(){bitmap.eraseColor(Color.TRANSPARENT);root.draw(canvas);}
        float pixel(float p){return timeline.reference(canvas,p);}
        boolean touch(int action,float x){
            long now=SystemClock.uptimeMillis();if(action==MotionEvent.ACTION_DOWN)downTime=now;
            MotionEvent event=MotionEvent.obtain(downTime,now,action,x,height*.5f,0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{return root.dispatchTouchEvent(event);}finally{event.recycle();}
        }
        void drag(int type,float from,float to){
            check(touch(MotionEvent.ACTION_DOWN,from),"native DOWN not consumed");
            check(timeline.delegate.starts.size()==1&&timeline.delegate.starts.get(0)==type,"wrong native hit priority");
            check(touch(MotionEvent.ACTION_MOVE,to),"native MOVE not consumed");
            check(touch(MotionEvent.ACTION_UP,to),"native UP not consumed");
            check(timeline.delegate.stops.size()==1&&timeline.delegate.stops.get(0)==type,"incorrect native terminal callback");
        }
        void dispose(){if(bitmap!=null){bitmap.recycle();bitmap=null;}root.removeAllViews();}
    }
    void run(){
        tryScenario(160,300,s->{s.render();float x=s.timeline.drawnPlay;s.drag(Timeline.TYPE_PROGRESS,x,x);near(s.timeline.playProgress,.5f,"zero-motion playhead");near(s.timeline.delegate.play,.5f,"zero-motion play callback");});
        tryScenario(160,300,s->{s.render();float x=s.timeline.drawnLeft;s.drag(Timeline.TYPE_LEFT,x,x);near(s.timeline.progressLeft,.25f,"zero-motion left trim");});
        tryScenario(160,300,s->{s.render();float x=s.timeline.drawnRight;s.drag(Timeline.TYPE_RIGHT,x,x);near(s.timeline.progressRight,.75f,"zero-motion right trim");});
        tryScenario(208,391,s->{s.timeline.progressLeft=.253f;s.timeline.progressRight=.753f;s.render();
            near(s.timeline.drawnLeft,s.pixel(.253f),"fractional left renderer and playhead disagree");near(s.timeline.drawnRight,s.pixel(.753f),"fractional right renderer and playhead disagree");
            s.drag(Timeline.TYPE_LEFT,s.timeline.drawnLeft+.6f,s.timeline.drawnLeft+.6f);near(s.timeline.progressLeft,.253f,"fractional off-center hold shifted trim");});
        tryScenario(208,390,s->{s.render();s.drag(Timeline.TYPE_LEFT,s.timeline.drawnLeft,s.pixel(0));near(s.timeline.progressLeft,0f,"fractional drawn left endpoint unreachable");});
        tryScenario(208,390,s->{s.render();s.drag(Timeline.TYPE_RIGHT,s.timeline.drawnRight,s.pixel(1));near(s.timeline.progressRight,1f,"fractional drawn right endpoint unreachable");});
        tryScenario(208,390,s->{s.timeline.playProgress=.26f;s.render();float x=s.pixel(.55f);check(s.touch(MotionEvent.ACTION_DOWN,x),"native interior tap rejected");
            near(s.timeline.playProgress,.55f,"interior tap not at drawn time");near(s.timeline.delegate.play,.55f,"interior tap callback");check(s.touch(MotionEvent.ACTION_UP,x),"native interior tap termination");});
        tryScenario(160,300,s->{s.timeline.maxProgressDiff=.5f;s.render();s.drag(Timeline.TYPE_LEFT,s.timeline.drawnLeft,s.pixel(.125f));near(s.timeline.progressLeft,.125f,"max-span left");near(s.timeline.progressRight,.625f,"max-span right");});
        tryScenario(160,300,s->{s.timeline.minProgressDiff=.25f;s.render();s.drag(Timeline.TYPE_RIGHT,s.timeline.drawnRight,s.pixel(.375f));near(s.timeline.progressRight,.5f,"min-span constraint");});
        tryScenario(160,300,s->{s.render();s.drag(Timeline.TYPE_PROGRESS,s.timeline.drawnPlay,s.pixel(1));near(s.timeline.playProgress,.75f,"playhead escaped trim range");});
        tryScenario(160,300,s->{s.timeline.playProgress=s.timeline.progressLeft;s.render();float x=s.timeline.drawnPlay;
            check(s.touch(MotionEvent.ACTION_DOWN,x),"native overlap hit rejected");check(s.timeline.delegate.starts.get(0)==Timeline.TYPE_PROGRESS,"playhead lost overlap priority");
            check(s.touch(MotionEvent.ACTION_CANCEL,x),"native CANCEL rejected");check(!s.timeline.pressedPlay&&s.timeline.delegate.stops.size()==1,"CANCEL left active playhead");});
        tryScenario(160,300,s->{s.render();float x=s.timeline.drawnLeft-s.timeline.dp(15);s.drag(Timeline.TYPE_LEFT,x,x);near(s.timeline.progressLeft,.25f,"trim hit width or grab offset changed");});
        tryScenario(208,60,s->{s.resize(s.timeline.narrowFixtureWidth());
            float track=s.width-s.timeline.dpf2(12)*2-s.timeline.dp(20);
            check(track>0f&&track<=1.0001f,"native minimum positive track: "+track);
            near(s.pixel(1)-s.pixel(0),track,"narrow native rendered span");
            s.render();near(s.timeline.drawnLeft,s.pixel(.25f),"narrow fractional left boundary");near(s.timeline.drawnRight,s.pixel(.75f),"narrow fractional right boundary");
            s.timeline.progressLeft=0;s.timeline.progressRight=1;s.render();
            float initial=s.timeline.playProgress,origin=s.timeline.dpf2(12)+s.timeline.dp(10);
            float requestedDown=s.timeline.drawnPlay,requestedMove=s.pixel(.9f);
            near(progressFromDeliveredDelta(initial,requestedDown,requestedMove,track),.9f,"narrow requested renderer mapping");
            s.drag(Timeline.TYPE_PROGRESS,requestedDown,requestedMove);
            float deliveredDown=s.timeline.deliveredDown,deliveredMove=s.timeline.deliveredMove;
            float expectedGrab=deliveredDown-(origin+track*initial);
            float expected=progressFromDeliveredDelta(initial,deliveredDown,deliveredMove,track);
            diagnostics.append("narrow track=").append(track).append(" origin=").append(origin)
                .append(" requestedDown=").append(requestedDown).append(" requestedMove=").append(requestedMove)
                .append(" deliveredDown=").append(deliveredDown).append(" deliveredMove=").append(deliveredMove)
                .append(" grab=").append(s.timeline.pressDx).append(" expected=").append(expected)
                .append(" actual=").append(s.timeline.playProgress).append('\n');
            check(s.timeline.downDeliveries==1&&s.timeline.moveDeliveries==1,"native narrow input not delivered exactly once");
            check(Math.abs(deliveredDown-requestedDown)<=NATIVE_SUBPIXEL_LIMIT &&
                  Math.abs(deliveredMove-requestedMove)<=NATIVE_SUBPIXEL_LIMIT,"native narrow subpixel input mismatch");
            near(s.timeline.pressDx,expectedGrab,"native narrow grab offset");
            near(s.timeline.playProgress,expected,"very narrow delivered-input mapping");
            near(s.timeline.delegate.play,expected,"very narrow delivered-input callback");});
        tryScenario(160,44,s->{s.render();check(!s.touch(MotionEvent.ACTION_DOWN,22)&&s.timeline.delegate.starts.isEmpty(),"zero-width native track accepted touch");});
        tryScenario(160,300,s->{s.render();check(s.touch(MotionEvent.ACTION_DOWN,s.timeline.drawnPlay),"resize drag precondition");s.resize(44);
            check(s.touch(MotionEvent.ACTION_MOVE,22),"active drag lost during narrow resize");check(Float.isNaN(s.timeline.delegate.play)&&s.timeline.playProgress==.5f,"zero-width divide or callback");
            check(s.touch(MotionEvent.ACTION_CANCEL,22)&&s.timeline.delegate.stops.size()==1&&!s.timeline.pressedPlay,"resize cancellation left handle active");});
    }
    interface TestCase {void run(Scenario scenario);}
    void tryScenario(int density,int width,TestCase test){Scenario scenario=new Scenario(density,width);try{test.run(scenario);}finally{scenario.dispose();}}
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle result=new Bundle();final Throwable[] failure={null};
        runOnMainSync(()->{try{run();}catch(Throwable t){failure[0]=t;}});
        result.putString("stream",diagnostics.toString()+(failure[0]==null?count+" Android video timeline geometry checks passed":android.util.Log.getStackTraceString(failure[0])));
        finish(failure[0]==null?-1:0,result);
    }
}
