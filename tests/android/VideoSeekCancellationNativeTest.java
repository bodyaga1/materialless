package app.materialless.videoseektest;

import android.animation.*;
import android.app.*;
import android.content.*;
import android.content.res.Resources;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

// Standalone adapters for app density, UI queue, and math only.
final class AndroidUtilities {
    static int dp(float value){return (int)Math.ceil(value*Resources.getSystem().getDisplayMetrics().density);}
    static float lerp(float a,float b,float t){return a+(b-a)*t;}
    static void runOnUIThread(Runnable task,long delay){new Handler(Looper.getMainLooper()).postDelayed(task,delay);}
}
final class MathUtils {static float clamp(float value,float min,float max){return Math.max(min,Math.min(max,value));}}
final class Utilities {static float clamp(float value,float max,float min){return Math.max(min,Math.min(max,value));}}
final class C {static final long TIME_UNSET=-1;}
final class Timeline {float getLeftProgress(){return 0;}float getRightProgress(){return 1;}}
final class WebPreview {
    boolean isControllable(){return false;}
    boolean isYouTube(){return false;}
    boolean hasYoutubeStoryboards(){return false;}
}

public class VideoSeekCancellationNativeTest extends Instrumentation {
    public static final class Host extends Activity {}
    static int dp(float v){return AndroidUtilities.dp(v);}
    int count;
    void check(boolean ok,String label){if(!ok)throw new AssertionError(label);count++;}
    void main(Runnable task){
        AtomicReference<Throwable> failure=new AtomicReference<>();
        runOnMainSync(()->{try{task.run();}catch(Throwable t){failure.set(t);}});
        if(failure.get()!=null)throw new AssertionError(failure.get());
    }
    void await(BooleanSupplier condition,String label){
        long deadline=SystemClock.uptimeMillis()+2500;
        AtomicBoolean done=new AtomicBoolean();
        do {
            main(()->done.set(condition.getAsBoolean()));
            if(done.get()){count++;return;}
            SystemClock.sleep(16);
        } while(SystemClock.uptimeMillis()<deadline);
        throw new AssertionError(label);
    }
    final class Root extends FrameLayout {
        int disallowCalls,allowCalls;
        Root(Context c){super(c);}
        @Override public void requestDisallowInterceptTouchEvent(boolean disallow){
            if(disallow)disallowCalls++;else allowCalls++;
            super.requestDisallowInterceptTouchEvent(disallow);
        }
    }
    final class Preview extends View {
        boolean ready;
        int scrubs;
        Preview(Context c){super(c);setBackgroundColor(0xff334466);setAlpha(0f);}
        boolean isReady(){return ready;}
        void setProgress(Object message,float progress,int width){scrubs++;}
        void setProgressForYouTube(WebPreview ignored,float progress,int width){throw new AssertionError("remote preview is not part of this test");}
    }
    final class Scenario {
        final Root root;
        final View videoPlayerSeekbarView,videoTimelineViewContainer;
        final VideoPlayerControlFrameLayout videoPlayerControlFrameLayout;
        final Preview videoPreviewFrame;
        final VideoPlayerSeekBar videoPlayerSeekbar;
        final Timeline videoTimelineView=new Timeline();
        final Object videoPlayer=new Object(),currentMessageObject=new Object();
        final WebPreview photoViewerWebView=null;
        AnimatorSet videoPreviewFrameAnimation;
        boolean needShowOnReady,inPreview;
        int seeks,lastSeek;
        float seekToProgressPending;
        long downTime;
        final int width,height=dp(48);
        long getVideoDuration(){return 10000;}
        void seekVideoOrWebTo(int position){seeks++;lastSeek=position;}
        final class VideoPlayerControlFrameLayout extends FrameLayout {
            float progress=1f;
            VideoPlayerControlFrameLayout(Context c){super(c);}
            // PRODUCTION_TOUCH
        }
        // PRODUCTION_PREVIEW
        final Runnable readyCallback=/* PRODUCTION_READY */;
        Scenario(Host host){
            root=new Root(host);
            width=Math.min(dp(300),host.getResources().getDisplayMetrics().widthPixels-dp(8));
            videoPlayerControlFrameLayout=new VideoPlayerControlFrameLayout(host);
            videoPlayerSeekbarView=new View(host);
            videoPlayerControlFrameLayout.addView(videoPlayerSeekbarView,new FrameLayout.LayoutParams(-1,-1));
            root.addView(videoPlayerControlFrameLayout,new FrameLayout.LayoutParams(width,height,Gravity.TOP|Gravity.LEFT));
            videoTimelineViewContainer=new View(host);videoTimelineViewContainer.setVisibility(View.GONE);
            videoPreviewFrame=new Preview(host);
            FrameLayout.LayoutParams previewParams=new FrameLayout.LayoutParams(dp(96),dp(56),Gravity.TOP|Gravity.LEFT);
            previewParams.topMargin=height+dp(12);root.addView(videoPreviewFrame,previewParams);
            videoPlayerSeekbar=new VideoPlayerSeekBar(videoPlayerSeekbarView);
            videoPlayerSeekbar.setSize(width,height);videoPlayerSeekbar.setProgress(.25f,false);
            // PRODUCTION_DELEGATE
            videoPlayerSeekbar.setDelegate(seekBarDelegate);
            host.setContentView(root);
        }
        boolean touch(int action,float x){
            long now=SystemClock.uptimeMillis();
            if(action==MotionEvent.ACTION_DOWN)downTime=now;
            MotionEvent event=MotionEvent.obtain(downTime,now,action,x, height*.5f,0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{return root.dispatchTouchEvent(event);}finally{event.recycle();}
        }
        void drag(boolean ready){
            check(root.isAttachedToWindow()&&videoPlayerControlFrameLayout.getWidth()==width,"native control not laid out");
            videoPreviewFrame.ready=ready;
            check(touch(MotionEvent.ACTION_DOWN,videoPlayerSeekbar.getThumbX()+dp(2)),"native DOWN not consumed");
            check(touch(MotionEvent.ACTION_MOVE,width*.75f),"native MOVE not consumed");
            check(videoPlayerSeekbar.isDragging()&&videoPreviewFrame.scrubs==1&&root.disallowCalls>0,"native drag inactive or not intercepted");
            check(ready?videoPreviewFrame.getTag()!=null:needShowOnReady,"initial preview state wrong");
        }
        void cancel(int action,float expected){
            int allows=root.allowCalls;
            check(touch(action,width*.75f),"active drag cancellation not consumed");
            check(!videoPlayerSeekbar.isDragging()&&!videoPlayerSeekbar.pressedDelayed,"cancel left active or delayed drag");
            check(!needShowOnReady&&videoPreviewFrame.getTag()==null,"cancel left preview shown or requested");
            check(root.allowCalls>allows,"cancellation did not release parent interception");
            check(seeks==0&&Math.abs(videoPlayerSeekbar.getProgress()-expected)<.01f,"cancel committed scrub or lost playhead");
        }
        void lateReady(){videoPreviewFrame.ready=true;readyCallback.run();check(!needShowOnReady&&videoPreviewFrame.getTag()==null,"late ready revived preview");}
    }
    Scenario setup(Host host){
        AtomicReference<Scenario> result=new AtomicReference<>();main(()->result.set(new Scenario(host)));waitForIdleSync();
        Scenario scenario=result.get();
        await(()->scenario.root.isAttachedToWindow()&&scenario.root.isShown()
            &&scenario.root.getWindowVisibility()==View.VISIBLE&&host.hasWindowFocus()
            &&scenario.videoPlayerControlFrameLayout.isShown()
            &&scenario.videoPlayerControlFrameLayout.getWidth()==scenario.width,"control attachment/layout/focus timeout");
        return scenario;
    }
    void run(Host host){
        Scenario ready=setup(host);
        main(()->{check(ValueAnimator.areAnimatorsEnabled(),"native property animations disabled; cannot verify show/hide motion");
            ready.drag(true);
            check(ready.videoPreviewFrameAnimation!=null&&ready.videoPreviewFrameAnimation.isStarted(),"ready preview animation did not start");});
        await(()->ready.videoPreviewFrameAnimation==null&&Math.abs(ready.videoPreviewFrame.getAlpha()-1f)<.01f,"ready preview never opened");
        main(()->{ready.cancel(MotionEvent.ACTION_CANCEL,.25f);
            check(ready.videoPreviewFrameAnimation!=null&&ready.videoPreviewFrameAnimation.isStarted(),"ready preview hide animation did not start");});
        await(()->ready.videoPreviewFrameAnimation==null&&ready.videoPreviewFrame.getAlpha()<.01f,"ready preview never hid");
        main(ready::lateReady);

        Scenario pending=setup(host);
        main(()->{pending.drag(false);pending.cancel(MotionEvent.ACTION_CANCEL,.25f);pending.lateReady();
            check(pending.videoPreviewFrame.getAlpha()<.01f&&pending.videoPreviewFrameAnimation==null,"pending cancellation started an animation");});

        Scenario hidden=setup(host);
        main(()->{hidden.drag(true);hidden.videoPlayerControlFrameLayout.progress=.4f;
            hidden.cancel(MotionEvent.ACTION_MOVE,.25f);hidden.touch(MotionEvent.ACTION_UP,hidden.width*.75f);
            check(!hidden.touch(MotionEvent.ACTION_DOWN,hidden.width*.5f)&&hidden.seeks==0,"hidden controls accepted a new scrub");});
        await(()->hidden.videoPreviewFrameAnimation==null&&hidden.videoPreviewFrame.getAlpha()<.01f,"hidden preview did not settle");

        Scenario loop=setup(host);
        main(()->{loop.videoPlayerSeekbar.setProgress(1f,false);
            check(loop.touch(MotionEvent.ACTION_DOWN,loop.width*.28f),"speculative loop-back DOWN not consumed");
            loop.videoPlayerSeekbar.setProgress(0f,false);
            AnimatedFloat ghost=loop.videoPlayerSeekbar.animateThumbLoopBackProgress;
            check(ghost.getValue()==1f&&ghost.getTargetValue()==1f&&loop.videoPlayerSeekbar.loopBackWasThumbX>0,"loop-back precondition missing");
            loop.videoPlayerSeekbar.setSize(loop.width-dp(20),loop.height);loop.cancel(MotionEvent.ACTION_CANCEL,0f);
            check(ghost.getValue()==0f&&ghost.getTargetValue()==0f&&!ghost.isInProgress()
                &&loop.videoPlayerSeekbar.loopBackWasThumbX==loop.videoPlayerSeekbar.thumbX,"cancel retained native AnimatedFloat loop-back state");});

        Scenario up=setup(host);
        main(()->{up.drag(false);check(up.touch(MotionEvent.ACTION_UP,up.width*.75f),"ordinary native UP not consumed");
            check(up.seeks==1&&up.lastSeek>6500&&up.lastSeek<8500&&!up.videoPlayerSeekbar.isDragging(),"ordinary native UP lost seek");up.lateReady();});
        await(()->!up.videoPlayerSeekbar.pressedDelayed&&up.videoPreviewFrame.getAlpha()<.01f,"ordinary UP cleanup timeout");
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Host host=null;Bundle result=new Bundle();boolean success=false;
        try {
            host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            run(host);success=true;result.putString("stream",count+" Android video seek cancellation checks passed");
        }catch(Throwable failure){result.putString("stream",android.util.Log.getStackTraceString(failure));}
        finally {if(host!=null){Host current=host;runOnMainSync(current::finish);}finish(success?-1:0,result);}
    }
}
